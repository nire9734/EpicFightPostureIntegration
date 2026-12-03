package dev.nire9734.epicfightposture.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.client.PostureHudPolicy;
import dev.nire9734.epicfightposture.client.PostureHudGeometry;
import dev.nire9734.epicfightposture.neoforge.NeoForgePostureClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Render the same CE-textured health/posture HUD as Forge on EFPI targets.
 * Leave Combat Evolution's CEHumanoidPatch HUD alone. Cancel Epic Fight's draw
 * on EFPI targets so bosses without a native health tracker render safely.
 */
@Mixin(value = HealthBar.class, remap = false, priority = 900)
public abstract class NeoForgeHealthBarMixin {
    @Unique
    private static final ResourceLocation EFPI$HEALTH_BAR = ResourceLocation.fromNamespaceAndPath(
            "combat_evolution", "textures/gui/bossbar/ce_health_bar.png");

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
    private void efpi$applyOwnHudVisibility(LivingEntity entity, LivingEntityPatch<?> patch,
                                         LocalPlayerPatch playerPatch, float partialTicks,
                                         CallbackInfoReturnable<Boolean> result) {
        try {
            // CE-patched mobs always keep CE/Epic Fight's own visibility behavior.
            if (patch instanceof CEHumanoidPatch) return;
            if (entity instanceof Player && !ExecutionRange.clientPvpEnabled()) return;
            if (entity instanceof Player && playerPatch != null && entity == playerPatch.getOriginal()
                    && ClientPostureStore.get(entity.getId(), entity.getUUID()) != null) {
                result.setReturnValue(false);
                return;
            }

            ClientPostureStore.Entry state = ClientPostureStore.get(entity.getId(), entity.getUUID());
            if (state == null || playerPatch == null || (!(entity instanceof Player) && !efpi$eligible(patch, playerPatch))) return;

            boolean postureDamaged = state.current < state.max || state.broken;
            if (!PostureHudPolicy.shouldDisplay(NeoForgePostureClientConfig.mobHealthBarVisibility(),
                    entity.getHealth(), entity.getMaxHealth(), entity.hurtTime, postureDamaged)) {
                result.setReturnValue(false);
                return;
            }

            if (entity.isRemoved() || playerPatch == null) {
                result.setReturnValue(false);
                return;
            }

            Player player = playerPatch.getOriginal();
            if (entity.isInvisibleTo(player) || entity == player.getVehicle()) {
                result.setReturnValue(false);
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.getCameraEntity() == null
                    || entity.distanceToSqr(minecraft.getCameraEntity()) >= 400.0D) {
                result.setReturnValue(false);
                return;
            }

            // EFPI draws its own bar (also for bosses), independently of Epic
            // Fight's HURT/TARGET/NONE options. All other entities use native EF.
            result.setReturnValue(true);
        } catch (RuntimeException | LinkageError failure) {
            efpi$hudFailed(failure);
        }
    }

    @Inject(method = "draw", at = @At("HEAD"), cancellable = true)
    private void efpi$drawCeStyledPosture(LivingEntity entity, LivingEntityPatch<?> patch,
                                          LocalPlayerPatch playerPatch, PoseStack poseStack,
                                          MultiBufferSource buffers, float partialTicks,
                                          CallbackInfo ci) {
        try {
            if (entity instanceof Player && !ExecutionRange.clientPvpEnabled()) return;
            if (playerPatch == null || (entity instanceof Player ? entity == playerPatch.getOriginal() : !efpi$eligible(patch, playerPatch))) return;
            ClientPostureStore.Entry posture = ClientPostureStore.get(entity.getId(), entity.getUUID());
            if (posture == null) return;

            // For bosses, Epic Fight's shouldDraw() doesn't create its health
            // tracker, so its native draw() cannot be called after our override.
            ci.cancel();
            poseStack.pushPose();
            try {
                EntityUI.setupPoseStack(poseStack, entity,
                        0.0F, entity.getBbHeight() + 0.25F, 0.0F, true, partialTicks);
                efpi$drawEffects(entity, playerPatch, poseStack, buffers);

                PostureHudGeometry.Layout hud = PostureHudGeometry.layout(
                        entity.getHealth() / Math.max(entity.getMaxHealth(), 1.0E-4F),
                        posture.percent(), posture.broken);
                efpi$drawQuad(poseStack, buffers, hud.healthBackground());
                efpi$drawQuad(poseStack, buffers, hud.healthFill());
                efpi$drawQuad(poseStack, buffers, hud.postureBackground());
                efpi$drawQuad(poseStack, buffers, hud.postureFill());
            } finally {
                poseStack.popPose();
            }
        } catch (RuntimeException | LinkageError failure) {
            efpi$hudFailed(failure);
        }
    }

    @Unique
    private static void efpi$drawQuad(PoseStack poseStack, MultiBufferSource buffer,
                                      PostureHudGeometry.Quad quad) {
        EntityUI.drawUIAsLevelModel(poseStack.last(), EFPI$HEALTH_BAR, buffer,
                quad.left(), quad.top(), quad.right(), quad.bottom(),
                quad.u1(), quad.v1(), quad.u2(), quad.v2(), 256);
    }

    @Unique
    private static void efpi$drawEffects(LivingEntity entity, LocalPlayerPatch playerPatch,
                                         PoseStack poseStack, MultiBufferSource buffers) {
        if (entity == playerPatch.getOriginal()) return;
        List<MobEffectInstance> visibleEffects = new ArrayList<>();
        for (MobEffectInstance instance : entity.getActiveEffects()) {
            if (instance.showIcon()) visibleEffects.add(instance);
        }

        int count = visibleEffects.size();
        if (count == 0) return;
        int columnsMinusOne = count > 1 ? 1 : 0;
        int rowsMinusOne = (count - 1) / 2;
        float baseX = -0.8F - 0.3F * columnsMinusOne;
        float baseY = -0.15F + 0.15F * rowsMinusOne;

        for (int i = 0; i < count; i++) {
            MobEffectInstance instance = visibleEffects.get(i);
            MobEffect effect = instance.getEffect().value();
            ResourceLocation icon;
            if (effect instanceof VisibleMobEffect visibleMobEffect) {
                icon = visibleMobEffect.getIcon(instance);
            } else {
                ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(effect);
                if (key == null) continue;
                icon = ResourceLocation.fromNamespaceAndPath(
                        key.getNamespace(), "textures/mob_effect/" + key.getPath() + ".png");
            }
            if (icon == null) continue;
            float x = baseX + 0.3F * (i % 2);
            float y = baseY - 0.3F * (i / 2);
            EntityUI.drawUIAsLevelModel(poseStack.last(), icon, buffers,
                    x, y, x + 0.3F, y + 0.3F, 0, 0, 256, 256, 256);
        }
    }

    @Unique
    private static boolean efpi$eligible(LivingEntityPatch<?> target, LocalPlayerPatch executor) {
        if (target == null || executor == null || target instanceof CEHumanoidPatch) return false;
        try {
            // A server snapshot confirms posture support; CE still decides if
            // this executor is compatible with the target's execution contract.
            return ExecutionHandler.isTargetSupported(executor, target);
        } catch (Throwable ignored) {
            return false;
        }
    }

}
