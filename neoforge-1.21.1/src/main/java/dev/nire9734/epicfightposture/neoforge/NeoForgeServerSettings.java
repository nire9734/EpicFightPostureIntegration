package dev.nire9734.epicfightposture.neoforge;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureConfigEntries;
import dev.nire9734.epicfightposture.ServerSettingsBudget;
import dev.nire9734.epicfightposture.ExecutionRange;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import dev.nire9734.epicfightposture.PostureConfigPolicy;
import dev.nire9734.epicfightposture.ResurrectionExecutionArbitration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.LogicalSide;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.EffectiveSide;
import org.slf4j.Logger;

/**
 * Authoritative server settings used by client-side automatic renderer patches.
 * The logical client fails closed until the server sends its policy; the logical
 * server (including integrated servers) always uses its own config.
 */
public final class NeoForgeServerSettings {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Server policy synchronized to clients: compatibility, execution range and PvP permission. */
    public record Snapshot(
            boolean vanillaHumanoid,
            boolean extendedHumanoid,
            boolean vanillaSpider,
            Set<ResourceLocation> entityBlacklist,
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

        public boolean allows(ResourceLocation id) {
            return id != null && !entityBlacklist.contains(id)
                    && PostureConfigPolicy.allowsAutomatic(
                            vanillaHumanoid && extendedHumanoid && vanillaSpider,
                            id.getNamespace(), modAllowlist, modDenylist);
        }

        /** Forge only suppresses an existing patch when EFPI itself owns it. */
        public boolean blocksPosture(ResourceLocation id, boolean efpiOwned) {
            return PostureConfigPolicy.blocksPosture(id, entityBlacklist, efpiOwned, allows(id));
        }
    }

    private static final Snapshot CLIENT_FAIL_CLOSED = new Snapshot(
            false, false, false, Set.of(), Set.of(), Set.of(), 0.0D, false, false);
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
    private static volatile Snapshot remote;
    private static final AtomicInteger EARLY_PATCH_APPROVALS = new AtomicInteger();

