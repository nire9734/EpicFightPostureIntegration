package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.nire9734.epicfightposture.animation.registry.ClientCombatPoseTrial;
import dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Optional client-only sample hook; only scoped EFPI guard rendering or an explicit trial can modify a sample. */
@Mixin(value = DynamicAnimation.class, remap = false)
public abstract class CombatPoseSampleMixin {
    @WrapOperation(method = "getPoseByTime", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/api/animation/types/DynamicAnimation;getRawPose(F)Lyesman/epicfight/api/animation/Pose;"), require = 0)
    private Pose efpi$liveRaw(DynamicAnimation animation, float time, Operation<Pose> original,
                             @Local(argsOnly=true) LivingEntityPatch<?> patch) {
        return ClientCombatPoseTrial.raw(animation,patch,time,
                ClientGuardBreakRetarget.raw(animation,patch,time,original.call(animation,time)));
    }
}
