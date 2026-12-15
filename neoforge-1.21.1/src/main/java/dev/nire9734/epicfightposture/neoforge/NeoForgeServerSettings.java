package dev.nire9734.epicfightposture.neoforge;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureConfigEntries;
import dev.nire9734.epicfightposture.ExecutionRange;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import dev.nire9734.epicfightposture.PostureConfigPolicy;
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

    private record LocalSettings(Snapshot snapshot,
                                 Map<ResourceLocation, Float> attackDamageMultipliers,
                                 Map<ResourceLocation, Float> parryDamageMultipliers) {}

    private static final Snapshot CLIENT_FAIL_CLOSED = new Snapshot(
            false, false, false, Set.of(), Set.of(), Set.of(), 0.0D, false, false);
    private static volatile LocalSettings local;
    private static volatile boolean localConfigReady;
    private static volatile Snapshot remote;
    private static final AtomicInteger EARLY_PATCH_APPROVALS = new AtomicInteger();

    public static synchronized void invalidateLocal() {
        local = null;
        localConfigReady = true;
        warnIfParryRangeInverted();
    }

    /** Diagnostics only: a failed read must never interrupt config loading. */
    private static void warnIfParryRangeInverted() {
        try {
            double max = NeoForgePostureConfig.PARRY_BASE_MAX_PERCENT.get();
            double min = NeoForgePostureConfig.PARRY_BASE_MIN_PERCENT.get();
            if (PostureConfigPolicy.isParryRangeInverted(max, min)) {
                LOGGER.warn(PostureConfigPolicy.INVERTED_PARRY_RANGE_WARNING, min, max);
            }
        } catch (RuntimeException ignored) {
            // The balance math already orders the range; the warning is optional.
        }
    }

    /**
     * Effective execution range multiplier from this installation's server.toml
     * (server side); 0.0 when weapon scaling is switched off.
     */
    public static double serverExecutionRangeMultiplier() {
        try {
            return NeoForgePostureConfig.EXECUTION_RANGE_SCALING_ENABLED.get()
                    ? NeoForgePostureConfig.EXECUTION_RANGE_MULTIPLIER.get() : 0.0D;
        } catch (RuntimeException notLoaded) {
            return 0.0D;
        }
    }

    public static boolean serverPvpEnabled() {
        try {
            return ExecutionRange.effectiveServerPvp(NeoForgePostureConfig.PVP_POSTURE_ENABLED.get(), ServerLifecycleHooks.getCurrentServer());
        } catch (RuntimeException notLoaded) {
            return false;
        }
    }

    public static boolean serverPvpAssassinationEnabled() {
        try { return serverPvpEnabled() && NeoForgePostureConfig.PVP_ASSASSINATION_ENABLED.get(); }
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
        Snapshot cached = localSettings().snapshot();
        // The cache may have been populated before a server existed. Do not send
        // a stale PvP permission after starting another integrated server.
        boolean pvp = serverPvpEnabled();
        boolean assassination = serverPvpAssassinationEnabled();
        if (cached.pvpEnabled() == pvp && cached.pvpAssassinationEnabled() == assassination) return cached;
        return new Snapshot(cached.vanillaHumanoid(), cached.extendedHumanoid(), cached.vanillaSpider(),
                cached.entityBlacklist(), cached.modAllowlist(), cached.modDenylist(),
                cached.executionRangeMultiplier(), pvp, assassination);
    }

    /** Server-only attack damage multiplier; an entity override replaces the global one. */
    public static float attackPostureDamageMultiplier(ResourceLocation id) {
        LocalSettings settings = localSettings();
        return PostureConfigEntries.multiplierFor(id, settings.attackDamageMultipliers(),
                NeoForgePostureConfig.ATTACK_POSTURE_DAMAGE_MULTIPLIER.get().floatValue());
    }

    /** Server-only parry damage multiplier; an entity override replaces the global one. */
    public static float parryPostureDamageMultiplier(ResourceLocation id) {
        LocalSettings settings = localSettings();
        return PostureConfigEntries.multiplierFor(id, settings.parryDamageMultipliers(),
                NeoForgePostureConfig.PARRY_POSTURE_DAMAGE_MULTIPLIER.get().floatValue());
    }

    private static LocalSettings localSettings() {
        LocalSettings result = local;
        if (result == null) {
            synchronized (NeoForgeServerSettings.class) {
                result = local;
                if (result == null) {
                    boolean automatic = NeoForgePostureConfig.AUTOMATIC_COMPATIBILITY.get();
                    Snapshot snapshot = new Snapshot(
                            automatic, automatic, automatic,
                            PostureConfigEntries.entityBlacklist(NeoForgePostureConfig.ENTITY_BLACKLIST.get(),
                                    ResourceLocation::tryParse,
                                    raw -> LOGGER.warn("Ignoring invalid entity ID '{}' in entities.entity_blacklist", raw)),
                            parseNamespaces(NeoForgePostureConfig.MOD_ALLOWLIST.get(), "compatibility.mod_allowlist"),
                            parseNamespaces(NeoForgePostureConfig.MOD_DENYLIST.get(), "compatibility.mod_denylist"),
                            serverExecutionRangeMultiplier(), serverPvpEnabled(), serverPvpAssassinationEnabled());
                    Map<ResourceLocation, Float> attackOverrides = PostureConfigEntries.entityMultipliers(
                            NeoForgePostureConfig.ATTACK_POSTURE_DAMAGE_MULTIPLIERS.get(), ResourceLocation::tryParse,
                            raw -> LOGGER.warn("Ignoring invalid entity multiplier '{}' in entities.attack_posture_damage_multipliers", raw));
                    Map<ResourceLocation, Float> parryOverrides = PostureConfigEntries.entityMultipliers(
                            NeoForgePostureConfig.PARRY_POSTURE_DAMAGE_MULTIPLIERS.get(), ResourceLocation::tryParse,
                            raw -> LOGGER.warn("Ignoring invalid entity multiplier '{}' in entities.parry_posture_damage_multipliers", raw));
                    result = new LocalSettings(snapshot, attackOverrides, parryOverrides);
                    local = result;
                }
            }
        }
        return result;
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
            return NeoForgePostureConfig.AUTOMATIC_COMPATIBILITY.get();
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

    private static Set<String> parseNamespaces(List<? extends String> entries, String configPath) {
        Set<String> parsed = new HashSet<>();
        for (String entry : entries) {
            String id = entry == null ? "" : entry.trim();
            ResourceLocation check = ResourceLocation.tryParse(id + ":efpi_probe");
            if (id.isEmpty() || id.length() > 128 || check == null || !check.getNamespace().equals(id)
                    || !"efpi_probe".equals(check.getPath())) {
                LOGGER.warn("Ignoring invalid mod ID '{}' in {}", entry, configPath);
                continue;
            }
            parsed.add(id);
        }
        return Set.copyOf(parsed);
    }

    private NeoForgeServerSettings() {}
}
