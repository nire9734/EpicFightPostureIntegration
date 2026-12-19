package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.AutomaticPatchSafety;
import dev.nire9734.epicfightposture.MoreHitboxesMultipartCompatibility;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import dev.nire9734.epicfightposture.PostureServerConfig;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.provider.EntityPatchProvider;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Lightweight EF patch registration for automatically detected renderer-compatible entities. */
@Mod.EventBusSubscriber(
        modid = EpicFightPostureIntegration.MODID,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class VanillaHumanoidCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<ResourceLocation, CompatibilityKind> cachedDetected = Map.of();
    private static volatile Set<ResourceLocation> externallyPatched = Set.of();
    private static final Map<ResourceLocation, CompatibilityKind> registeredByEfpi = new HashMap<>();
    private static final Map<ResourceLocation, AssetAccessor<? extends Armature>> runtimeArmatures = new HashMap<>();
    private static final Set<ResourceLocation> runtimeRejected = new HashSet<>();
    private static final ClassValue<Boolean> STRUCTURAL_MULTIPART = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return MoreHitboxesMultipartCompatibility.hasCustomMultipartContract(type, Entity.class, Mob.class);
        }
    };

    public enum CompatibilityKind {
        VANILLA_HUMANOID,
        EXTENDED_HUMANOID,
        VANILLA_SPIDER
    }

    public static void bootstrap() {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            RendererDiscoveryStore.ActiveTargets active =
                    RendererDiscoveryStore.bootstrap(HumanoidEnvironmentFingerprint.current(),
                            FMLPaths.CONFIGDIR.get());
            cachedDetected = buildKindMap(
                    active.vanillaHumanoid(),
                    active.extendedHumanoid(),
                    active.vanillaSpider()
            );
        } else {
            // Client renderer compatibility is rediscovered and validated every launch.
            // The current result stays in memory only; no client discovery file is needed.
            cachedDetected = Map.of();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static synchronized void onEntityPatchRegistry(EntityPatchRegistryEvent event) {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            RendererDiscoveryReportProcessor.invalidateRuntimeValidation();
        }
        Map<ResourceLocation, CompatibilityKind> previousOwnership = new HashMap<>(registeredByEfpi);
        registeredByEfpi.clear();
        runtimeRejected.clear();

        // Snapshot everything that already owns an Epic Fight patch before EFPI
        // adds its lightweight compatibility patches. At LOWEST priority this also
        // includes patches registered by other mods during the same registry event.
        Set<ResourceLocation> existingPatchIds = new HashSet<>();
        for (EntityType<?> entityType : event.getTypeEntry().keySet()) {
            ResourceLocation id = EntityType.getKey(entityType);
            if (id != null) {
                existingPatchIds.add(id);
            }
        }

        for (Map.Entry<ResourceLocation, CompatibilityKind> target : cachedDetected.entrySet()) {
            ResourceLocation entityId = target.getKey();
            CompatibilityKind kind = target.getValue();
            if (isLocallyExcluded(entityId)
                    || PostureServerConfig.isBlacklisted(entityId)
                    || !PostureServerConfig.isAutomaticCompatibilityAllowed(entityId)
                    || !compatibilityKindEnabled(kind)) {
                continue;
            }

            EntityType<?> entityType = ForgeRegistries.ENTITY_TYPES.getValue(entityId);
            if (entityType == null || entityType == EntityType.PLAYER) {
                continue;
            }

            if (event.getTypeEntry().containsKey(entityType)) {
                // Epic Fight can recreate this event without restarting Minecraft.
                // Its map may still hold our previous entry; it is not an addon.
                if (previousOwnership.get(entityId) == kind
                        && EpicFightPatchOwnership.isOwnedEventRegistration(
                                entityType, event.getTypeEntry().get(entityType))) {
                    registeredByEfpi.put(entityId, kind);
                    existingPatchIds.remove(entityId);
                }
                continue;
            }

            EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
            if (previousOwnership.get(entityId) == kind
                    && state == EpicFightPatchOwnership.State.OWNED) {
                // A custom runtime provider from the previous world is still
                // installed. Keep its ownership rather than classing it as foreign.
                registeredByEfpi.put(entityId, kind);
                existingPatchIds.remove(entityId);
                continue;
            }
            if (existingPatchIds.contains(entityId) || state != EpicFightPatchOwnership.State.MISSING) {
                continue;
            }

            // Epic Fight 1.20.1 does not expose CUSTOM_CAPABILITIES through
            // getPatchedEntities(). Respect addon-owned custom patches explicitly;
            // replacing one can invalidate the addon's patched renderer contract.
            if (EpicFightPatchOwnership.hasCustomPatch(entityType)) {
                existingPatchIds.add(entityId);
                LOGGER.debug("EFPI skipped automatic compatibility for {} because an Epic Fight custom patch is already registered",
                        entityId);
                continue;
            }

            try {
                registerIntoEvent(event, entityType, kind);
                EpicFightPatchOwnership.recordEventRegistration(
                        entityType, event.getTypeEntry().get(entityType));
                registeredByEfpi.put(entityId, kind);
            } catch (RuntimeException | LinkageError exception) {
                // A broken third-party type must not abort Epic Fight's entire
                // registration event and prevent the world from starting.
                event.getTypeEntry().remove(entityType);
                LOGGER.warn("EFPI skipped unsafe automatic patch registry target {}", entityId, exception);
            }
        }
        externallyPatched = Set.copyOf(existingPatchIds);
    }

    /** True only when EFPI actually owns the active lightweight registration in this JVM. */
    public static synchronized boolean isRegisteredByEfpi(ResourceLocation id) {
        if (id == null || !registeredByEfpi.containsKey(id)) return false;
        EntityType<?> type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id);
        return EpicFightPatchOwnership.state(type) == EpicFightPatchOwnership.State.OWNED;
    }

    /** True when Epic Fight or another mod already owned a patch before EFPI registration. */
    public static boolean isExternallyPatched(ResourceLocation id) {
        return id != null && externallyPatched.contains(id);
    }

    /** Immutable snapshot used by client renderer discovery to exclude existing patches entirely. */
    public static Set<ResourceLocation> externallyPatchedIds() {
        return externallyPatched;
    }

    /** Returns whether server-authoritative settings permit this EFPI-owned lightweight patch. */
    public static synchronized boolean isCompatibilityEnabled(ResourceLocation id) {
        if (id == null || runtimeRejected.contains(id) || isLocallyExcluded(id)) {
            return false;
        }
        CompatibilityKind kind = registeredByEfpi.get(id);
        return kind != null && isRegisteredByEfpi(id)
                && (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                    || RendererDiscoveryStore.isRuntimeApproved(id, RendererDiscoveryRuntime.Kind.valueOf(kind.name())))
                && !PostureServerConfig.isExplicitlyBlacklisted(id)
                && PostureServerConfig.isAutomaticCompatibilityAllowed(id)
                && compatibilityKindEnabled(kind);
    }

    public static boolean isCompatibilityEnabled(EntityType<?> entityType) {
        return entityType != null && isCompatibilityEnabled(EntityType.getKey(entityType));
    }

    /** Only an authenticated OP discovery report may activate a dedicated-server provider at runtime. */
    public static synchronized boolean registerTrustedDedicatedTarget(
            ResourceLocation id, RendererDiscoveryRuntime.Kind kind) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || id == null || kind == null
                || !RendererDiscoveryStore.isRuntimeApproved(id, kind)
                || PostureServerConfig.isExplicitlyBlacklisted(id)
                || !PostureServerConfig.isAutomaticCompatibilityAllowed(id)) {
            return false;
        }
        CompatibilityKind target = CompatibilityKind.valueOf(kind.name());
        if (!compatibilityKindEnabled(target)) return false;
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        return type != null && type != EntityType.PLAYER
                && registerDiscoveredAtRuntime(type, target);
    }

    public static synchronized boolean registerDiscoveredAtRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind) {
        return registerDiscoveredAtRuntime(entityType, kind, null);
    }

    /**
     * Installs a client/runtime automatic-compatibility patch with an optional
     * model-specific armature. Dedicated-server registry bootstrap intentionally
     * keeps using the canonical BIPED/SPIDER armatures until body-profile data is
     * part of the trusted discovery protocol.
     */
    public static synchronized boolean registerDiscoveredAtRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        if (entityType == null || entityType == EntityType.PLAYER || kind == null) {
            return false;
        }

        ResourceLocation id = EntityType.getKey(entityType);
        // Client discovery happens before a multiplayer server can synchronize its
        // policy. Prepare every safe renderer target now; synchronized settings
        // decide whether the lightweight patch is allowed to act after login.
        if (id == null || !PostureServerConfig.mayPrepareAutomaticCompatibility(id)
                || isLocallyExcluded(id) || externallyPatched.contains(id)) {
            traceRegistry(id, "POLICY_OR_EXTERNAL", kind);
            return false;
        }

        EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
        traceRegistry(id, "BEFORE_" + state.name(), kind);
        if (state == EpicFightPatchOwnership.State.UNKNOWN) {
            return false;
        }
        // An addon may have replaced an EFPI patch between world loads.
        // Identity-based ownership checking ensures we never overwrite it.
        if (state == EpicFightPatchOwnership.State.FOREIGN) {
            Set<ResourceLocation> updatedExternal = new HashSet<>(externallyPatched);
            updatedExternal.add(id);
            externallyPatched = Set.copyOf(updatedExternal);
            LOGGER.debug("EFPI skipped automatic compatibility for {} because another Epic Fight patch owns it",
                    id);
            return false;
        }

        CompatibilityKind previous = registeredByEfpi.get(id);
        if (previous != null && previous != kind && state == EpicFightPatchOwnership.State.OWNED) {
            // The patch class/armature is tied to the earlier renderer kind.
            runtimeRejected.add(id);
            return false;
        }

        try {
            if (state == EpicFightPatchOwnership.State.MISSING) {
                registerRuntime(entityType, kind, armatureOverride);
                if (!EpicFightPatchOwnership.recordRuntimeRegistration(entityType)) {
                    traceRegistry(id, "OWNERSHIP_RECORD_FAILED", kind);
                    runtimeRejected.add(id);
                    return false;
                }
            } else {
                Armatures.registerEntityTypeArmature(entityType,
                        kind == CompatibilityKind.VANILLA_SPIDER ? Armatures.SPIDER
                                : armatureOverride != null ? armatureOverride : Armatures.BIPED);
            }
            registeredByEfpi.put(id, kind);
            runtimeRejected.remove(id);
            if (armatureOverride != null) {
                runtimeArmatures.put(id, armatureOverride);
            } else {
                // A successful null override selected the canonical armature,
                // including EXTENDED_HUMANOID. Never recover an older custom rig.
                runtimeArmatures.remove(id);
            }

            Map<ResourceLocation, CompatibilityKind> updated = new HashMap<>(cachedDetected);
            CompatibilityKind previousDetected = updated.put(id, kind);
            if (previousDetected != null && previousDetected != kind) {
                LOGGER.debug("EFPI renderer compatibility kind changed for {} from {} to {}; using the latest scan",
                        id, previousDetected, kind);
            }
            cachedDetected = Map.copyOf(updated);
            traceRegistry(id, "REGISTERED", kind);
            return true;
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to install runtime automatic compatibility patch for {}", id, throwable);
            return false;
        }
    }

    /** Revalidate provider ownership and recover it if a world reload cleared it. */
    public static synchronized boolean refreshRuntimeArmature(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        if (entityType == null || entityType == EntityType.PLAYER
                || kind == null || armatureOverride == null) {
            return false;
        }

        ResourceLocation id = EntityType.getKey(entityType);
        if (id == null || externallyPatched.contains(id) || registeredByEfpi.get(id) != kind) {
            return false;
        }

        return registerDiscoveredAtRuntime(entityType, kind, armatureOverride);
    }

    /**
     * Epic Fight can rebuild its provider maps on integrated-server world
     * changes without rebuilding the client renderers. Rebind only a missing
     * EFPI-owned provider; never replace an unknown or addon-owned one.
     */
    public static synchronized void recoverClientRegistrationsOnWorldJoin() {
        if (FMLEnvironment.dist != Dist.CLIENT
                || !PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) {
            return;
        }
        for (Map.Entry<ResourceLocation, CompatibilityKind> entry : Map.copyOf(registeredByEfpi).entrySet()) {
            ResourceLocation id = entry.getKey();
            if (runtimeRejected.contains(id)) {
                continue;
            }
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type == null) {
                continue;
            }
            EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(type);
            if (state == EpicFightPatchOwnership.State.MISSING
                    || state == EpicFightPatchOwnership.State.OWNED) {
                if (!registerDiscoveredAtRuntime(type, entry.getValue(), runtimeArmatures.get(id))) {
                    runtimeRejected.add(id);
                }
            } else if (state == EpicFightPatchOwnership.State.FOREIGN
                    || state == EpicFightPatchOwnership.State.UNKNOWN) {
                runtimeRejected.add(id);
            }
        }
    }

    /**
     * Called before Epic Fight constructs an entity's capability. Its provider
     * captures the patch at construction time; restoring the registry only on
     * player login is too late for mobs loaded from a saved world.
     *
     * <p>Keep the expensive armature/registry work on the exceptional missing-
     * provider path. Newly spawned mobs with an intact provider are untouched.</p>
     */
    public static synchronized void recoverClientProviderBeforeEntityAttachment(EntityType<?> entityType) {
        if (FMLEnvironment.dist != Dist.CLIENT || entityType == null
                || !PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) {
            return;
        }
        ResourceLocation id = EntityType.getKey(entityType);
        CompatibilityKind kind = registeredByEfpi.get(id);
        if (kind == null || runtimeRejected.contains(id)) {
            return;
        }
        EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
        if (state == EpicFightPatchOwnership.State.MISSING) {
            if (!registerDiscoveredAtRuntime(entityType, kind, runtimeArmatures.get(id))) {
                runtimeRejected.add(id);
            }
        } else if (state == EpicFightPatchOwnership.State.FOREIGN
                || state == EpicFightPatchOwnership.State.UNKNOWN) {
            runtimeRejected.add(id);
        }
    }

    /**
     * Leaves an already-installed EFPI patch physically registered but inert.
     * This is used when a later renderer scan cannot safely rebuild the matching
     * runtime armature. Retaining ownership lets a subsequent scan retry cleanly.
     */
    public static synchronized void rejectRuntimeCompatibility(EntityType<?> entityType) {
        if (entityType == null) {
            return;
        }
        ResourceLocation id = EntityType.getKey(entityType);
        if (id != null && registeredByEfpi.containsKey(id)) {
            runtimeRejected.add(id);
        }
    }

    /**
     * Match client-owned lightweight patches to the renderers that actually passed
     * this scan. A previous failed/replaced model stays inert, while a later
     * successful renderer scan can reactivate an existing EFPI-owned patch.
     *
     * <p>Only used on the client. Server-side authority and ownership are unchanged.</p>
     */
    public static synchronized void reconcileClientRuntimeCompatibility(
            Set<ResourceLocation> verified) {
        ClientRuntimeCompatibilityReconciler.reconcile(
                registeredByEfpi.keySet(), verified, runtimeRejected);
    }

    public static boolean isCompatibilityBlacklisted(EntityType<?> entityType) {
        return entityType == null || PostureServerConfig.isBlacklisted(EntityType.getKey(entityType));
    }

    /** Stores renderer targets that passed the current client compatibility preparation in memory. */
    public static synchronized void replaceDetectedCache(
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider) {
        cachedDetected = buildKindMap(vanillaHumanoid, extendedHumanoid, vanillaSpider);
    }

    private static boolean compatibilityKindEnabled(CompatibilityKind kind) {
        return switch (kind) {
            case VANILLA_HUMANOID -> PostureServerConfig.vanillaHumanoidCompatibilityEnabled();
            case EXTENDED_HUMANOID -> PostureServerConfig.extendedHumanoidCompatibilityEnabled();
            case VANILLA_SPIDER -> PostureServerConfig.vanillaSpiderCompatibilityEnabled();
        };
    }

    private static Map<ResourceLocation, CompatibilityKind> buildKindMap(
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider) {
        Set<ResourceLocation> vanilla = vanillaHumanoid == null ? Set.of() : vanillaHumanoid;
        Set<ResourceLocation> extended = extendedHumanoid == null ? Set.of() : extendedHumanoid;
        Set<ResourceLocation> spider = vanillaSpider == null ? Set.of() : vanillaSpider;

        Set<ResourceLocation> ambiguous = new HashSet<>();
        collectOverlap(ambiguous, vanilla, extended);
        collectOverlap(ambiguous, vanilla, spider);
        collectOverlap(ambiguous, extended, spider);
        if (!ambiguous.isEmpty()) {
            LOGGER.warn("EFPI ignored {} target(s) with ambiguous renderer classification", ambiguous.size());
        }

        Map<ResourceLocation, CompatibilityKind> result = new HashMap<>();
        addKind(result, vanilla, ambiguous, CompatibilityKind.VANILLA_HUMANOID);
        addKind(result, extended, ambiguous, CompatibilityKind.EXTENDED_HUMANOID);
        addKind(result, spider, ambiguous, CompatibilityKind.VANILLA_SPIDER);
        return Map.copyOf(result);
    }

    private static void collectOverlap(
            Set<ResourceLocation> target,
            Set<ResourceLocation> first,
            Set<ResourceLocation> second) {
        Set<ResourceLocation> overlap = new HashSet<>(first);
        overlap.retainAll(second);
        target.addAll(overlap);
    }

    private static void addKind(
            Map<ResourceLocation, CompatibilityKind> result,
            Set<ResourceLocation> ids,
            Set<ResourceLocation> ambiguous,
            CompatibilityKind kind) {
        for (ResourceLocation id : ids) {
            if (id != null && !ambiguous.contains(id)) {
                result.put(id, kind);
            }
        }
    }

    private static void registerRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        switch (kind) {
            case VANILLA_HUMANOID, EXTENDED_HUMANOID -> {
                Armatures.registerEntityTypeArmature(
                        entityType,
                        armatureOverride != null ? armatureOverride : Armatures.BIPED
                );
                EntityPatchProvider.putCustomEntityPatch(entityType, guardedHumanoidFactory());
            }
            case VANILLA_SPIDER -> {
                Armatures.registerEntityTypeArmature(entityType, Armatures.SPIDER);
                EntityPatchProvider.putCustomEntityPatch(entityType, guardedSpiderFactory());
            }
        }
    }

    private static void registerIntoEvent(
            EntityPatchRegistryEvent event,
            EntityType<?> entityType,
            CompatibilityKind kind) {
        switch (kind) {
            case VANILLA_HUMANOID, EXTENDED_HUMANOID -> {
                Armatures.registerEntityTypeArmature(entityType, Armatures.BIPED);
                event.getTypeEntry().put(entityType, guardedHumanoidFactory());
            }
            case VANILLA_SPIDER -> {
                Armatures.registerEntityTypeArmature(entityType, Armatures.SPIDER);
                event.getTypeEntry().put(entityType, guardedSpiderFactory());
            }
        }
    }

    /**
     * Epic Fight selects a provider by EntityType, but Forge PartEntity instances
     * carry the same type as their multipart parent. Never construct a living
     * patch for one of those children (or for an unsupported multipart parent).
     * Returning a null patch makes EntityPatchProvider.hasCapability() false.
     */
    private static Function<Entity, Supplier<EntityPatch<?>>> guardedHumanoidFactory() {
        return entity -> canPreparePatch(entity)
                ? LightweightHumanoidPatch::new : () -> null;
    }

    private static Function<Entity, Supplier<EntityPatch<?>>> guardedSpiderFactory() {
        return entity -> canPreparePatch(entity)
                ? LightweightSpiderPatch::new : () -> null;
    }

    private static boolean canPreparePatch(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            traceFactory(entity, AutomaticPatchSafety.AttachmentDecision.NOT_LIVING, false);
            return false;
        }
        AutomaticPatchSafety.AttachmentDecision decision = AutomaticPatchSafety.attachmentDecision(
                true, STRUCTURAL_MULTIPART.get(entity.getClass()), entity::isMultipartEntity);
        boolean allowed = decision == AutomaticPatchSafety.AttachmentDecision.ALLOWED
                && PostureServerConfig.canPrepareAutomaticPatch(EntityType.getKey(entity.getType()));
        traceFactory(entity, decision, allowed);
        return allowed;
    }

    private static void traceRegistry(ResourceLocation id, String stage, CompatibilityKind kind) {
        try {
            if (PatchAdmissionDiagnostics.first("forge registry " + id + " " + stage + " " + kind))
                LOGGER.info("EFPI PATCH TRACE forge registry id={} stage={} kind={}", id, stage, kind);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static void traceFactory(Entity entity, AutomaticPatchSafety.AttachmentDecision decision, boolean allowed) {
        if (entity == null) return;
        try {
            ResourceLocation id = EntityType.getKey(entity.getType());
            String cls = entity.getClass().getName();
            if (PatchAdmissionDiagnostics.first("forge factory " + id + " " + cls + " " + decision + " " + allowed + " " + Thread.currentThread().getName())) {
                LOGGER.info("EFPI PATCH TRACE forge factory id={} class={} safety={} allowed={} {}",
                        id, cls, decision, allowed, MoreHitboxesMultipartCompatibility.describe(
                                entity.getClass(), Entity.class, Mob.class));
            }
        } catch (RuntimeException | LinkageError ignored) {}
    }

    /** Observe a missing capability even when the provider factory was never called. */
    public static void traceMissingPatch(LivingEntity entity) {
        try {
            ResourceLocation id = EntityType.getKey(entity.getType());
            String cls = entity.getClass().getName();
            if (!PatchAdmissionDiagnostics.first("forge missing " + id + " " + cls)) return;
            LOGGER.info("EFPI PATCH TRACE forge missing id={} class={} provider={} tracked={} enabled={} {}",
                    id, cls, EpicFightPatchOwnership.state(entity.getType()), isRegisteredByEfpi(id),
                    isCompatibilityEnabled(id), MoreHitboxesMultipartCompatibility.describe(
                            entity.getClass(), Entity.class, Mob.class));
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static boolean isLocallyExcluded(ResourceLocation id) {
        return PostureServerConfig.isLocalSafetyExcluded(id);
    }

    private VanillaHumanoidCompat() {
    }
}
