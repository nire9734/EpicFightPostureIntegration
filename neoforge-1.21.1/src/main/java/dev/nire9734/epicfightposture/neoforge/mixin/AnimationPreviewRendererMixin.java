package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.nire9734.epicfightposture.animation.registry.ClientAnimationPreview;
import dev.nire9734.epicfightposture.animation.registry.ClientCombatPoseTrial;
import dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget;
import dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakYaw;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeLightweightHumanoidPatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = PatchedEntityRenderer.class, remap = false)
public abstract class AnimationPreviewRendererMixin {
    @WrapOperation(method = "mulPoseStack", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;getModelMatrix(F)Lyesman/epicfight/api/utils/math/OpenMatrix4f;"), require = 0)
    private OpenMatrix4f efpi$guardDrawYaw(LivingEntityPatch<?> patch, float partial, Operation<OpenMatrix4f> original) {
        return ClientGuardBreakYaw.adjust(patch instanceof NeoForgeLightweightHumanoidPatch,patch,partial,original.call(patch,partial));
    }

    @WrapOperation(method = "setArmaturePose", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/api/animation/Animator;getPose(F)Lyesman/epicfight/api/animation/Pose;"), require = 0)
    private Pose efpi$previewDraw(Animator animator, float partial, Operation<Pose> original,
            @Local(argsOnly = true) LivingEntityPatch<?> patch, @Local(argsOnly = true) Armature armature) {
        return ClientAnimationPreview.override(patch, armature, ClientCombatPoseTrial.render(patch, armature, animator, () -> ClientGuardBreakRetarget.render(patch instanceof NeoForgeLightweightHumanoidPatch, patch, armature, animator, partial, () -> efpi$contactMesh(patch), () -> original.call(animator, partial))));
    }
    @Unique
    @SuppressWarnings({"rawtypes","unchecked"})
    private SkinnedMesh efpi$contactMesh(LivingEntityPatch<?> patch) {
        var accessor=((PatchedEntityRenderer)(Object)this).getMeshProvider(patch);
        return accessor==null||accessor.isEmpty()?null:(SkinnedMesh)accessor.get();
    }
}
