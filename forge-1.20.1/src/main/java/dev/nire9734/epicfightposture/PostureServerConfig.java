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

    private static volatile Set<ResourceLocation> blacklist = Set.of();
    private static volatile boolean localConfigReady;
    private static volatile Map<ResourceLocation, Float> attackDamageMultipliers = Map.of();
    private static volatile Map<ResourceLocation, Float> parryDamageMultipliers = Map.of();
    private static volatile Set<String> modAllowlist = Set.of();
    private static volatile Set<String> modDenylist = Set.of();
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
        float multiplier = PostureConfigEntries.multiplierFor(entityId, attackDamageMultipliers,
                ATTACK_POSTURE_DAMAGE_MULTIPLIER.get().floatValue());
        return BASE_ATTACK_POSTURE_COEFFICIENT * multiplier;
    }

    /** Entity override replaces the global parry multiplier. */
    public static float parryPostureDamageMultiplier(ResourceLocation entityId) {
        return PostureConfigEntries.multiplierFor(entityId, parryDamageMultipliers,
                PARRY_POSTURE_DAMAGE_MULTIPLIER.get().floatValue());
    }

    /** Maximum base parry fraction, for innate EHP <= 20 (independent of current HP). */
    public static float parryBaseMaxFraction() {
        return PARRY_BASE_MAX_PERCENT.get().floatValue() / 100.0F;
    }

    /** Minimum base parry fraction, as innate EHP approaches infinity (independent of current HP). */
    public static float parryBaseMinFraction() {
        return PARRY_BASE_MIN_PERCENT.get().floatValue() / 100.0F;
    }

    /** Added resistance per completed posture break, e.g. 1.0 means +100% each time. */
    public static float postureBreakResistanceStep() {
        return POSTURE_BREAK_RESISTANCE_STEP.get().floatValue();
    }

    /** Upper cap for the required posture-damage multiplier. */
    public static float postureBreakResistanceMax() {
        return POSTURE_BREAK_RESISTANCE_MAX.get().floatValue();
    }

    /** Server-side delay before ordinary posture regeneration begins. */
    public static float postureRegenDelaySeconds() {
        return REGEN_DELAY_SECONDS.get().floatValue();
    }

    /** Constant fraction of maximum posture regenerated per second after the delay. */
    public static float postureRegenFractionPerSecond() {
        return REGEN_RATE_PERCENT.get().floatValue() / 100.0F;
    }

    /**
     * Effective execution range multiplier from this installation's server.toml
     * (server side); 0.0 when weapon scaling is switched off.
     */
    public static double serverExecutionRangeMultiplier() {
        try {
            return EXECUTION_RANGE_SCALING_ENABLED.get() ? EXECUTION_RANGE_MULTIPLIER.get() : 0.0D;
        } catch (RuntimeException notLoaded) {
            return 0.0D;
        }
    }

    public static boolean serverPvpEnabled() {
        try {
            return ExecutionRange.effectiveServerPvp(PVP_POSTURE_ENABLED.get(), ServerLifecycleHooks.getCurrentServer());
        } catch (RuntimeException notLoaded) {
            return false;
        }
    }

    public static boolean serverPvpAssassinationEnabled() {
        try { return serverPvpEnabled() && PVP_ASSASSINATION_ENABLED.get(); }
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
        return AUTOMATIC_COMPATIBILITY.get();
    }

    /** Can be used before the remote server policy arrives or any renderer is inspected. */
    public static boolean isLocalAutomaticCompatibilityEnabled() {
        if (!localConfigReady) return false;
        try {
            return AUTOMATIC_COMPATIBILITY.get();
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
        Set<String> allow = snapshot != null ? snapshot.modAllowlist() : modAllowlist;
        Set<String> deny = snapshot != null ? snapshot.modDenylist() : modDenylist;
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
        return PostureConfigPolicy.isExcluded(entityId, blacklist,
                snapshot == null ? Set.of() : snapshot.entityBlacklist());
    }

    /** The local copy of the one blacklist, for pre-sync client renderer discovery. */
    public static boolean isLocalSafetyExcluded(ResourceLocation entityId) {
        return FMLEnvironment.dist == Dist.CLIENT && entityId != null && blacklist.contains(entityId);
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
        boolean automatic = AUTOMATIC_COMPATIBILITY.get();
        return new Snapshot(
                blacklist,
                automatic,
                automatic,
                automatic,
                modAllowlist,
                modDenylist,
                serverExecutionRangeMultiplier(), serverPvpEnabled(), serverPvpAssassinationEnabled()
        );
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
            refreshCachedSettings();
            synchronizeReloadedSettings();
        }
    }

    private static void refreshCachedSettings() {
        blacklist = parseEntityBlacklist();
        attackDamageMultipliers = parseEntityMultipliers(ATTACK_POSTURE_DAMAGE_MULTIPLIERS,
                "entities.attack_posture_damage_multipliers");
        parryDamageMultipliers = parseEntityMultipliers(PARRY_POSTURE_DAMAGE_MULTIPLIERS,
                "entities.parry_posture_damage_multipliers");
        modAllowlist = parseModIds(MOD_ALLOWLIST.get(), "compatibility.mod_allowlist");
        modDenylist = parseModIds(MOD_DENYLIST.get(), "compatibility.mod_denylist");
        warnIfParryRangeInverted();
        localConfigReady = true;
    }

    /** Diagnostics only: a failed read must never interrupt config loading. */
    private static void warnIfParryRangeInverted() {
        try {
            double max = PARRY_BASE_MAX_PERCENT.get();
            double min = PARRY_BASE_MIN_PERCENT.get();
            if (PostureConfigPolicy.isParryRangeInverted(max, min)) {
                LOGGER.warn(PostureConfigPolicy.INVERTED_PARRY_RANGE_WARNING, min, max);
            }
        } catch (RuntimeException ignored) {
            // The balance math already orders the range; the warning is optional.
        }
    }

    private static Set<ResourceLocation> parseEntityBlacklist() {
        return PostureConfigEntries.entityBlacklist(ENTITY_BLACKLIST.get(), ResourceLocation::tryParse,
                raw -> LOGGER.warn("Ignoring invalid entity ID '{}' in entities.entity_blacklist", raw));
    }

    private static Map<ResourceLocation, Float> parseEntityMultipliers(
            ForgeConfigSpec.ConfigValue<List<? extends String>> entries, String configPath) {
        return PostureConfigEntries.entityMultipliers(entries.get(), ResourceLocation::tryParse,
                raw -> LOGGER.warn("Ignoring invalid entity multiplier '{}' in {}", raw, configPath));
    }

    private static Set<String> parseModIds(List<? extends String> rawIds, String configPath) {
        Set<String> parsed = new HashSet<>();
        for (String rawId : rawIds) {
            String modId = rawId == null ? "" : rawId.trim();
            ResourceLocation probe = ResourceLocation.tryParse(modId + ":efpi_probe");
            if (modId.isEmpty()
                    || probe == null
                    || !modId.equals(probe.getNamespace())
                    || !"efpi_probe".equals(probe.getPath())) {
                LOGGER.warn("Ignoring invalid mod ID '{}' in {}", rawId, configPath);
                continue;
            }
            parsed.add(modId);
        }
        return Set.copyOf(parsed);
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
