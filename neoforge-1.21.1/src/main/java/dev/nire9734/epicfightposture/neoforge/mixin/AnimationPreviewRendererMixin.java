package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.nire9734.epicfightposture.animation.registry.ClientAnimationPreview;
import dev.nire9734.epicfightposture.animation.registry.ClientCombatPoseTrial;
import dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeLightweightHumanoidPatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = PatchedEntityRenderer.class, remap = false)
public abstract class AnimationPreviewRendererMixin {
    @WrapOperation(method = "setArmaturePose", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/api/animation/Animator;getPose(F)Lyesman/epicfight/api/animation/Pose;"), require = 0)
    private Pose efpi$previewDraw(Animator animator, float partial, Operation<Pose> original,
            @Local(argsOnly = true) LivingEntityPatch<?> patch, @Local(argsOnly = true) Armature armature) {
        return ClientAnimationPreview.override(patch, armature, ClientCombatPoseTrial.render(patch, armature, animator, () -> ClientGuardBreakRetarget.render(patch instanceof NeoForgeLightweightHumanoidPatch, patch, armature, animator, () -> original.call(animator, partial))));
    }
}