    public static synchronized boolean invalidateLocal() {
        try {
            var rawBlacklist = NeoForgePostureConfig.ENTITY_BLACKLIST.get();
            var rawAttack = NeoForgePostureConfig.ATTACK_POSTURE_DAMAGE_MULTIPLIERS.get();
            var rawParry = NeoForgePostureConfig.PARRY_POSTURE_DAMAGE_MULTIPLIERS.get();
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
            var allow = ServerSettingsBudget.namespaces(NeoForgePostureConfig.MOD_ALLOWLIST.get(), "mod_allowlist");
            var deny = ServerSettingsBudget.namespaces(NeoForgePostureConfig.MOD_DENYLIST.get(), "mod_denylist");
            var numbers = Map.ofEntries(
                Map.entry("ATTACK_POSTURE_DAMAGE_MULTIPLIER", NeoForgePostureConfig.ATTACK_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("PARRY_POSTURE_DAMAGE_MULTIPLIER", NeoForgePostureConfig.PARRY_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("GUARD_POSTURE_DAMAGE_MULTIPLIER", NeoForgePostureConfig.GUARD_POSTURE_DAMAGE_MULTIPLIER.get()),
                Map.entry("PROJECTILE_DEFENSE_POSTURE_MULTIPLIER", NeoForgePostureConfig.PROJECTILE_DEFENSE_POSTURE_MULTIPLIER.get()),
                Map.entry("EXECUTION_RANGE_MULTIPLIER", NeoForgePostureConfig.EXECUTION_RANGE_MULTIPLIER.get()),
                Map.entry("PARRY_BASE_MAX_PERCENT", NeoForgePostureConfig.PARRY_BASE_MAX_PERCENT.get()),
                Map.entry("PARRY_BASE_MIN_PERCENT", NeoForgePostureConfig.PARRY_BASE_MIN_PERCENT.get()),
                Map.entry("POSTURE_BREAK_RESISTANCE_STEP", NeoForgePostureConfig.POSTURE_BREAK_RESISTANCE_STEP.get()),
                Map.entry("POSTURE_BREAK_RESISTANCE_MAX", NeoForgePostureConfig.POSTURE_BREAK_RESISTANCE_MAX.get()),
                Map.entry("REGEN_DELAY_SECONDS", NeoForgePostureConfig.REGEN_DELAY_SECONDS.get()),
                Map.entry("REGEN_RATE_PERCENT", NeoForgePostureConfig.REGEN_PERCENT_PER_SECOND.get()),
                Map.entry("PVP_MAX", NeoForgePostureConfig.PVP_MAX.get()),
                Map.entry("PVP_REGEN_DELAY", NeoForgePostureConfig.PVP_REGEN_DELAY.get()),
                Map.entry("PVP_HIT_COEFFICIENT", NeoForgePostureConfig.PVP_HIT_COEFFICIENT.get()),
                Map.entry("PVP_GUARD_ATTACKER", NeoForgePostureConfig.PVP_GUARD_ATTACKER.get()),
                Map.entry("PVP_GUARD_DEFENDER", NeoForgePostureConfig.PVP_GUARD_DEFENDER.get()),
                Map.entry("PVP_IMPACT_ATTACKER", NeoForgePostureConfig.PVP_IMPACT_ATTACKER.get()),
                Map.entry("PVP_IMPACT_DEFENDER", NeoForgePostureConfig.PVP_IMPACT_DEFENDER.get()),
                Map.entry("PVP_PARRY_ATTACKER", NeoForgePostureConfig.PVP_PARRY_ATTACKER.get()),
                Map.entry("PVP_ARMOR_DIVISOR", NeoForgePostureConfig.PVP_ARMOR_DIVISOR.get()),
                Map.entry("PVP_GUARD_ARMOR_MAX_REDUCTION", NeoForgePostureConfig.PVP_GUARD_ARMOR_MAX_REDUCTION.get()),
                Map.entry("PVP_PROJECTILE_MULTIPLIER", NeoForgePostureConfig.PVP_PROJECTILE_MULTIPLIER.get()));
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
                Map.entry("AUTOMATIC_COMPATIBILITY", NeoForgePostureConfig.AUTOMATIC_COMPATIBILITY.get()),
                Map.entry(ResurrectionExecutionArbitration.CONFIG_KEY,
                        NeoForgePostureConfig.RESURRECTION_EXECUTION_COMPATIBILITY.get()),
                Map.entry("EXECUTION_RANGE_SCALING_ENABLED", NeoForgePostureConfig.EXECUTION_RANGE_SCALING_ENABLED.get()),
                Map.entry("PVP_POSTURE_ENABLED", NeoForgePostureConfig.PVP_POSTURE_ENABLED.get()),
                Map.entry("PVP_ASSASSINATION_ENABLED", NeoForgePostureConfig.PVP_ASSASSINATION_ENABLED.get()),
                Map.entry("GUARD_BREAK_SOUND_ENABLED", NeoForgePostureConfig.GUARD_BREAK_SOUND_ENABLED.get()),
                Map.entry("GUARD_POSTURE_DAMAGE_ENABLED", NeoForgePostureConfig.GUARD_POSTURE_DAMAGE_ENABLED.get()));
            var candidate = new LocalSettings(blacklist, attack, parry, allow, deny, numbers, switches);
            ServerSettingsBudget.validate(blacklist, allow, deny, candidate.range(), ServerSettingsBudget.NEOFORGE_LIMIT);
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
        Snapshot snapshot = remote;
        return snapshot != null && snapshot.pvpEnabled() && snapshot.pvpAssassinationEnabled();
    }

    public static boolean clientPvpEnabled() {
        Snapshot snapshot = remote;
        return snapshot != null && snapshot.pvpEnabled();
    }

    /** The server's synchronized multiplier on a client; Combat Evolution defaults until it arrives. */
    public static double clientExecutionRangeMultiplier() {
        Snapshot fromServer = remote;
        return fromServer == null ? 0.0D : fromServer.executionRangeMultiplier();
    }

    public static Snapshot localSnapshot() {
        LocalSettings current = local;
        boolean automatic = current.flag("AUTOMATIC_COMPATIBILITY");
        boolean pvp = ExecutionRange.effectiveServerPvp(current.flag("PVP_POSTURE_ENABLED"), ServerLifecycleHooks.getCurrentServer());
        return new Snapshot(automatic, automatic, automatic, current.blacklist(), current.allow(),
                current.deny(), current.range(), pvp, pvp && current.flag("PVP_ASSASSINATION_ENABLED"));
    }

    public static float attackPostureDamageMultiplier(ResourceLocation id) {
        LocalSettings current = local;
        return PostureConfigEntries.multiplierFor(id, current.attack(), current.number("ATTACK_POSTURE_DAMAGE_MULTIPLIER").floatValue());
    }

    public static float parryPostureDamageMultiplier(ResourceLocation id) {
        LocalSettings current = local;
        return PostureConfigEntries.multiplierFor(id, current.parry(), current.number("PARRY_POSTURE_DAMAGE_MULTIPLIER").floatValue());
    }

    public static Snapshot effectiveSnapshot() {
        if (FMLEnvironment.dist == Dist.CLIENT && EffectiveSide.get() == LogicalSide.CLIENT) {
            Snapshot fromServer = remote;
            return fromServer != null ? fromServer : CLIENT_FAIL_CLOSED;
        }
        return localSnapshot();
    }

    public static boolean allows(ResourceLocation id) {
        // The remote policy is authoritative but must not undo local safety exclusions.
        return isLocalAutomaticCompatibilityEnabled()
                && !isLocalSafetyExcluded(id) && effectiveSnapshot().allows(id);
    }

    /** Prepare a safe client attachment while waiting for policy, without activating it. */
    public static boolean canPrepareAutomaticPatch(ResourceLocation id) {
        boolean localSafetyAllows = id != null && isLocalAutomaticCompatibilityEnabled()
                && !isLocalSafetyExcluded(id);
        if (!localSafetyAllows) return false;
        boolean waiting = effectiveSnapshot() == CLIENT_FAIL_CLOSED;
        boolean permitted = PostureConfigPolicy.canPreparePatch(true, waiting, allows(id));
        if (permitted && waiting) EARLY_PATCH_APPROVALS.incrementAndGet();
        return permitted;
    }

    /** A local OFF is an opt-out even if the remote server enables automation. */
    public static boolean isLocalAutomaticCompatibilityEnabled() {
        if (!localConfigReady) return false;
        try {
            return acceptedFlag("AUTOMATIC_COMPATIBILITY");
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    /** Read the single COMMON blacklist locally, before the server can synchronize policy. */
    public static boolean isLocalSafetyExcluded(ResourceLocation id) {
        return FMLEnvironment.dist == Dist.CLIENT && id != null
                && localSnapshot().entityBlacklist().contains(id);
    }

    public static boolean hasRegistryCandidates() {
        return isLocalAutomaticCompatibilityEnabled();
    }

    /** Prepare a client-side superset only until a server policy is known. */
    public static boolean canRegister(ResourceLocation id) {
        if (id == null || !isLocalAutomaticCompatibilityEnabled() || isLocalSafetyExcluded(id)) return false;
        if (FMLEnvironment.dist == Dist.CLIENT) {
            Snapshot serverPolicy = remote;
            return serverPolicy == null || serverPolicy.allows(id);
        }
        return localSnapshot().allows(id);
    }

    public static void applyRemoteSnapshot(Snapshot snapshot) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            boolean firstPolicy = remote == null && snapshot != null;
            remote = snapshot;
            if (firstPolicy) {
                LOGGER.info("EFPI received server settings; {} automatic patch preparation(s) approved before policy sync",
                        EARLY_PATCH_APPROVALS.getAndSet(0));
            }
        }
    }

    public static void clearRemoteSnapshot() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            remote = null;
            EARLY_PATCH_APPROVALS.set(0);
        }
    }

    private NeoForgeServerSettings() {}
}
