package dev.nire9734.epicfightposture.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nire9734.epicfightposture.PostureClientConfig;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.client.PostureHudPolicy;
import dev.nire9734.epicfightposture.client.PostureHudGeometry;
import dev.nire9734.epicfightposture.sync.RuntimeAccess;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.client.gui.EntityUI;
import yesman.epicfight.client.gui.HealthBar;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.effect.VisibleMobEffect;
import net.shelmarow.combat_evolution.ai.CEHumanoidPatch;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;

import java.util.Collection;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

@Mixin(value = HealthBar.class, remap = false, priority = 900)
public abstract class BridgeHealthBarMixin extends EntityUI {
    @Unique
    private static final ResourceLocation EFPB$HEALTH_BAR =
            new ResourceLocation("combat_evolution", "textures/gui/bossbar/ce_health_bar.png");

    /** Only EFPI-owned bars use this setting. CE and ordinary Epic Fight bars
     * retain their original visibility and rendering behavior. */
    @Unique
    private static boolean efpi$hudFailureLogged;

    /** The HUD must never crash rendering: log the first failure and skip the bar. */
    @Unique
    private static void efpi$hudFailed(Throwable failure) {
        if (!efpi$hudFailureLogged) {
            efpi$hudFailureLogged = true;
            org.slf4j.LoggerFactory.getLogger("Epic Fight Posture Integration")
                    .error("The posture HUD failed to render and was skipped", failure);
        }
    }

    @Inject(method = "shouldDraw", at = @At("RETURN"), cancellable = true)
    private void efpi$applyOwnHudVisibility(
            LivingEntity entity,
            LivingEntityPatch<?> entityPatch,
            LocalPlayerPatch playerPatch,
            float partialTicks,
            CallbackInfoReturnable<Boolean> cir
    ) {
        try {
            if (entityPatch instanceof CEHumanoidPatch) return;
            if (entity instanceof Player && !ExecutionRange.clientPvpEnabled()) return;
            if (entity instanceof Player && playerPatch != null && entity == playerPatch.getOriginal()
                    && ClientPostureStore.get(entity.getId(), entity.getUUID()) != null) {
                cir.setReturnValue(false);
                return;
            }

            ClientPostureStore.Entry posture = ClientPostureStore.get(entity.getId(), entity.getUUID());
            if (posture == null || playerPatch == null || (!(entity instanceof Player) && !efpi$canRenderPosture(entityPatch, playerPatch))) {
                return;
            }

            boolean postureDamaged = posture.current < posture.max || posture.broken;
            if (!PostureHudPolicy.shouldDisplay(PostureClientConfig.mobHealthBarVisibility(),
                    entity.getHealth(), entity.getMaxHealth(), entity.hurtTime, postureDamaged)) {
                cir.setReturnValue(false);
                return;
            }

            if (entity.isRemoved() || playerPatch == null) {
                cir.setReturnValue(false);
                return;
            }

            Player localPlayer = (Player) playerPatch.getOriginal();
            if (entity.isInvisibleTo(localPlayer) || entity == localPlayer.getVehicle()) {
                cir.setReturnValue(false);
                return;
            }

            if (Minecraft.getInstance().getCameraEntity() == null
                    || entity.distanceToSqr(Minecraft.getInstance().getCameraEntity()) >= 400.0D) {
                cir.setReturnValue(false);
                return;
            }

            // EFPI draws its own bar (also for bosses), independently of Epic
            // Fight's HURT/TARGET/NONE options. All other entities use native EF.
            cir.setReturnValue(true);
        } catch (RuntimeException | LinkageError failure) {
            efpi$hudFailed(failure);
        }
    }

