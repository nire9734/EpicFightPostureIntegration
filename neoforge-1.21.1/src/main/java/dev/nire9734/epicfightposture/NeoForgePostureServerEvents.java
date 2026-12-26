package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.neoforge.NeoForgePostureConfig;
import dev.nire9734.epicfightposture.neoforge.NeoForgePostureCoverage;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeAutoCompatibility;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeLightweightSpiderPatch;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeLightweightHumanoidPatch;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeSpiderExecutionSupport;
import dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.shelmarow.combat_evolution.ai.CEHumanoidPatch;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import org.slf4j.Logger;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

/**
 * NeoForge 1.21.1 adapter for the shared {@link PostureEngine}. The engine owns
 * every Posture state transition; this class supplies NeoForge, Epic Fight and
 * Combat Evolution access, and reads direct-hit damage from NeoForge's
 * post-damage event.
 */
public final class NeoForgePostureServerEvents {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final PostureEngine<LivingEntity> ENGINE = new PostureEngine<>(new NeoForgeHost());
    /** Player-versus-player Posture on Epic Fight stamina. */
    private static final PvpPostureEngine<Player> PVP = new PvpPostureEngine<>(
            new EpicFightPvpHost(NeoForgeServerSettings::serverPvpEnabled,
                    NeoForgePostureServerEvents::pvpSettings, NeoForgePostureServerEvents::pvpStunArmor));
    private static final EpicFightDefenseHooks DEFENSE = new EpicFightDefenseHooks(ENGINE, PVP, NeoForgeCompatibilityDamage::calculateBaseImpact);
    private static boolean registered;

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        // Every server-side hook runs behind HookGuard: a failure skips Posture
        // for that event instead of crashing the server tick.
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class,
                event -> HookGuard.run("damage", () -> onDamage(event)));
        NeoForge.EVENT_BUS.addListener(EntityTickEvent.Post.class,
                event -> HookGuard.run("tick", () -> onTick(event)));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> HookGuard.run("guard break sound flush", () -> GuardBreakSounds.flush(
                        event.getServer())));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class,
                event -> GuardBreakSounds.clear(event.getServer()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class,
                event -> PostureDebugCommands.register(event.getDispatcher(), ENGINE::debugBreak));
        NeoForgePostureSync.register();
        NeoForgePostureCoverage.register();
    }

    /** NeoForge fires Post only after applying health loss, so the event amount is the real loss. */
    private static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity mob = event.getEntity();
        if (mob == null || !(mob.level() instanceof ServerLevel)) return;
        if (!(mob instanceof Player) && (ExecutionTaskState.isExecutionDamage(event.getSource())
                || ENGINE.isExecutionDamageProtected(mob))) return;
        Entity offender = GuardSkill.getOffender(event.getSource());
        if (!(offender instanceof Player) || offender == mob || !ExecutionRange.allowsExecution(offender, mob)) return;
        float loss = event.getNewDamage();
        if (!Float.isFinite(loss) || loss <= 0.0F) return;
        float impact = NeoForgeCompatibilityDamage.calculateBaseImpact(event.getSource(), loss);
        if (!Float.isFinite(impact) || impact <= 0.0F) return;

        float maxHealth = mob.getMaxHealth();
        float before = Math.min(maxHealth, mob.getHealth() + loss);
        if (mob instanceof Player defender) {
            // Lethal hits never break: the engine checks the defender is alive.
            PVP.onHit(defender, before, maxHealth, loss, impact);
            return;
        }
        ENGINE.applyAttack(mob, before, maxHealth, loss, impact);
    }

    private static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity mob) || !(mob.level() instanceof ServerLevel)) return;
        ExecutionVictimProtection.tick(mob);
        if (mob instanceof Player player) {
            PVP.tick(player);
            NeoForgePostureSync.syncPeriodic(player, PVP.snapshot(player));
            return;
        }
        if (ENGINE.tick(mob)) {
            NeoForgePostureSync.syncPeriodic(mob, stateForSync(mob));
        }
    }

    /** Delegate the optional Resurrection hook to the shared server policy. */
    public static boolean suppressResurrectionExecution(Player actor, Entity target) {
        return ResurrectionExecutionArbitration.shouldSuppress(actor, target,
                () -> NeoForgeServerSettings.acceptedFlag(ResurrectionExecutionArbitration.CONFIG_KEY), ENGINE, PVP);
    }

    public static EpicFightDefenseHooks defenseHooks() { return DEFENSE; }

    /** Successful parries are routed through the same shared defense adapter. */
    public static void onParried(LivingEntity attacker, LivingEntity defender, DamageSource source, float damage) {
        DEFENSE.onParried(attacker, defender, source, damage);
    }

    /** Receipt for this event only; no persistent flag, no additional posture reduction. */
    public static LivingEntityPatch<?> onParriedAndGetBreakPatch(LivingEntity attacker, LivingEntity defender,
                                                                 DamageSource source, float damage) {
        LivingEntityPatch<?> patch = attacker instanceof Player ? null : getPatch(attacker);
        if (!DEFENSE.onParriedAndReportMobBreak(attacker, defender, source, damage)) return null;
        return canProtectParryBreak(patch) ? patch : null;
    }

    public static boolean canProtectParryBreak(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        LivingEntity entity = patch.getOriginal();
        if (entity == null || entity instanceof Player || getPatch(entity) != patch) return false;
        return ENGINE.hasActiveConfirmedBreak(entity);
    }

    /** Diagnostic only; a failed CE start must not allocate or modify posture. */
    public static void onExecutionStartFailed(LivingEntity target) {
        if (target == null || target instanceof Player || target.isRemoved()
                || !(target.level() instanceof ServerLevel)) return;
        NeoForgePostureCoverage.observeExecution(target, "STARTED");
        NeoForgePostureCoverage.observeExecution(target, "START_FAILED");
    }

    /** Called only after an adopted CE task's synchronous start completed. */
    public static void onExecutionConfirmed(LivingEntity target) {
        if (target != null && !target.isRemoved()) ENGINE.onExecutionConfirmed(target);
    }

    /** Current snapshot, or null for blacklisted mobs and mobs without a state. */
    public static PostureEngine.SyncState stateForSync(LivingEntity mob) {
        return mob instanceof Player player ? PVP.snapshot(player) : ENGINE.snapshot(mob, false);
    }

    /**
     * Snapshot for a player that starts tracking the mob: its current state, or
     * a full bar for an eligible mob that has not been hit yet.
     */
    public static PostureEngine.SyncState stateForTracking(LivingEntity mob) {
        return mob instanceof Player player ? PVP.snapshot(player) : ENGINE.snapshot(mob, true);
    }

    /** Clear per-mob posture state when the entity leaves the server level. */
    public static void forget(LivingEntity mob) {
        if (mob instanceof Player player) {
            PVP.forget(player);
            return;
        }
        ENGINE.forget(mob, false);
    }

    private static boolean canReceive(LivingEntity mob) {
        return PostureDeathSafety.canReceivePosture(mob.isAlive(), mob.getHealth());
    }

    private static ResourceLocation entityTypeId(LivingEntity mob) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
    }

    private static LivingEntityPatch<?> getPatch(LivingEntity mob) {
        try {
            return EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean hasDistinctNeutralize(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            if (patch.getOriginal() != null) RuntimeAnimationRegistry.observePatch(patch, !patch.uninitialized(),
                    entityTypeId(patch.getOriginal()).toString());
        } catch (RuntimeException | LinkageError ignored) {
            // Inventory observation must not change the fallback.
        }
        NeoForgeMissingHumanoidNeutralize.installIfNeeded(patch);
        return PostureExecutionEligibility.hasDistinctNeutralize(patch);
    }

    private static boolean isActiveNeutralize(LivingEntityPatch<?> patch) {
        return hasDistinctNeutralize(patch) && PostureExecutionEligibility.isGuardBreakActive(patch);
    }

    private static PostureSettings currentSettings() {
        var current = NeoForgeServerSettings.acceptedSettings();
        return new PostureSettings(
                current.number("PARRY_BASE_MAX_PERCENT").floatValue() / 100.0F,
                current.number("PARRY_BASE_MIN_PERCENT").floatValue() / 100.0F,
                current.number("POSTURE_BREAK_RESISTANCE_STEP").floatValue(),
                current.number("POSTURE_BREAK_RESISTANCE_MAX").floatValue(),
                PostureBalance.regenDelayTicks(current.number("REGEN_DELAY_SECONDS").floatValue()),
                current.number("REGEN_RATE_PERCENT").floatValue() / 100.0F,
                current.flag("GUARD_POSTURE_DAMAGE_ENABLED"),
                current.number("GUARD_POSTURE_DAMAGE_MULTIPLIER").floatValue(),
                current.number("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER").floatValue());
    }

    private NeoForgePostureServerEvents() {}

    private static PvpPostureEngine.Settings pvpSettings() {
        var current = NeoForgeServerSettings.acceptedSettings();
        return new PvpPostureEngine.Settings(
            current.number("PVP_MAX").floatValue(),
            (int) (current.number("PVP_REGEN_DELAY") * 20),
            current.number("PVP_HIT_COEFFICIENT").floatValue(),
            current.number("PVP_GUARD_ATTACKER").floatValue(),
            current.number("PVP_GUARD_DEFENDER").floatValue(),
            current.number("PVP_IMPACT_ATTACKER").floatValue(),
            current.number("PVP_IMPACT_DEFENDER").floatValue(),
            current.number("PVP_PARRY_ATTACKER").floatValue(),
            current.number("PVP_ARMOR_DIVISOR").floatValue(),
            current.number("PVP_GUARD_ARMOR_MAX_REDUCTION").floatValue(),
            current.number("PVP_PROJECTILE_MULTIPLIER").floatValue());
    }

    private static double pvpStunArmor(Player player) {
        var attribute = player.getAttribute(yesman.epicfight.registry.entries.EpicFightAttributes.STUN_ARMOR);
        return attribute == null ? 0D : attribute.getValue();
    }

    /** NeoForge 1.21.1, Epic Fight and Combat Evolution access for the shared engine. */
    private static final class NeoForgeHost implements PostureHost<LivingEntity> {
        @Override
        public boolean isServerEntity(LivingEntity mob) {
            return mob.level() instanceof ServerLevel;
        }

        @Override
        public boolean isAlive(LivingEntity mob) {
            return mob.isAlive();
        }

        @Override
        public float health(LivingEntity mob) {
            return mob.getHealth();
        }

        @Override
        public int tickCount(LivingEntity mob) {
            return mob.tickCount;
        }

        @Override
        public int entityId(LivingEntity mob) {
            return mob.getId();
        }

        @Override
        public boolean isBlacklisted(LivingEntity mob) {
            var patch = getPatch(mob);
            boolean owned = NeoForgeAutoCompatibility.ownsAttachedPatch(patch);
            return NeoForgeServerSettings.localSnapshot().blocksPosture(entityTypeId(mob), owned)
                    || (owned && !NeoForgeAutoCompatibility.canUsePatch(patch));
        }

        @Override
        public boolean retainConfirmedExecutionWhileExcluded(LivingEntity mob) {
            var patch = getPatch(mob);
            return NeoForgeAutoCompatibility.ownsReadyAttachedPatch(patch)
                    && !NeoForgeServerSettings.localSnapshot().blocksPosture(entityTypeId(mob), true);
        }

        /** Delegate animation, armature and Animator checks to the shared policy. */
        @Override
        public boolean isEligible(LivingEntity mob) {
            if (mob instanceof Player) return false;
            LivingEntityPatch<?> patch = getPatch(mob);
            PostureExecutionEligibility.Reason exclusion = null;
            if (!canReceive(mob)) {
                exclusion = PostureExecutionEligibility.Reason.TARGET_NOT_ALIVE;
            } else if (isBlacklisted(mob)) {
                exclusion = PostureExecutionEligibility.Reason.ENTITY_BLACKLISTED;
            } else if (patch instanceof CEHumanoidPatch) {
                exclusion = PostureExecutionEligibility.Reason.CE_OWNED_PATCH;
            }
            try {
                try {
                    if (patch != null) RuntimeAnimationRegistry.observePatch(patch, !patch.uninitialized(), entityTypeId(mob).toString());
                } catch (RuntimeException | LinkageError ignored) {
                    // Inventory observation must not change eligibility.
                }
                if (exclusion == null && patch != null) {
                    NeoForgeMissingHumanoidNeutralize.installIfNeeded(patch);
                }
                boolean spiderCompatible = !(patch instanceof NeoForgeLightweightSpiderPatch<?>)
                        || NeoForgeSpiderExecutionSupport.isCompatible(patch);
                PostureExecutionEligibility.Result result = PostureExecutionEligibility.evaluate(
                        patch, patch != null && !patch.uninitialized(),
                        patch instanceof CustomExecuteEntity, exclusion, spiderCompatible, patch instanceof NeoForgeLightweightHumanoidPatch<?>);
                try {
                    NeoForgePostureCoverage.observe(mob, patch, result);
                } catch (RuntimeException | LinkageError ignored) {
                    // Diagnostics must not change gameplay eligibility.
                }
                return result.supported();
            } catch (Throwable ignored) {
                try {
                    NeoForgePostureCoverage.observeEligibilityFailure(mob, patch);
                } catch (Throwable diagnosticFailure) {
                    // Never let report failures change combat behavior.
                }
                return false;
            }
        }

        @Override
        public boolean hasConfirmedAbsentExecutionTask(LivingEntity entity) {
            return ExecutionTaskState.confirmedTaskAbsent(entity);
        }

        @Override
        public boolean hasActiveExecutionTask(LivingEntity entity) {
            return ExecutionTaskState.hasActiveTask(entity);
        }

        @Override
        public boolean isExecuting(LivingEntity mob) {
            try {
                return ExecutionHandler.isExecutingTarget(mob, mob);
            } catch (Throwable ignored) {
                return false;
            }
        }

        @Override
        public PostureInputs liveInputs(LivingEntity mob) {
            return NeoForgeEntityAttributeAdapter.liveInputs(mob);
        }

        @Override
        @SuppressWarnings("unchecked")
        public float innateEffectiveHealth(LivingEntity mob) {
            AttributeSupplier defaults = null;
            try {
                EntityType<? extends LivingEntity> type = (EntityType<? extends LivingEntity>) mob.getType();
                if (DefaultAttributes.hasSupplier(type)) defaults = DefaultAttributes.getSupplier(type);
            } catch (RuntimeException ignored) {
                // Some modded entity registrations have no usable default attributes.
            }
            float hp = baseline(mob, defaults, Attributes.MAX_HEALTH, mob.getMaxHealth());
            float armor = baseline(mob, defaults, Attributes.ARMOR, 0.0F);
            float toughness = baseline(mob, defaults, Attributes.ARMOR_TOUGHNESS, 0.0F);
            return PostureBalance.referenceEffectiveHealth(hp, armor, toughness);
        }

        @Override
        public void stopUsingItem(LivingEntity mob) {
            if (mob.isUsingItem()) mob.stopUsingItem();
        }

        @Override
        public NeutralizeResult applyNeutralize(LivingEntity mob) {
            LivingEntityPatch<?> patch = getPatch(mob);
            if (patch == null) return NeutralizeResult.failure("PATCH_MISSING");
            if (!hasDistinctNeutralize(patch)) return NeutralizeResult.failure("NEUTRALIZE_MISSING");
            try {
                boolean applied = patch.applyStun(StunType.NEUTRALIZE, 0.0F);
                if (applied && isActiveNeutralize(patch)) return NeutralizeResult.success();
                return NeutralizeResult.failure(applied ? "ANIMATION_NOT_ACTIVE" : "STUN_NOT_APPLIED");
            } catch (Throwable failure) {
                LOGGER.warn("EFPI neutralize threw for {} ({}) using patch {}",
                        entityTypeId(mob), mob.getUUID(), patch.getClass().getName(), failure);
                return NeutralizeResult.failure("STUN_EXCEPTION:" + failure.getClass().getSimpleName());
            }
        }

        @Override
        public boolean hasIndependentExecutionPlayback(LivingEntity mob) {
            boolean active = PostureExecutionEligibility.hasIndependentExecutionPlayback(getPatch(mob));
            if (active) ExecutionTaskState.traceIndependentProtection(mob);
            return active;
        }

        @Override
        public NeutralizeWatchdog.Sample independentExecutionSample(LivingEntity mob) {
            return PostureExecutionEligibility.independentExecutionSample(getPatch(mob));
        }

        @Override
        public boolean isExecutionVictimAnimationActive(LivingEntity mob) {
            return PostureExecutionEligibility.isExecutionVictimAnimationActive(getPatch(mob));
        }

        @Override
        public boolean isExecutionPlaybackActive(LivingEntity mob) {
            Boolean expected = ExecutionTaskState.expectedPlaybackActive(mob);
            return expected != null ? expected : isExecutionVictimAnimationActive(mob);
        }

        @Override
        public void traceExecutionPosture(LivingEntity mob, String stage) {
            ExecutionTaskState.tracePosture(mob, stage);
        }

        @Override
        public void clearExecutionPlayback(LivingEntity mob) {
            ExecutionTaskState.forgetPlayback(mob);
        }

        @Override
        public NeutralizeWatchdog.Sample neutralizeSample(LivingEntity mob) {
            LivingEntityPatch<?> patch = getPatch(mob);
            return hasDistinctNeutralize(patch) ? PostureExecutionEligibility.neutralizeSample(patch)
                    : NeutralizeWatchdog.Sample.inactive();
        }

        @Override
        public boolean isNeutralizeActiveForOwnership(LivingEntity mob) {
            // Ownership queries must not install or repair a datapack animation.
            LivingEntityPatch<?> patch = getPatch(mob);
            return patch != null && !patch.uninitialized() && !(patch instanceof CEHumanoidPatch)
                    && PostureExecutionEligibility.hasDistinctNeutralize(patch)
                    && PostureExecutionEligibility.isGuardBreakPlaying(patch);
        }

        @Override
        public boolean isNeutralizeActive(LivingEntity mob) {
            return isActiveNeutralize(getPatch(mob));
        }

        @Override
        public void syncNow(LivingEntity mob) {
            NeoForgePostureSync.syncNow(mob, stateForSync(mob));
        }

        @Override
        public void syncRemove(LivingEntity mob) {
            NeoForgePostureSync.removeNow(mob);
        }

        @Override
        public void observeExecution(LivingEntity mob, String stage) {
            NeoForgePostureCoverage.observeExecution(mob, stage);
        }

        @Override
        public GuardBreakPlayback.Sample neutralizeControlSample(LivingEntity entity) {
            return PostureExecutionEligibility.guardBreakControlSample(getPatch(entity));
        }

        @Override
        public void guardBreakConfirmed(LivingEntity entity, Object generation) {
            ExecutionVictimProtection.guardBreakConfirmed(entity, generation,
                    ENGINE::ownsGuardBreakGeneration, ENGINE::guardBreakControlSample);
            HookGuard.run("guard break sound confirmation", () -> GuardBreakSounds.confirmed(entity, getPatch(entity)));
        }

        @Override
        public void guardBreakReleased(LivingEntity entity, Object generation) {
            ExecutionVictimProtection.guardBreakReleased(entity, generation);
        }

        @Override
        public void observeGuardBreak(LivingEntity mob, boolean active, String failureReason) {
            NeoForgePostureCoverage.observeGuardBreak(mob, active, failureReason);
            ExecutionTaskState.tracePosture(mob, active ? "GUARD_BREAK_CONFIRMED" : "GUARD_BREAK_REJECTED:" + failureReason);
        }

        @Override
        public PostureSettings settings() {
            return currentSettings();
        }

        @Override
        public float attackCoefficient(LivingEntity mob) {
            return PostureTuning.BASE_ATTACK_POSTURE_COEFFICIENT
                    * NeoForgeServerSettings.attackPostureDamageMultiplier(entityTypeId(mob));
        }

        @Override
        public float parryMultiplier(LivingEntity mob) {
            return NeoForgeServerSettings.parryPostureDamageMultiplier(entityTypeId(mob));
        }

        private static float baseline(LivingEntity mob, AttributeSupplier defaults,
                                      Holder<Attribute> attribute, float fallback) {
            AttributeInstance current = mob.getAttribute(attribute);
            float originalBase = current == null ? Float.NaN : (float) current.getBaseValue();
            float typeDefault = defaults != null && defaults.hasAttribute(attribute)
                    ? (float) defaults.getBaseValue(attribute) : Float.NaN;
            return PostureBalance.innateAttributeValue(typeDefault, originalBase, fallback);
        }
    }
}

