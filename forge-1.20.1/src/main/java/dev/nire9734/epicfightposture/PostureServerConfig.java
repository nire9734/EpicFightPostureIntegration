package dev.nire9734.epicfightposture;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.network.BridgeNetwork;
import dev.nire9734.epicfightposture.network.ServerSettingsSyncPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.util.thread.EffectiveSide;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** Server-authoritative posture tuning and cached compatibility policy. */
@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PostureServerConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /*
     * Normal attacks use observed HP depletion with an internal attack
     * coefficient (PostureTuning) and public multiplier defaulting to 1.0.
     */
    private static final float BASE_ATTACK_POSTURE_COEFFICIENT = PostureTuning.BASE_ATTACK_POSTURE_COEFFICIENT;

    public static final ForgeConfigSpec.DoubleValue ATTACK_POSTURE_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PARRY_POSTURE_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue GUARD_BREAK_SOUND_ENABLED;
    public static final ForgeConfigSpec.BooleanValue GUARD_POSTURE_DAMAGE_ENABLED;
    public static final ForgeConfigSpec.DoubleValue GUARD_POSTURE_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PROJECTILE_DEFENSE_POSTURE_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue EXECUTION_RANGE_SCALING_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PVP_POSTURE_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PVP_ASSASSINATION_ENABLED;
    public static final ForgeConfigSpec.DoubleValue PVP_MAX;
    public static final ForgeConfigSpec.DoubleValue PVP_REGEN_DELAY;
    public static final ForgeConfigSpec.DoubleValue PVP_HIT_COEFFICIENT;
    public static final ForgeConfigSpec.DoubleValue PVP_GUARD_ATTACKER;
    public static final ForgeConfigSpec.DoubleValue PVP_GUARD_DEFENDER;
    public static final ForgeConfigSpec.DoubleValue PVP_IMPACT_ATTACKER;
    public static final ForgeConfigSpec.DoubleValue PVP_IMPACT_DEFENDER;
    public static final ForgeConfigSpec.DoubleValue PVP_PARRY_ATTACKER;
    public static final ForgeConfigSpec.DoubleValue PVP_ARMOR_DIVISOR;
    public static final ForgeConfigSpec.DoubleValue PVP_GUARD_ARMOR_MAX_REDUCTION;
    public static final ForgeConfigSpec.DoubleValue PVP_PROJECTILE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue EXECUTION_RANGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PARRY_BASE_MAX_PERCENT;
    public static final ForgeConfigSpec.DoubleValue PARRY_BASE_MIN_PERCENT;
    public static final ForgeConfigSpec.DoubleValue POSTURE_BREAK_RESISTANCE_STEP;
    public static final ForgeConfigSpec.DoubleValue POSTURE_BREAK_RESISTANCE_MAX;
    public static final ForgeConfigSpec.DoubleValue REGEN_DELAY_SECONDS;
    public static final ForgeConfigSpec.DoubleValue REGEN_RATE_PERCENT;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ATTACK_POSTURE_DAMAGE_MULTIPLIERS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PARRY_POSTURE_DAMAGE_MULTIPLIERS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ENTITY_BLACKLIST;
    public static final ForgeConfigSpec.BooleanValue AUTOMATIC_COMPATIBILITY;
    public static final ForgeConfigSpec.BooleanValue RESURRECTION_EXECUTION_COMPATIBILITY;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> MOD_ALLOWLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> MOD_DENYLIST;
    public static final ForgeConfigSpec SPEC;

    private static final Snapshot CLIENT_FAIL_CLOSED_DEFAULTS = new Snapshot(
            Set.of(),
            false,
            false,
            false,
            Set.of(),
            Set.of(),
            0.0D, false, false
    );

    public record LocalSettings(Set<ResourceLocation> blacklist,
            Map<ResourceLocation, Float> attack, Map<ResourceLocation, Float> parry,
            Set<String> allow, Set<String> deny, Map<String, Double> numbers,
            Map<String, Boolean> switches) {
        public Double number(String key) { return numbers.get(key); }
        public boolean flag(String key) { return switches.get(key); }
        double range() { return flag("EXECUTION_RANGE_SCALING_ENABLED") ? number("EXECUTION_RANGE_MULTIPLIER") : 0D; }
    }
    private static volatile LocalSettings local = new LocalSettings(Set.of(), Map.of(), Map.of(),
            Set.of(), Set.of(), Map.ofEntries(
                Map.entry("ATTACK_POSTURE_DAMAGE_MULTIPLIER", 1D),
                Map.entry("PARRY_POSTURE_DAMAGE_MULTIPLIER", 1D),
                Map.entry("GUARD_POSTURE_DAMAGE_MULTIPLIER", .25D),
                Map.entry("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER", 0D),
                Map.entry("EXECUTION_RANGE_MULTIPLIER", 1D),
                Map.entry("PARRY_BASE_MAX_PERCENT", 22D),
                Map.entry("PARRY_BASE_MIN_PERCENT", 10D),
                Map.entry("POSTURE_BREAK_RESISTANCE_STEP", .5D),
                Map.entry("POSTURE_BREAK_RESISTANCE_MAX", 2D),
                Map.entry("REGEN_DELAY_SECONDS", 15D),
                Map.entry("REGEN_RATE_PERCENT", 2D),
                Map.entry("PVP_MAX", 100D),
                Map.entry("PVP_REGEN_DELAY", 3D),
                Map.entry("PVP_HIT_COEFFICIENT", .5D),
                Map.entry("PVP_GUARD_ATTACKER", 2D),
                Map.entry("PVP_GUARD_DEFENDER", 5D),
                Map.entry("PVP_IMPACT_ATTACKER", 2D),
                Map.entry("PVP_IMPACT_DEFENDER", 4D),
                Map.entry("PVP_PARRY_ATTACKER", 3D),
                Map.entry("PVP_ARMOR_DIVISOR", 30D),
                Map.entry("PVP_GUARD_ARMOR_MAX_REDUCTION", .4D),
                Map.entry("PVP_PROJECTILE_MULTIPLIER", 0D)),
            Map.ofEntries(
                Map.entry("AUTOMATIC_COMPATIBILITY", false),
                Map.entry(ResurrectionExecutionArbitration.CONFIG_KEY, false),
                Map.entry("EXECUTION_RANGE_SCALING_ENABLED", false),
                Map.entry("PVP_POSTURE_ENABLED", false),
                Map.entry("PVP_ASSASSINATION_ENABLED", false),
                Map.entry("GUARD_BREAK_SOUND_ENABLED", true),
                Map.entry("GUARD_POSTURE_DAMAGE_ENABLED", true)));
    public static LocalSettings acceptedSettings() { return local; }
    public static Double acceptedNumber(String key) { return local.number(key); }
    public static boolean acceptedFlag(String key) { return local.flag(key); }
    private static volatile boolean localConfigReady;
    private static volatile Snapshot remoteSnapshot;
    private static final AtomicInteger EARLY_PATCH_APPROVALS = new AtomicInteger();

    static {
        BUILDER.push("posture");
        ATTACK_POSTURE_DAMAGE_MULTIPLIER = BUILDER
                .comment(PostureConfigDescriptions.ATTACK_MULTIPLIER)
                .defineInRange("attack_posture_damage_multiplier", 1.0D, 0.0D, 100.0D);
        PARRY_POSTURE_DAMAGE_MULTIPLIER = BUILDER
                .comment(PostureConfigDescriptions.PARRY_MULTIPLIER)
                .defineInRange("parry_posture_damage_multiplier", 1.0D, 0.0D, 100.0D);
        GUARD_BREAK_SOUND_ENABLED = BUILDER
                .comment(PostureConfigDescriptions.GUARD_BREAK_SOUND_ENABLED)
                .define("guard_break_sound_enabled", true);
        GUARD_POSTURE_DAMAGE_ENABLED = BUILDER
                .comment(PostureConfigDescriptions.GUARD_ENABLED)
                .define("guard_posture_damage_enabled", true);
        GUARD_POSTURE_DAMAGE_MULTIPLIER = BUILDER
                .comment(PostureConfigDescriptions.GUARD_MULTIPLIER)
                .defineInRange("guard_posture_damage_multiplier", 0.25D, 0.0D, 100.0D);
        PROJECTILE_DEFENSE_POSTURE_MULTIPLIER = BUILDER
                .comment(PostureConfigDescriptions.PROJECTILE_DEFENSE_MULTIPLIER)
                .defineInRange("projectile_defense_posture_multiplier", 0.0D, 0.0D, 100.0D);
        EXECUTION_RANGE_SCALING_ENABLED = BUILDER
                .comment(PostureConfigDescriptions.EXECUTION_RANGE_SCALING_ENABLED)
                .define("execution_range_scaling_enabled", true);
        EXECUTION_RANGE_MULTIPLIER = BUILDER
                .comment(PostureConfigDescriptions.EXECUTION_RANGE_MULTIPLIER)
                .defineInRange("execution_range_multiplier", 1.0D,
                        ExecutionRangePolicy.MIN_MULTIPLIER, ExecutionRangePolicy.MAX_MULTIPLIER);
        PARRY_BASE_MAX_PERCENT = BUILDER
                .comment(PostureConfigDescriptions.PARRY_BASE_MAX)
                .defineInRange("parry_base_max_percent", 22.0D, 0.0D, 100.0D);
        PARRY_BASE_MIN_PERCENT = BUILDER
                .comment(PostureConfigDescriptions.PARRY_BASE_MIN)
                .defineInRange("parry_base_min_percent", 10.0D, 0.0D, 100.0D);
        POSTURE_BREAK_RESISTANCE_STEP = BUILDER
                .comment(PostureConfigDescriptions.BREAK_RESISTANCE_STEP)
                .defineInRange("posture_break_resistance_step", 0.5D, 0.0D, 100.0D);
        POSTURE_BREAK_RESISTANCE_MAX = BUILDER
                .comment(PostureConfigDescriptions.BREAK_RESISTANCE_MAX)
                .defineInRange("posture_break_resistance_max", 2.0D, 1.0D, 100.0D);
        BUILDER.pop();

        BUILDER.push("pvp");
        PVP_POSTURE_ENABLED = BUILDER
                .comment(PostureConfigDescriptions.PVP_POSTURE_ENABLED)
                .define("posture_enabled", PvpPostureEngine.DEFAULT_ENABLED);
        PVP_ASSASSINATION_ENABLED = BUILDER.comment(PostureConfigDescriptions.PVP_ASSASSINATION_ENABLED)
                .define("assassination_enabled", ExecutionRangePolicy.DEFAULT_PVP_ASSASSINATION);
        PVP_MAX = BUILDER.comment(PostureConfigDescriptions.PVP_MAX).defineInRange("max", PvpPostureEngine.DEFAULT_SETTINGS.referenceMax(), 1D, 10000D);
        PVP_REGEN_DELAY = BUILDER.comment(PostureConfigDescriptions.PVP_REGEN_DELAY).defineInRange("regen_delay", PvpPostureEngine.DEFAULT_SETTINGS.regenDelayTicks() / 20D, 0D, 120D);
        PVP_HIT_COEFFICIENT = BUILDER.comment(PostureConfigDescriptions.PVP_HIT_COEFFICIENT).defineInRange("hit_coefficient", PvpPostureEngine.DEFAULT_SETTINGS.hitCoefficient(), 0D, 100D);
        PVP_GUARD_ATTACKER = BUILDER.comment(PostureConfigDescriptions.PVP_GUARD_ATTACKER).defineInRange("guard_attacker", PvpPostureEngine.DEFAULT_SETTINGS.guardAttacker(), 0D, 100D);
        PVP_GUARD_DEFENDER = BUILDER.comment(PostureConfigDescriptions.PVP_GUARD_DEFENDER).defineInRange("guard_defender", PvpPostureEngine.DEFAULT_SETTINGS.guardDefender(), 0D, 100D);
        PVP_IMPACT_ATTACKER = BUILDER.comment(PostureConfigDescriptions.PVP_IMPACT_ATTACKER).defineInRange("impact_attacker", PvpPostureEngine.DEFAULT_SETTINGS.impactAttacker(), 0D, 100D);
        PVP_IMPACT_DEFENDER = BUILDER.comment(PostureConfigDescriptions.PVP_IMPACT_DEFENDER).defineInRange("impact_defender", PvpPostureEngine.DEFAULT_SETTINGS.impactDefender(), 0D, 100D);
        PVP_PARRY_ATTACKER = BUILDER.comment(PostureConfigDescriptions.PVP_PARRY_ATTACKER).defineInRange("parry_attacker", PvpPostureEngine.DEFAULT_SETTINGS.parryAttacker(), 0D, 100D);
        PVP_ARMOR_DIVISOR = BUILDER.comment(PostureConfigDescriptions.PVP_ARMOR_DIVISOR).defineInRange("armor_divisor", PvpPostureEngine.DEFAULT_SETTINGS.armorDivisor(), 0.01D, 10000D);
        PVP_GUARD_ARMOR_MAX_REDUCTION = BUILDER.comment(PostureConfigDescriptions.PVP_GUARD_ARMOR_MAX_REDUCTION).defineInRange("guard_armor_max_reduction", PvpPostureEngine.DEFAULT_SETTINGS.guardArmorMaxReduction(), 0D, 1D);
        PVP_PROJECTILE_MULTIPLIER = BUILDER.comment(PostureConfigDescriptions.PVP_PROJECTILE_MULTIPLIER).defineInRange("projectile_multiplier", PvpPostureEngine.DEFAULT_SETTINGS.projectileMultiplier(), 0D, 100D);
        BUILDER.pop();

        BUILDER.push("regeneration");
        REGEN_DELAY_SECONDS = BUILDER
                .comment(PostureConfigDescriptions.REGEN_DELAY)
                .defineInRange("delay_seconds", 15.0D, 0.0D, 60.0D);
        REGEN_RATE_PERCENT = BUILDER
                .comment(PostureConfigDescriptions.REGEN_RATE)
                .defineInRange("percent_per_second", 2.0D, 0.0D, 100.0D);
        BUILDER.pop();

        BUILDER.push("entities");
        ATTACK_POSTURE_DAMAGE_MULTIPLIERS = BUILDER
                .comment(PostureConfigDescriptions.ATTACK_ENTITY_MULTIPLIERS,
                        PostureConfigDescriptions.ATTACK_ENTITY_EXAMPLE)
                .defineListAllowEmpty("attack_posture_damage_multipliers", List.of(), value -> value instanceof String);
        PARRY_POSTURE_DAMAGE_MULTIPLIERS = BUILDER
                .comment(PostureConfigDescriptions.PARRY_ENTITY_MULTIPLIERS,
                        PostureConfigDescriptions.PARRY_ENTITY_EXAMPLE)
                .defineListAllowEmpty("parry_posture_damage_multipliers", List.of(), value -> value instanceof String);
        ENTITY_BLACKLIST = BUILDER
                .comment(PostureConfigDescriptions.ENTITY_BLACKLIST,
                        PostureConfigDescriptions.ENTITY_BLACKLIST_EXAMPLE)
                .defineListAllowEmpty("entity_blacklist", List.of(), value -> value instanceof String);
        BUILDER.pop();

        BUILDER.push("compatibility");
        RESURRECTION_EXECUTION_COMPATIBILITY = BUILDER
                .comment(PostureConfigDescriptions.RESURRECTION_EXECUTION_COMPATIBILITY)
                .define(ResurrectionExecutionArbitration.CONFIG_PATH, true);
        AUTOMATIC_COMPATIBILITY = BUILDER
                .comment(PostureConfigDescriptions.AUTOMATIC_COMPATIBILITY)
                .define("automatic_compatibility", true);
        MOD_ALLOWLIST = BUILDER
                .comment(PostureConfigDescriptions.MOD_ALLOWLIST)
                .defineListAllowEmpty("mod_allowlist", List.of(), value -> value instanceof String);
        MOD_DENYLIST = BUILDER
                .comment(PostureConfigDescriptions.MOD_DENYLIST)
                .defineListAllowEmpty("mod_denylist", List.of(), value -> value instanceof String);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    /** Linear observed-HP-loss coefficient with configurable attack scaling. */
    public static float attackPostureCoefficient(ResourceLocation entityId) {
        LocalSettings current = local;
        float multiplier = PostureConfigEntries.multiplierFor(entityId, current.attack(),
                current.number("ATTACK_POSTURE_DAMAGE_MULTIPLIER").floatValue());
        return BASE_ATTACK_POSTURE_COEFFICIENT * multiplier;
    }

    /** Entity override replaces the global parry multiplier. */
    public static float parryPostureDamageMultiplier(ResourceLocation entityId) {
        LocalSettings current = local;
        return PostureConfigEntries.multiplierFor(entityId, current.parry(),
                current.number("PARRY_POSTURE_DAMAGE_MULTIPLIER").floatValue());
    }

    /** Maximum base parry fraction, for innate EHP <= 20 (independent of current HP). */
    public static float parryBaseMaxFraction() {
        return acceptedNumber("PARRY_BASE_MAX_PERCENT").floatValue() / 100.0F;
    }

    /** Minimum base parry fraction, as innate EHP approaches infinity (independent of current HP). */
    public static float parryBaseMinFraction() {
        return acceptedNumber("PARRY_BASE_MIN_PERCENT").floatValue() / 100.0F;
    }

    /** Added resistance per completed posture break, e.g. 1.0 means +100% each time. */
    public static float postureBreakResistanceStep() {
        return acceptedNumber("POSTURE_BREAK_RESISTANCE_STEP").floatValue();
    }

    /** Upper cap for the required posture-damage multiplier. */
    public static float postureBreakResistanceMax() {
        return acceptedNumber("POSTURE_BREAK_RESISTANCE_MAX").floatValue();
    }

    /** Server-side delay before ordinary posture regeneration begins. */
    public static float postureRegenDelaySeconds() {
        return acceptedNumber("REGEN_DELAY_SECONDS").floatValue();
    }

    /** Constant fraction of maximum posture regenerated per second after the delay. */
    public static float postureRegenFractionPerSecond() {
        return acceptedNumber("REGEN_RATE_PERCENT").floatValue() / 100.0F;
    }

    /**
     * Effective execution range multiplier from this installation's server.toml
     * (server side); 0.0 when weapon scaling is switched off.
     */
    public static double serverExecutionRangeMultiplier() {
        try {
            return local.range();
        } catch (RuntimeException notLoaded) {
            return 0.0D;
        }
    }

    public static boolean serverPvpEnabled() {
        try {
            return ExecutionRange.effectiveServerPvp(acceptedFlag("PVP_POSTURE_ENABLED"), ServerLifecycleHooks.getCurrentServer());
        } catch (RuntimeException notLoaded) {
            return false;
        }
    }

    public static boolean serverPvpAssassinationEnabled() {
        try {
            LocalSettings current = local;
            return current.flag("PVP_ASSASSINATION_ENABLED")
                    && ExecutionRange.effectiveServerPvp(current.flag("PVP_POSTURE_ENABLED"), ServerLifecycleHooks.getCurrentServer());
        }
        catch (RuntimeException notLoaded) { return false; }
    }

    public static boolean clientPvpAssassinationEnabled() {
        Snapshot snapshot = remoteSnapshot;
        return snapshot != null && snapshot.pvpEnabled() && snapshot.pvpAssassinationEnabled();
    }

    public static boolean clientPvpEnabled() {
        Snapshot snapshot = remoteSnapshot;
        return snapshot != null && snapshot.pvpEnabled();
    }

    /** The server's synchronized multiplier on a client; Combat Evolution defaults until it arrives. */
    public static double clientExecutionRangeMultiplier() {
        Snapshot snapshot = remoteSnapshot;
        return snapshot == null ? 0.0D : snapshot.executionRangeMultiplier();
    }

    public static boolean automaticCompatibilityEnabled() {
        // A user's local OFF must be a real safety opt-out, even when a remote
        // server advertises automatic compatibility as enabled.
        if (!isLocalAutomaticCompatibilityEnabled()) return false;
        Snapshot snapshot = effectiveClientSnapshot();
        if (snapshot != null) {
            return snapshot.enableVanillaHumanoidCompatibility()
                    && snapshot.enableExtendedHumanoidCompatibility()
                    && snapshot.enableVanillaSpiderCompatibility();
        }
        return acceptedFlag("AUTOMATIC_COMPATIBILITY");
    }

    /** Can be used before the remote server policy arrives or any renderer is inspected. */
    public static boolean isLocalAutomaticCompatibilityEnabled() {
        if (!localConfigReady) return false;
        try {
            return acceptedFlag("AUTOMATIC_COMPATIBILITY");
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    public static boolean vanillaHumanoidCompatibilityEnabled() {
        return automaticCompatibilityEnabled();
    }

    public static boolean extendedHumanoidCompatibilityEnabled() {
        return automaticCompatibilityEnabled();
    }

    public static boolean vanillaSpiderCompatibilityEnabled() {
        return automaticCompatibilityEnabled();
    }

    /** Namespace filtering applies only to EFPI automatic compatibility, not to existing third-party patches. */
    public static boolean isAutomaticCompatibilityAllowed(ResourceLocation entityId) {
        if (entityId == null || !automaticCompatibilityEnabled()) {
            return false;
        }
        Snapshot snapshot = effectiveClientSnapshot();
        LocalSettings current = local;
        Set<String> allow = snapshot != null ? snapshot.modAllowlist() : current.allow();
        Set<String> deny = snapshot != null ? snapshot.modDenylist() : current.deny();
        return PostureConfigPolicy.allowsAutomatic(true, entityId.getNamespace(), allow, deny);
    }

    /**
     * The Epic Fight capability factory runs once during entity construction.
     * Do not mistake absent client policy for a permanent construction veto.
     * This does not authorize stuns, execution, rendering or server posture.
     */
    public static boolean canPrepareAutomaticPatch(ResourceLocation id) {
        boolean localSafetyAllows = id != null && isLocalAutomaticCompatibilityEnabled()
                && !isExplicitlyBlacklisted(id);
        if (!localSafetyAllows) return false;
        boolean waiting = effectiveClientSnapshot() == CLIENT_FAIL_CLOSED_DEFAULTS;
        boolean permitted = PostureConfigPolicy.canPreparePatch(true, waiting,
                isAutomaticCompatibilityAllowed(id));
        if (permitted && waiting) EARLY_PATCH_APPROVALS.incrementAndGet();
        return permitted;
    }

    /** Before login, safely stage renderers; after login, do not stage server-disabled targets. */
    public static boolean mayPrepareAutomaticCompatibility(ResourceLocation entityId) {
        if (entityId == null || !isLocalAutomaticCompatibilityEnabled()
                || isLocalSafetyExcluded(entityId)) return false;
        if (FMLEnvironment.dist != Dist.CLIENT) return isAutomaticCompatibilityAllowed(entityId);
        Snapshot serverPolicy = remoteSnapshot;
        return serverPolicy == null || (serverPolicy.enableVanillaHumanoidCompatibility()
                && serverPolicy.enableExtendedHumanoidCompatibility()
                && serverPolicy.enableVanillaSpiderCompatibility()
                && !serverPolicy.entityBlacklist().contains(entityId)
                && PostureConfigPolicy.allowsAutomatic(true, entityId.getNamespace(),
                        serverPolicy.modAllowlist(), serverPolicy.modDenylist()));
    }

    public static boolean isExplicitlyBlacklisted(ResourceLocation entityId) {
        if (entityId == null) {
            return false;
        }
        Snapshot snapshot = effectiveClientSnapshot();
        // server.toml is COMMON and is available on the physical client before
        // the remote policy arrives. A remote server cannot lift local safety exclusions.
        return PostureConfigPolicy.isExcluded(entityId, local.blacklist(),
                snapshot == null ? Set.of() : snapshot.entityBlacklist());
    }

    /** The local copy of the one blacklist, for pre-sync client renderer discovery. */
    public static boolean isLocalSafetyExcluded(ResourceLocation entityId) {
        return FMLEnvironment.dist == Dist.CLIENT && entityId != null && local.blacklist().contains(entityId);
    }

    /** Treat an EFPI-owned automatic compatibility target as disabled when its current policy is off. */
    public static boolean isBlacklisted(ResourceLocation entityId) {
        if (entityId == null) {
            return false;
        }
        if (isExplicitlyBlacklisted(entityId)) {
            return true;
        }
        return VanillaHumanoidCompat.isRegisteredByEfpi(entityId)
                && !VanillaHumanoidCompat.isCompatibilityEnabled(entityId);
    }

    /** Snapshot of the local authoritative compatibility policy, used for login synchronization. */
    public static Snapshot localSnapshot() {
        LocalSettings current = local;
        boolean automatic = current.flag("AUTOMATIC_COMPATIBILITY");
        boolean pvp = ExecutionRange.effectiveServerPvp(current.flag("PVP_POSTURE_ENABLED"), ServerLifecycleHooks.getCurrentServer());
        return new Snapshot(current.blacklist(), automatic, automatic, automatic,
                current.allow(), current.deny(), current.range(), pvp, pvp && current.flag("PVP_ASSASSINATION_ENABLED"));
    }

    /** Installs server-authoritative settings received by a logical client. */
    public static void applyRemoteSnapshot(Snapshot snapshot) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            boolean firstPolicy = remoteSnapshot == null && snapshot != null;
            remoteSnapshot = snapshot;
            if (firstPolicy) {
                LOGGER.info("EFPI received server settings; {} automatic patch preparation(s) approved before policy sync",
                        EARLY_PATCH_APPROVALS.getAndSet(0));
            }
        }
    }

    /** Clears settings from the previous server when the client level is unloaded. */
    public static void clearRemoteSnapshot() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            remoteSnapshot = null;
            EARLY_PATCH_APPROVALS.set(0);
        }
    }

    @SubscribeEvent
    public static void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SPEC) {
            refreshCachedSettings();
        }
    }

    @SubscribeEvent
    public static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            if (refreshCachedSettings()) synchronizeReloadedSettings();
        }
    }

    private static synchronized boolean refreshCachedSettings() {
        try {
            var rawBlacklist = ENTITY_BLACKLIST.get();
            var rawAttack = ATTACK_POSTURE_DAMAGE_MULTIPLIERS.get();
            var rawParry = PARRY_POSTURE_DAMAGE_MULTIPLIERS.get();
            ServerSettingsBudget.count("entity_blacklist", rawBlacklist, ServerSettingsBudget.MAX_BLACKLIST_IDS);
            var blacklist = PostureConfigEntries.entityBlacklist(rawBlacklist, ResourceLocation::tryParse,
                    raw -> { throw ServerSettingsBudget.invalid("entity_blacklist", raw); });
            ServerSettingsBudget.count("attack_posture_damage_multipliers", rawAttack, ServerSettingsBudget.MAX_BLACKLIST_IDS);
            ServerSettingsBudget.count("parry_posture_damage_multipliers", rawParry, ServerSettingsBudget.MAX_BLACKLIST_IDS);
            var attack = PostureConfigEntries.entityMultipliers(rawAttack, ResourceLocation::tryParse,
                    raw -> { throw ServerSettingsBudget.invalid("attack_posture_damage_multipliers", raw); });
            var parry = PostureConfigEntries.entityMultipliers(rawParry, ResourceLocation::tryParse,
                    raw -> { throw ServerSettingsBudget.invalid("parry_posture_damage_multipliers", raw); });
            attack.keySet().forEach(id -> ServerSettingsBudget.entityId(id, "attack_posture_damage_multipliers"));
            parry.keySet().forEach(id -> ServerSettingsBudget.entityId(id, "parry_posture_damage_multipliers"));
            var allow = ServerSettingsBudget.namespaces(MOD_ALLOWLIST.get(), "mod_allowlist");
            var deny = ServerSettingsBudget.namespaces(MOD_DENYLIST.get(), "mod_denylist");
            var numbers = Map.ofEntries(
                Map.entry("ATTACK_POSTURE_DAMAGE_MULTIPLIER", ATTACK_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("PARRY_POSTURE_DAMAGE_MULTIPLIER", PARRY_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("GUARD_POSTURE_DAMAGE_MULTIPLIER", GUARD_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER", PROJECTILE_DEFENSE_POSTURE_MULTIPLIER.get()),
                Map.entry("EXECUTION_RANGE_MULTIPLIER", EXECUTION_RANGE_MULTIPLIER.get()),
                Map.entry("PARRY_BASE_MAX_PERCENT", PARRY_BASE_MAX_PERCENT.get()),
                Map.entry("PARRY_BASE_MIN_PERCENT", PARRY_BASE_MIN_PERCENT.get()),
                Map.entry("POSTURE_BREAK_RESISTANCE_STEP", POSTURE_BREAK_RESISTANCE_STEP.get()),
                Map.entry("POSTURE_BREAK_RESISTANCE_MAX", POSTURE_BREAK_RESISTANCE_MAX.get()),
                Map.entry("REGEN_DELAY_SECONDS", REGEN_DELAY_SECONDS.get()),
                Map.entry("REGEN_RATE_PERCENT", REGEN_RATE_PERCENT.get()),
                Map.entry("PVP_MAX", PVP_MAX.get()),
                Map.entry("PVP_REGEN_DELAY", PVP_REGEN_DELAY.get()),
                Map.entry("PVP_HIT_COEFFICIENT", PVP_HIT_COEFFICIENT.get()),
                Map.entry("PVP_GUARD_ATTACKER", PVP_GUARD_ATTACKER.get()),
                Map.entry("PVP_GUARD_DEFENDER", PVP_GUARD_DEFENDER.get()),
                Map.entry("PVP_IMPACT_ATTACKER", PVP_IMPACT_ATTACKER.get()),
                Map.entry("PVP_IMPACT_DEFENDER", PVP_IMPACT_DEFENDER.get()),
                Map.entry("PVP_PARRY_ATTACKER", PVP_PARRY_ATTACKER.get()),
                Map.entry("PVP_ARMOR_DIVISOR", PVP_ARMOR_DIVISOR.get()),
                Map.entry("PVP_GUARD_ARMOR_MAX_REDUCTION", PVP_GUARD_ARMOR_MAX_REDUCTION.get()),
                Map.entry("PVP_PROJECTILE_MULTIPLIER", PVP_PROJECTILE_MULTIPLIER.get()));
            ServerSettingsBudget.finite("ATTACK_POSTURE_DAMAGE_MULTIPLIER", numbers.get("ATTACK_POSTURE_DAMAGE_MULTIPLIER"), 0D, 100D);
            ServerSettingsBudget.finite("PARRY_POSTURE_DAMAGE_MULTIPLIER", numbers.get("PARRY_POSTURE_DAMAGE_MULTIPLIER"), 0D, 100D);
            ServerSettingsBudget.finite("GUARD_POSTURE_DAMAGE_MULTIPLIER", numbers.get("GUARD_POSTURE_DAMAGE_MULTIPLIER"), 0D, 100D);
            ServerSettingsBudget.finite("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER", numbers.get("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER"), 0D, 100D);
            ServerSettingsBudget.finite("EXECUTION_RANGE_MULTIPLIER", numbers.get("EXECUTION_RANGE_MULTIPLIER"), .5D, 2D);
            ServerSettingsBudget.finite("PARRY_BASE_MAX_PERCENT", numbers.get("PARRY_BASE_MAX_PERCENT"), 0D, 100D);
            ServerSettingsBudget.finite("PARRY_BASE_MIN_PERCENT", numbers.get("PARRY_BASE_MIN_PERCENT"), 0D, 100D);
            ServerSettingsBudget.finite("POSTURE_BREAK_RESISTANCE_STEP", numbers.get("POSTURE_BREAK_RESISTANCE_STEP"), 0D, 100D);
            ServerSettingsBudget.finite("POSTURE_BREAK_RESISTANCE_MAX", numbers.get("POSTURE_BREAK_RESISTANCE_MAX"), 1D, 100D);
            ServerSettingsBudget.finite("REGEN_DELAY_SECONDS", numbers.get("REGEN_DELAY_SECONDS"), 0D, 60D);
            ServerSettingsBudget.finite("REGEN_RATE_PERCENT", numbers.get("REGEN_RATE_PERCENT"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_MAX", numbers.get("PVP_MAX"), 1D, 10000D);
            ServerSettingsBudget.finite("PVP_REGEN_DELAY", numbers.get("PVP_REGEN_DELAY"), 0D, 120D);
            ServerSettingsBudget.finite("PVP_HIT_COEFFICIENT", numbers.get("PVP_HIT_COEFFICIENT"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_GUARD_ATTACKER", numbers.get("PVP_GUARD_ATTACKER"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_GUARD_DEFENDER", numbers.get("PVP_GUARD_DEFENDER"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_IMPACT_ATTACKER", numbers.get("PVP_IMPACT_ATTACKER"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_IMPACT_DEFENDER", numbers.get("PVP_IMPACT_DEFENDER"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_PARRY_ATTACKER", numbers.get("PVP_PARRY_ATTACKER"), 0D, 100D);
            ServerSettingsBudget.finite("PVP_ARMOR_DIVISOR", numbers.get("PVP_ARMOR_DIVISOR"), .01D, 10000D);
            ServerSettingsBudget.finite("PVP_GUARD_ARMOR_MAX_REDUCTION", numbers.get("PVP_GUARD_ARMOR_MAX_REDUCTION"), 0D, 1D);
            ServerSettingsBudget.finite("PVP_PROJECTILE_MULTIPLIER", numbers.get("PVP_PROJECTILE_MULTIPLIER"), 0D, 100D);
            var switches = Map.ofEntries(
                Map.entry("AUTOMATIC_COMPATIBILITY", AUTOMATIC_COMPATIBILITY.get()),
                Map.entry(ResurrectionExecutionArbitration.CONFIG_KEY, RESURRECTION_EXECUTION_COMPATIBILITY.get()),
                Map.entry("EXECUTION_RANGE_SCALING_ENABLED", EXECUTION_RANGE_SCALING_ENABLED.get()),
                Map.entry("PVP_POSTURE_ENABLED", PVP_POSTURE_ENABLED.get()),
                Map.entry("PVP_ASSASSINATION_ENABLED", PVP_ASSASSINATION_ENABLED.get()),
                Map.entry("GUARD_BREAK_SOUND_ENABLED", GUARD_BREAK_SOUND_ENABLED.get()),
                Map.entry("GUARD_POSTURE_DAMAGE_ENABLED", GUARD_POSTURE_DAMAGE_ENABLED.get()));
            var candidate = new LocalSettings(blacklist, attack, parry, allow, deny, numbers, switches);
            ServerSettingsBudget.validate(blacklist, allow, deny, candidate.range(), ServerSettingsBudget.FORGE_LIMIT);
            if (PostureConfigPolicy.isParryRangeInverted(candidate.number("PARRY_BASE_MAX_PERCENT"), candidate.number("PARRY_BASE_MIN_PERCENT"))) {
                LOGGER.warn(PostureConfigPolicy.INVERTED_PARRY_RANGE_WARNING, candidate.number("PARRY_BASE_MIN_PERCENT"), candidate.number("PARRY_BASE_MAX_PERCENT"));
            }
            local = candidate;
            localConfigReady = true;
            return true;
        } catch (RuntimeException invalid) {
            LOGGER.error("EFPI rejected entire server config; {}: {}",
                    localConfigReady ? "retaining previous valid settings" : "using fail-closed compatibility and default combat balance; correct the config",
                    invalid.getMessage());
            return false;
        }
    }


    private static void synchronizeReloadedSettings() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }

        server.execute(() -> {
            ServerSettingsSyncPacket packet = ServerSettingsSyncPacket.current();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                BridgeNetwork.sendPlayer(player, packet);
            }
        });
    }

    private static Snapshot effectiveClientSnapshot() {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return null;
        }
        try {
            if (EffectiveSide.get() != LogicalSide.CLIENT) {
                return null;
            }
        } catch (Throwable ignored) {
            return null;
        }
        Snapshot snapshot = remoteSnapshot;
        return snapshot != null ? snapshot : CLIENT_FAIL_CLOSED_DEFAULTS;
    }

    /** Server policy synchronized to clients: compatibility, execution range and PvP permission. */
    public record Snapshot(
            Set<ResourceLocation> entityBlacklist,
            boolean enableVanillaHumanoidCompatibility,
            boolean enableExtendedHumanoidCompatibility,
            boolean enableVanillaSpiderCompatibility,
            Set<String> modAllowlist,
            Set<String> modDenylist,
            double executionRangeMultiplier,
            boolean pvpEnabled, boolean pvpAssassinationEnabled) {
        public Snapshot {
            if (!Double.isFinite(executionRangeMultiplier) || executionRangeMultiplier < 0.0D) {
                executionRangeMultiplier = 0.0D;
            }
            entityBlacklist = entityBlacklist == null ? Set.of() : Set.copyOf(entityBlacklist);
            modAllowlist = modAllowlist == null ? Set.of() : Set.copyOf(modAllowlist);
            modDenylist = modDenylist == null ? Set.of() : Set.copyOf(modDenylist);
        }
    }

    private PostureServerConfig() {
    }
}
