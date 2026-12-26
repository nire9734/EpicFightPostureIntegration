package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.MissingHumanoidNeutralize;
import dev.nire9734.epicfightposture.compat.humanoid.LightweightHumanoidPatch;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import dev.nire9734.epicfightposture.compat.spider.SpiderExecutionSupport;
import dev.nire9734.epicfightposture.sync.ForgePostureCoverage;
import dev.nire9734.epicfightposture.sync.PostureSyncEvents;
import dev.nire9734.epicfightposture.sync.RuntimeAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import net.shelmarow.combat_evolution.ai.CEHumanoidPatch;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import org.slf4j.Logger;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.skill.guard.GuardSkill;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Forge 1.20.1 adapter for the shared {@link PostureEngine}. The engine owns
 * every Posture state transition; this class supplies Forge, Epic Fight and
 * Combat Evolution access, and detects direct-hit damage the Forge way.
 */
public final class PostureManager {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final PostureEngine<LivingEntity> ENGINE = new PostureEngine<>(new ForgeHost());
    /** Player-versus-player Posture on Epic Fight stamina. */
    private static final PvpPostureEngine<Player> PVP = new PvpPostureEngine<>(
            new EpicFightPvpHost(PostureServerConfig::serverPvpEnabled,
                    PostureManager::pvpSettings, PostureManager::pvpStunArmor));
    private static final EpicFightDefenseHooks DEFENSE = new EpicFightDefenseHooks(ENGINE, PVP, CompatibilityDamage::calculateBaseImpact);
    /** Immutable completed losses, in observation order, without source/entity references in values. */
    private static final Map<LivingEntity, ArrayDeque<PendingAttack>> PENDING_ATTACKS = new WeakHashMap<>();
    /** Identity token changes on a confirmed start; values do not retain entities or tasks. */
    private static final Map<LivingEntity, Object> EXECUTION_EPOCHS = new WeakHashMap<>();

