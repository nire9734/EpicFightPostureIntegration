package dev.nire9734.epicfightposture.neoforge.client;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.TreeMap;
import net.minecraft.client.renderer.entity.EntityRenderer;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.neoforge.mixin.NeoForgeEntityRenderDispatcherAccessor;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeAutoCompatibility;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeHumanoidRenderGate;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeRigContract;
import yesman.epicfight.api.client.model.Meshes;
import dev.nire9734.epicfightposture.compat.humanoid.client.RuntimeMeshOwnership;
import dev.nire9734.epicfightposture.neoforge.client.NeoForgeRendererDiscoveryClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.GiantMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.asset.SelfAccessor;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.client.event.types.registry.RegisterPatchedRenderersEvent;
import yesman.epicfight.api.client.model.SkinnedMesh;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.HumanoidArmatureFactory;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.api.client.model.transformer.HumanoidModelBaker;

/**
 * First verified runtime HumanoidModel renderer for Epic Fight 21.17.
 * Registrations are client-only and never replace addon-owned EF renderers.
 */
@EventBusSubscriber(modid = "epicfight_posture_integration",
        bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class NeoForgeHumanoidRendererRegistration {
    private static final Logger LOGGER = LogUtils.getLogger();

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        NeoForgeHumanoidRenderGate.installClientStateResolver((id, uuid) -> {
            ClientPostureStore.Entry state = ClientPostureStore.get(id, uuid);
            return state != null && state.broken;
        });
        EpicFightClientEventHooks.Registry.ADD_PATCHED_ENTITY.registerEvent(
                NeoForgeHumanoidRendererRegistration::onAddRenderers,
                "epicfight_posture_integration:humanoid_renderers",
                -10000
        );
    }

    private static void onAddRenderers(RegisterPatchedRenderersEvent.AddEntity event) {
        NeoForgeHumanoidRenderGate.startRendererReload();
        dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget.clear();
        NeoForgeOptionalBackendBridge.onRendererReload();
        NeoForgeAutoCompatibility.beginClientRendererScan();

        if (!NeoForgeServerSettings.isLocalAutomaticCompatibilityEnabled()) {
            NeoForgeRendererDiscoveryClient.record(Set.of(), Set.of(), Set.of(), Set.of());
            NeoForgeRendererCoverage.write(Map.of());
            return;
        }

        Map<EntityType<?>, EntityRenderer<?>> renderers =
                ((NeoForgeEntityRenderDispatcherAccessor) (Object)
                        event.getContext().getEntityRenderDispatcher()).efpi$getRenderers();
        List<EntityType<?>> candidates = renderers.keySet().stream()
                .filter(type -> type != EntityType.PLAYER)
                .sorted(Comparator.comparing(type ->
                        net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()))
                .toList();
        Map<ResourceLocation, String> coverage = new java.util.HashMap<>();
        Set<ResourceLocation> inspected = new HashSet<>();
        Set<ResourceLocation> vanillaIds = new HashSet<>();
        Set<ResourceLocation> extendedIds = new HashSet<>();
        Set<ResourceLocation> spiderIds = new HashSet<>();
        for (EntityType<?> type : candidates) {
            ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (id == null) continue;
            if (!NeoForgeAutoCompatibility.mayPrepareRenderer(type)) {
                coverage.put(id, "excluded:config");
                continue;
            }
            if (NeoForgeAutoCompatibility.isExternallyPatched(type)) {
                coverage.put(id, "excluded:existing_patch");
                continue;
            }
            EntityRenderer<?> source = renderers.get(type);
            boolean isGecko = NeoForgeOptionalBackendBridge.mightBeGeckoRenderer(source);
            if (!(source instanceof LivingEntityRenderer<?, ?>) && !isGecko) {
                coverage.put(id, "rejected:renderer_type");
                continue;
            }
            inspected.add(id);
            RegistrationAttempt attempt = registerHumanoid(event, type);
            if (attempt.backend() != null) {
                String backend = attempt.backend();
                // The actual validated backend is authoritative. Inferring it
                // from the renderer's model superclass can mislabel a Mob and
                // conceal Forge/NeoForge coverage differences.
                coverage.put(id, "verified:" + backend);
                if ("spider".equals(backend)) spiderIds.add(id);
                else if ("vanilla".equals(backend)) vanillaIds.add(id);
                else extendedIds.add(id);
            } else {
                coverage.put(id, attempt.failure());
            }
        }
        NeoForgeRendererDiscoveryClient.record(inspected, vanillaIds, extendedIds, spiderIds);
        NeoForgeRendererCoverage.write(coverage);
        Map<String, Integer> verifiedByBackend = new TreeMap<>();
        for (String outcome : coverage.values()) {
            if (outcome.startsWith("verified:")) {
                verifiedByBackend.merge(outcome.substring("verified:".length()), 1, Integer::sum);
            }
        }
        LOGGER.info("EFPI NeoForge renderer scan: {} verified {} / {} inspected",
                verifiedByBackend.values().stream().mapToInt(Integer::intValue).sum(),
                verifiedByBackend, inspected.size());
        // F3+T may change model classifications without changing loaded MODs.
        // Ask the dedicated server for another trusted OP-only nonce handshake.
        NeoForgeRendererDiscoveryClient.requestServerRescanAfterReload();
    }

    /** Tracks the stage that prevented a renderer from being registered. */
    private record RegistrationAttempt(String backend, String failure) {
        static RegistrationAttempt verified(String backend) { return new RegistrationAttempt(backend, "none"); }
        static RegistrationAttempt rejected(String cause) { return new RegistrationAttempt(null, "rejected:" + cause); }
    }

    private static RegistrationAttempt registerHumanoid(RegisterPatchedRenderersEvent.AddEntity event,
                                            EntityType<?> type) {
        if (!NeoForgeAutoCompatibility.mayPrepareRenderer(type)) return RegistrationAttempt.rejected("config");
        if (!rendererSlotIsFree(event, type)) return RegistrationAttempt.rejected("renderer_registration_slot");
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (id == null) return RegistrationAttempt.rejected("entity_id_unavailable");
        String stage = "backend_preparation";
        try {
            EntityRenderer<?> sourceRenderer =
                    ((NeoForgeEntityRenderDispatcherAccessor) (Object)
                            event.getContext().getEntityRenderDispatcher()).efpi$getRenderers().get(type);
            if (sourceRenderer == null) return RegistrationAttempt.rejected("renderer_type");
            if (type == EntityType.GIANT && !(sourceRenderer instanceof GiantMobRenderer)) {
                LOGGER.warn("EFPI NeoForge Giant renderer changed; retaining original");
                return RegistrationAttempt.rejected("unsupported_model");
            }

            if (sourceRenderer instanceof LivingEntityRenderer<?, ?> livingRenderer) {
                if (livingRenderer.getModel() instanceof SpiderModel<?>) {
                    if (!meshFits(Armatures.SPIDER.get(), Meshes.SPIDER.get()))
                        return RegistrationAttempt.rejected("mesh_joint_contract");
                    stage = "patch_registration";
                    NeoForgeAutoCompatibility.beginClientRigRegistration(type);
                    if (!NeoForgeAutoCompatibility.registerVerifiedRuntimeSpider(type)) {
                        return RegistrationAttempt.rejected("patch_registration");
                    }
                    stage = "renderer_registration";
                    try {
                        event.addPatchedEntityRenderer(type,
                                unused -> new NeoForgeSpecialSpiderRenderer(event.getContext(), type));
                        if (!NeoForgeAutoCompatibility.completeClientRigRegistration(type))
                            return RegistrationAttempt.rejected("rig_contract");
                        NeoForgeHumanoidRenderGate.verified(type);
                        LOGGER.info("EFPI NeoForge verified SpiderModel renderer for {}", id);
                        return RegistrationAttempt.verified("spider");
                    } catch (RuntimeException exception) {
                        NeoForgeAutoCompatibility.rejectRuntimeCompatibility(type);
                        throw exception;
                    }
                }

                if (livingRenderer.getModel() instanceof HumanoidModel<?> model) {
                    stage = "vanilla_mesh_bake";
                    SkinnedMesh mesh = RuntimeMeshOwnership.callOwned(() ->
                            HumanoidModelBaker.VANILLA_TRANSFORMER.transformArmorModel(model));
                    if (mesh == null) return RegistrationAttempt.rejected("vanilla_mesh_bake");
                    AssetAccessor<SkinnedMesh> asset = SelfAccessor.create(
                            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration",
                                    "runtime_biped/" + id.getNamespace() + "/" + id.getPath()), mesh);
                    if (!meshFits(Armatures.BIPED.get(), mesh))
                        return RegistrationAttempt.rejected("mesh_joint_contract");
                    stage = "patch_registration";
                    NeoForgeAutoCompatibility.beginClientRigRegistration(type);
                    if (!NeoForgeAutoCompatibility.registerVerifiedRuntimeHumanoid(type)) {
                        return RegistrationAttempt.rejected("patch_registration");
                    }
                    stage = "renderer_registration";
                    try {
                        event.addPatchedEntityRenderer(type,
                                unused -> new NeoForgeSpecialHumanoidRenderer(event.getContext(), type, asset));
                        if (!NeoForgeAutoCompatibility.completeClientRigRegistration(type))
                            return RegistrationAttempt.rejected("rig_contract");
                        NeoForgeHumanoidRenderGate.verified(type);
                        LOGGER.info("EFPI NeoForge verified HumanoidModel renderer for {}", id);
                        return RegistrationAttempt.verified("vanilla");
                    } catch (RuntimeException exception) {
                        NeoForgeAutoCompatibility.rejectRuntimeCompatibility(type);
                        throw exception;
                    }
                }
            }

            // GeckoLib renderer does not inherit LivingEntityRenderer.
            // Lionfish uses AdvancedEntityModel instead of HumanoidModel.
            // Optional backend classes are loaded only when the dependency
            // exists. Unrecognized rigs retain their original rendering.
            stage = "backend_preparation";
            NeoForgeOptionalBackendBridge.InspectionOutcome inspection =
                    NeoForgeOptionalBackendBridge.inspectWithReason(type, sourceRenderer);
            NeoForgePreparedRig prepared = inspection.prepared();
            if (prepared == null) return RegistrationAttempt.rejected(inspection.rejection());
            var skeleton = prepared.skeleton();
            stage = "armature_preparation";
            var armature = HumanoidArmatureFactory.accessor(
                    ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration",
                            "runtime_armature/" + id.getNamespace() + "/" + id.getPath()),
                    HumanoidArmatureFactory.create(
                            "efpi_runtime_" + id.getNamespace() + "_" + id.getPath(),
                            skeleton, Armatures.BIPED.get()));
            if (!meshFits(armature.get(), prepared.mesh().get()))
                return RegistrationAttempt.rejected("mesh_joint_contract");
            stage = "patch_registration";
            NeoForgeAutoCompatibility.beginClientRigRegistration(type);
            if (!NeoForgeAutoCompatibility.registerVerifiedRuntimeHumanoid(type, armature)) {
                return RegistrationAttempt.rejected("patch_registration");
            }
            stage = "renderer_registration";
            try {
                event.addPatchedEntityRenderer(type,
                        unused -> new NeoForgeRiggedSpecialRenderer(prepared));
                if (!NeoForgeAutoCompatibility.completeClientRigRegistration(type))
                            return RegistrationAttempt.rejected("rig_contract");
                        NeoForgeHumanoidRenderGate.verified(type);
                LOGGER.info("EFPI NeoForge verified {} rigged renderer for {}", prepared.backend(), id);
                return RegistrationAttempt.verified(prepared.backend());
            } catch (RuntimeException exception) {
                NeoForgeAutoCompatibility.rejectRuntimeCompatibility(type);
                throw exception;
            }
        } catch (RuntimeException exception) {
            NeoForgeAutoCompatibility.rejectRuntimeCompatibility(type);
            LOGGER.warn("EFPI NeoForge rejected renderer registration for {}", id, exception);
            return RegistrationAttempt.rejected(stage);
        }
    }

    private static boolean meshFits(yesman.epicfight.api.model.Armature armature, SkinnedMesh mesh) {
        var contract = NeoForgeRigContract.capture(armature == null ? null : armature.deepCopy());
        return contract != null && mesh != null && contract.supportsMesh(mesh.affectingJointIndices());
    }

    /**
     * Epic Fight 21.17's AddEntity API has no contains/get method, and
     * addPatchedEntityRenderer would silently overwrite another addon.
     * Reflection here is read-only; failure keeps vanilla rendering.
     */
    private static boolean rendererSlotIsFree(RegisterPatchedRenderersEvent.AddEntity event,
                                               EntityType<?> type) {
        try {
            Field providers = RegisterPatchedRenderersEvent.AddEntity.class
                    .getDeclaredField("entityRendererProvider");
            providers.setAccessible(true);
            Object raw = providers.get(event);
            if (!(raw instanceof Map<?, ?> map)) {
                LOGGER.warn("EFPI renderer provider ownership is unavailable; skipping compatibility rendering");
                return false;
            }
            if (map.containsKey(type)) {
                LOGGER.debug("EFPI renderer registration skipped {}: owned by Epic Fight or another addon", type);
                return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.warn("EFPI could not verify Epic Fight renderer ownership; skipping compatibility rendering",
                    exception);
            return false;
        }
    }

    private NeoForgeHumanoidRendererRegistration() {}
}