    @Inject(method = "draw", at = @At("HEAD"), cancellable = true)
    private void efpb$draw(
            LivingEntity entity,
            LivingEntityPatch<?> entityPatch,
            LocalPlayerPatch playerPatch,
            PoseStack poseStack,
            MultiBufferSource buffer,
            float partialTicks,
            CallbackInfo ci
    ) {
        try {
            // Combat Evolution owns its own CEHumanoidPatch HUD; do not replace it.
            if (entityPatch instanceof CEHumanoidPatch) {
                return;
            }

            if (entity instanceof Player && !ExecutionRange.clientPvpEnabled()) return;
            int entityId = RuntimeAccess.entityId(entity);
            UUID uuid = RuntimeAccess.entityUuid(entity);
            ClientPostureStore.Entry posture = ClientPostureStore.get(entityId, uuid);
            if (posture == null || playerPatch == null || (entity instanceof Player ? entity == playerPatch.getOriginal() : !efpi$canRenderPosture(entityPatch, playerPatch))) {
                // Preserve Epic Fight's normal health bar for targets without
                // a currently valid neutralize/execution contract.
                return;
            }

            ci.cancel();

            Matrix4f matrix = this.getModelViewMatrixAlignedToCamera(
                    poseStack,
                    entity,
                    0.0F,
                    RuntimeAccess.bbHeight(entity) + 0.25F,
                    0.0F,
                    true,
                    partialTicks
            );

            efpb$drawEffects(entity, playerPatch, matrix, buffer);

            float maxHealth = Math.max(RuntimeAccess.maxHealth(entity), 1.0E-4F);
            PostureHudGeometry.Layout hud = PostureHudGeometry.layout(
                    RuntimeAccess.health(entity) / maxHealth, posture.percent(), posture.broken);
            efpb$drawQuad(matrix, buffer, hud.healthBackground());
            efpb$drawQuad(matrix, buffer, hud.healthFill());
            efpb$drawQuad(matrix, buffer, hud.postureBackground());
            efpb$drawQuad(matrix, buffer, hud.postureFill());
        } catch (RuntimeException | LinkageError failure) {
            efpi$hudFailed(failure);
        }
    }

    @Unique
    private static void efpb$drawQuad(Matrix4f matrix, MultiBufferSource buffer,
                                      PostureHudGeometry.Quad quad) {
        EntityUI.drawUIAsLevelModel(matrix, EFPB$HEALTH_BAR, buffer,
                quad.left(), quad.top(), quad.right(), quad.bottom(),
                quad.u1(), quad.v1(), quad.u2(), quad.v2(), 256);
    }

    @Unique
    private static void efpb$drawEffects(
            LivingEntity entity,
            LocalPlayerPatch playerPatch,
            Matrix4f matrix,
            MultiBufferSource buffer
    ) {
        Collection<MobEffectInstance> activeEffects = RuntimeAccess.activeEffects(entity);
        List<MobEffectInstance> effects = new ArrayList<>();
        for (MobEffectInstance instance : activeEffects) {
            // Marker effects deliberately hide their icons; drawing them
            // produces missing-texture squares on modded entities.
            if (instance.showIcon()) {
                effects.add(instance);
            }
        }
        if (effects.isEmpty() || entity == playerPatch.getOriginal()) {
            return;
        }

        Iterator<MobEffectInstance> iterator = effects.iterator();
        int count = effects.size();
        int columnsMinusOne = count > 1 ? 1 : 0;
        int rowsMinusOne = (count - 1) / 2;
        float baseX = -0.8F + -0.3F * columnsMinusOne;
        float baseY = -0.15F + 0.15F * rowsMinusOne;

        for (int row = 0; row <= rowsMinusOne; row++) {
            for (int column = 0; column <= columnsMinusOne; column++) {
                if (!iterator.hasNext()) {
                    return;
                }

                MobEffectInstance instance = iterator.next();
                MobEffect effect = RuntimeAccess.effect(instance);
                ResourceLocation icon = null;

                if (effect instanceof VisibleMobEffect visibleMobEffect) {
                    icon = visibleMobEffect.getIcon(instance);
                } else if (effect != null) {
                    ResourceLocation key = ForgeRegistries.MOB_EFFECTS.getKey(effect);
                    if (key != null) {
                        icon = new ResourceLocation(
                                key.getNamespace(),
                                "textures/mob_effect/" + key.getPath() + ".png"
                        );
                    }
                }

                float x = baseX + 0.3F * column;
                float y = baseY - 0.3F * row;
                if (icon != null) {
                    EntityUI.drawUIAsLevelModel(
                            matrix, icon, buffer,
                            x, y, x + 0.3F, y + 0.3F,
                            0, 0, 256, 256, 256
                    );
                }
            }
        }
    }

    @Unique
    private static boolean efpi$canRenderPosture(
            LivingEntityPatch<?> targetPatch, LocalPlayerPatch playerPatch) {
        if (targetPatch == null || playerPatch == null
                || targetPatch instanceof CEHumanoidPatch) {
            return false;
        }
        try {
            // Server-synced posture eligibility is authoritative. Client-side
            // datapack patches may not contain server-only stun animation tables.
            // Keep Combat Evolution's executor-dependent target-support check.
            return ExecutionHandler.isTargetSupported(playerPatch, targetPatch);
        } catch (Throwable ignored) {
            return false;
        }
    }

}