    // Verify virtual dispatch before attributing a standard setter commit.
    // Forge's SRG name is resolved by its runtime mapping service.
    private static final ClassValue<Boolean> STANDARD_HEALTH_SETTER = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                var base = net.minecraftforge.fml.util.ObfuscationReflectionHelper.findMethod(
                        LivingEntity.class, "m_21153_", float.class);
                return type.getMethod(base.getName(), float.class).getDeclaringClass() == LivingEntity.class;
            } catch (RuntimeException | ReflectiveOperationException | LinkageError failure) {
                HookGuard.report("verify standard health setter", failure);
                return false;
            }
        }
    };

    /**
     * Native HP write is never replaced, repeated or caught by a gameplay hook.
     * Capture the source and actual loss together before any later heal/hit.
     */
    public static void observeHealthWrite(LivingEntity target, DamageSource source, Runnable nativeWrite) {
        if (!RuntimeAccess.isServerEntity(target)) {
            nativeWrite.run();
            return;
        }
        Object epoch = target instanceof Player ? null : EXECUTION_EPOCHS.get(target);
        boolean protectedBefore = !(target instanceof Player)
                && ENGINE.isExecutionDamageProtected(target);
        ForgeDamageObservation.Loss loss = ForgeDamageObservation.measure(target, source,
                STANDARD_HEALTH_SETTER.get(target.getClass()), nativeWrite);
        if (loss == null) return;
        ExecutionDamageTracker.committed(target, source, loss.amount());
        HookGuard.run("capture actual damage", () -> {
            if (!(target instanceof Player) && (protectedBefore
                    || ExecutionTaskState.isExecutionDamage(source)
                    || epoch != EXECUTION_EPOCHS.get(target)
                    || ENGINE.isExecutionDamageProtected(target))) return;
            Entity offender = GuardSkill.getOffender(source);
            if (!(offender instanceof Player) || offender == target
                    || !ExecutionRange.allowsExecution(offender, target)) return;
            float impact = CompatibilityDamage.calculateBaseImpact(source, loss.amount());
            if (!Float.isFinite(impact) || impact <= 0F) return;
            PendingAttack pending = new PendingAttack(loss.before(), loss.max(), loss.amount(), impact, epoch);
            ForgeDamageObservation.publishAfterHurt(target, () -> HookGuard.run("queue actual damage", () -> {
                if (RuntimeAccess.isServerEntity(target) && !target.isRemoved() && canReceivePosture(target)
                        && (target instanceof Player || (epoch == EXECUTION_EPOCHS.get(target)
                                && !ENGINE.isExecutionDamageProtected(target)))) {
                    PENDING_ATTACKS.computeIfAbsent(target, ignored -> new ArrayDeque<>()).addLast(pending);
                }
            }));
        });
    }

    /** Preserve the previous event/tick processing boundary, not its HP estimate. */
    public static void flushPreviousDamage(LivingEntity target) {
        if (ForgeDamageObservation.canFlushPrevious(target)) flushPendingDamage(target);
    }

    private static void flushPendingDamage(LivingEntity target) {
        // Detach before applying posture; stun/other callbacks can reenter.
        ArrayDeque<PendingAttack> hits = PENDING_ATTACKS.remove(target);
        if (hits == null) return;
        for (PendingAttack pending : hits) {
            if (!canReceivePosture(target) || target.isRemoved()) return;
            if (target instanceof Player defender) {
                PVP.onHit(defender, pending.healthBefore(), pending.maxHealth(), pending.actualLoss(), pending.impact());
            } else {
                if (pending.executionEpoch() != EXECUTION_EPOCHS.get(target)) continue;
                ENGINE.applyAttack(target, pending.healthBefore(), pending.maxHealth(), pending.actualLoss(), pending.impact());
            }
        }
    }

    /** Delegate the optional Resurrection hook to the shared server policy. */
    public static boolean suppressResurrectionExecution(Player actor, Entity target) {
        return ResurrectionExecutionArbitration.shouldSuppress(actor, target,
                () -> PostureServerConfig.acceptedFlag(ResurrectionExecutionArbitration.CONFIG_KEY), ENGINE, PVP);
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

    /** Returns true while the entity has a Posture state (for periodic sync). */
    public static boolean tick(LivingEntity entity) {
        if (entity == null || !RuntimeAccess.isServerEntity(entity)) {
            return false;
        }
        // An unusual reentrant tick must not apply posture during native hurt.
        if (ForgeDamageObservation.inNativeDamage()) return false;
        if (entity instanceof Player player) {
            flushPendingDamage(player);
            PVP.tick(player);
            return true;
        }
        if (canReceivePosture(entity)) {
            // Apply completed immutable losses only after native hurt has returned.
            flushPendingDamage(entity);
        } else {
            // Never confirm a pending fatal hit as Posture damage.
            PENDING_ATTACKS.remove(entity);
        }
        return ENGINE.tick(entity);
    }

    /** Diagnostic only; a failed CE start must not allocate or modify posture. */
    public static void onExecutionStartFailed(LivingEntity target) {
        if (target == null || target instanceof Player || target.isRemoved()
                || !(RuntimeAccess.isServerEntity(target))) return;
        ForgePostureCoverage.observeExecution(target, "STARTED");
        ForgePostureCoverage.observeExecution(target, "START_FAILED");
    }

    /** Called only after an adopted CE task's synchronous start completed. */
    public static void onExecutionConfirmed(LivingEntity target) {
        if (target == null || target.isRemoved()) return;
        if (!(target instanceof Player) && RuntimeAccess.isServerEntity(target)) {
            EXECUTION_EPOCHS.put(target, new Object());
            PENDING_ATTACKS.remove(target);
        }
        ENGINE.onExecutionConfirmed(target);
    }

    static PostureEngine.DebugBreakResult debugBreak(LivingEntity entity) {
        return ENGINE.debugBreak(entity);
    }

    /** Snapshot for the network synchronizer; see {@link PostureEngine#snapshot}. */
    public static PostureEngine.SyncState syncState(LivingEntity entity, boolean includePristine) {
        return entity instanceof Player player ? PVP.snapshot(player) : ENGINE.snapshot(entity, includePristine);
    }

    public static void forgetState(LivingEntity entity, boolean notifyClients) {
        if (entity == null) {
            return;
        }
        PENDING_ATTACKS.remove(entity);
        EXECUTION_EPOCHS.remove(entity);
        if (entity instanceof Player player) {
            PVP.forget(player);
            return;
        }
        ENGINE.forget(entity, notifyClients);
    }

    /**
     * Whether the patch advertises an independent neutralize animation.
     * Necessary for guard-break executions but not sufficient: applyStun may
     * still reject the animation, or a mob may immediately replace it.
     */
    public static boolean hasNeutralizeAnimation(LivingEntityPatch<?> patch) {
        if (patch == null) {
            return false;
        }
        // Repair the Epic Fight datapack provider before testing eligibility.
        // The provider, not a return-value Mixin, is the canonical source read
        // by applyStun and Combat Evolution.
        try {
            if (patch.getOriginal() != null) RuntimeAnimationRegistry.observePatch(patch, patch.isInitialized(),
                    entityTypeId(patch.getOriginal()).toString());
        } catch (RuntimeException | LinkageError ignored) {
            // Inventory observation must not change the fallback.
        }
        MissingHumanoidNeutralize.installIfNeeded(patch);
        return PostureExecutionEligibility.hasDistinctNeutralize(patch);
    }

    public static void stopUsingItem(LivingEntity entity) {
        if (entity != null && entity.isUsingItem()) {
            entity.stopUsingItem();
        }
    }

    private static boolean canReceivePosture(LivingEntity entity) {
        return entity != null && PostureDeathSafety.canReceivePosture(entity.isAlive(), entity.getHealth());
    }

    private static ResourceLocation entityTypeId(LivingEntity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }

    private static LivingEntityPatch<?> getPatch(LivingEntity entity) {
        try {
            return EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isActiveNeutralize(LivingEntityPatch<?> patch) {
        return hasNeutralizeAnimation(patch) && PostureExecutionEligibility.isGuardBreakActive(patch);
    }

    private static PostureSettings currentSettings() {
        var current = PostureServerConfig.acceptedSettings();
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

    private PostureManager() {
    }

    private static PvpPostureEngine.Settings pvpSettings() {
        var current = PostureServerConfig.acceptedSettings();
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
        var attribute = player.getAttribute(yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes.STUN_ARMOR.get());
        return attribute == null ? 0D : attribute.getValue();
    }

    private record PendingAttack(float healthBefore, float maxHealth, float actualLoss, float impact, Object executionEpoch) {
    }

    /** Forge 1.20.1, Epic Fight and Combat Evolution access for the shared engine. */
    private static final class ForgeHost implements PostureHost<LivingEntity> {
        @Override
        public boolean isServerEntity(LivingEntity entity) {
            return RuntimeAccess.isServerEntity(entity);
        }

        @Override
        public boolean isAlive(LivingEntity entity) {
            return entity.isAlive();
        }

        @Override
        public float health(LivingEntity entity) {
            return entity.getHealth();
        }

        @Override
        public int tickCount(LivingEntity entity) {
            return entity.tickCount;
        }

        @Override
        public int entityId(LivingEntity entity) {
            return entity.getId();
        }

        @Override
        public boolean isBlacklisted(LivingEntity entity) {
            var patch = getPatch(entity);
            var id = entityTypeId(entity);
            return PostureServerConfig.isExplicitlyBlacklisted(id)
                    || ((patch instanceof LightweightHumanoidPatch || patch instanceof LightweightSpiderPatch)
                        && !VanillaHumanoidCompat.isCompatibilityEnabled(id));
        }

        @Override
        public boolean isEligible(LivingEntity entity) {
            if (entity instanceof Player) return false;
            LivingEntityPatch<?> targetPatch = getPatch(entity);
            PostureExecutionEligibility.Reason exclusion = null;
            if (!canReceivePosture(entity)) {
                exclusion = PostureExecutionEligibility.Reason.TARGET_NOT_ALIVE;
            } else if (isBlacklisted(entity)) {
                exclusion = PostureExecutionEligibility.Reason.ENTITY_BLACKLISTED;
            } else if (targetPatch instanceof CEHumanoidPatch) {
                exclusion = PostureExecutionEligibility.Reason.CE_OWNED_PATCH;
            }
            try {
                try {
                    if (targetPatch != null) RuntimeAnimationRegistry.observePatch(targetPatch, targetPatch.isInitialized(), entityTypeId(entity).toString());
                } catch (RuntimeException | LinkageError ignored) {
                    // Inventory observation must not change eligibility.
                }
                if (exclusion == null && targetPatch != null) {
                    MissingHumanoidNeutralize.installIfNeeded(targetPatch);
                }
                boolean spiderCompatible = !(targetPatch instanceof LightweightSpiderPatch)
                        || SpiderExecutionSupport.isCompatible(targetPatch);
                PostureExecutionEligibility.Result result = PostureExecutionEligibility.evaluate(
                        targetPatch, targetPatch != null && targetPatch.isInitialized(),
                        targetPatch instanceof CustomExecuteEntity, exclusion, spiderCompatible, targetPatch instanceof LightweightHumanoidPatch);
                try {
                    ForgePostureCoverage.observe(entity, targetPatch, result);
                } catch (RuntimeException | LinkageError ignored) {
                    // Diagnostics must not change gameplay eligibility.
                }
                return result.supported();
            } catch (Throwable ignored) {
                try {
                    ForgePostureCoverage.observeEligibilityFailure(entity, targetPatch);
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
        public boolean isExecuting(LivingEntity entity) {
            try {
                return ExecutionHandler.isExecutingTarget(entity, entity);
            } catch (Throwable ignored) {
                return false;
            }
        }

        /** Live attribute inputs for maximum Posture, read through the 1.20.1 attribute API. */
        @Override
        public PostureInputs liveInputs(LivingEntity entity) {
            return PostureInputs.of(
                    entity.getMaxHealth(),
                    (float) entity.getAttributeValue(Attributes.ARMOR),
                    (float) entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                    PostureTuning.MINIMUM_POSTURE,
                    true);
        }

        /**
         * EHP classification uses the EntityType's registered default attributes,
         * not mutable instance base values (which level mods may rewrite).
         */
        @Override
        public float innateEffectiveHealth(LivingEntity entity) {
            float health = baseAttribute(entity, Attributes.MAX_HEALTH, entity.getMaxHealth());
            float armor = baseAttribute(entity, Attributes.ARMOR, 0.0F);
            float toughness = baseAttribute(entity, Attributes.ARMOR_TOUGHNESS, 0.0F);
            return PostureBalance.referenceEffectiveHealth(health, armor, toughness);
        }

        @Override
        public void stopUsingItem(LivingEntity entity) {
            PostureManager.stopUsingItem(entity);
        }

        @Override
        public NeutralizeResult applyNeutralize(LivingEntity entity) {
            LivingEntityPatch<?> patch = getPatch(entity);
            if (patch == null) return NeutralizeResult.failure("PATCH_MISSING");
            if (!hasNeutralizeAnimation(patch)) return NeutralizeResult.failure("NEUTRALIZE_MISSING");
            try {
                boolean applied = patch.applyStun(StunType.NEUTRALIZE, 0.0F);
                if (applied && isActiveNeutralize(patch)) return NeutralizeResult.success();
                LOGGER.debug("EFPI neutralize unavailable for {} (applied={}, patch={})",
                        entityTypeId(entity), applied, patch.getClass().getName());
                return NeutralizeResult.failure(applied ? "ANIMATION_NOT_ACTIVE" : "STUN_NOT_APPLIED");
            } catch (Throwable failure) {
                LOGGER.warn("EFPI neutralize threw for {} ({}) using patch {}",
                        entityTypeId(entity), entity.getUUID(), patch.getClass().getName(), failure);
                return NeutralizeResult.failure("STUN_EXCEPTION:" + failure.getClass().getSimpleName());
            }
        }

        @Override
        public boolean hasIndependentExecutionPlayback(LivingEntity entity) {
            boolean active = PostureExecutionEligibility.hasIndependentExecutionPlayback(getPatch(entity));
            if (active) ExecutionTaskState.traceIndependentProtection(entity);
            return active;
        }

        @Override
        public NeutralizeWatchdog.Sample independentExecutionSample(LivingEntity entity) {
            return PostureExecutionEligibility.independentExecutionSample(getPatch(entity));
        }

        @Override
        public boolean isExecutionVictimAnimationActive(LivingEntity entity) {
            return PostureExecutionEligibility.isExecutionVictimAnimationActive(getPatch(entity));
        }

        @Override
        public boolean isExecutionPlaybackActive(LivingEntity entity) {
            Boolean expected = ExecutionTaskState.expectedPlaybackActive(entity);
            return expected != null ? expected : isExecutionVictimAnimationActive(entity);
        }

        @Override
        public void traceExecutionPosture(LivingEntity entity, String stage) {
            ExecutionTaskState.tracePosture(entity, stage);
        }

        @Override
        public void clearExecutionPlayback(LivingEntity entity) {
            ExecutionTaskState.forgetPlayback(entity);
        }

        @Override
        public NeutralizeWatchdog.Sample neutralizeSample(LivingEntity entity) {
            LivingEntityPatch<?> patch = getPatch(entity);
            return hasNeutralizeAnimation(patch) ? PostureExecutionEligibility.neutralizeSample(patch)
                    : NeutralizeWatchdog.Sample.inactive();
        }

        @Override
        public boolean isNeutralizeActiveForOwnership(LivingEntity entity) {
            // Ownership queries must not install or repair a datapack animation.
            LivingEntityPatch<?> patch = getPatch(entity);
            return patch != null && patch.isInitialized() && !(patch instanceof CEHumanoidPatch)
                    && PostureExecutionEligibility.hasDistinctNeutralize(patch)
                    && PostureExecutionEligibility.isGuardBreakPlaying(patch);
        }

        @Override
        public boolean isNeutralizeActive(LivingEntity entity) {
            return isActiveNeutralize(getPatch(entity));
        }

        @Override
        public void syncNow(LivingEntity entity) {
            PostureSyncEvents.syncNow(entity);
        }

        @Override
        public void syncRemove(LivingEntity entity) {
            PostureSyncEvents.removeNow(entity);
        }

        @Override
        public void observeExecution(LivingEntity entity, String stage) {
            ForgePostureCoverage.observeExecution(entity, stage);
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
        public void observeGuardBreak(LivingEntity entity, boolean active, String failureReason) {
            ForgePostureCoverage.observeGuardBreak(entity, active, failureReason);
            ExecutionTaskState.tracePosture(entity, active ? "GUARD_BREAK_CONFIRMED" : "GUARD_BREAK_REJECTED:" + failureReason);
        }

        @Override
        public PostureSettings settings() {
            return currentSettings();
        }

        @Override
        public float attackCoefficient(LivingEntity entity) {
            return PostureServerConfig.attackPostureCoefficient(entityTypeId(entity));
        }

        @Override
        public float parryMultiplier(LivingEntity entity) {
            return PostureServerConfig.parryPostureDamageMultiplier(entityTypeId(entity));
        }

        @SuppressWarnings("unchecked")
        private static float baseAttribute(LivingEntity entity, Attribute attribute, float fallback) {
            AttributeInstance instance = entity.getAttribute(attribute);
            float instanceBase = instance == null ? Float.NaN : (float) instance.getBaseValue();
            float typeDefault = Float.NaN;
            try {
                EntityType<? extends LivingEntity> type = (EntityType<? extends LivingEntity>) entity.getType();
                if (DefaultAttributes.hasSupplier(type)) {
                    AttributeSupplier defaults = DefaultAttributes.getSupplier(type);
                    if (defaults != null && defaults.hasAttribute(attribute)) {
                        typeDefault = (float) defaults.getBaseValue(attribute);
                    }
                }
            } catch (RuntimeException ignored) {
                // Non-standard entity registrations must not break parry handling.
            }
            return PostureBalance.innateAttributeValue(typeDefault, instanceBase, fallback);
        }
    }
}

