package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value=AnimationPlayer.class,remap=false)
public abstract class ExecutionExecutorEndMixin {
    // Both audited EF builds use ordinal 0 for forward terminal completion,
    // ordinal 1 for reverse-to-zero, and a separate method for forced end.
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lyesman/epicfight/api/animation/types/DynamicAnimation;end(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/api/asset/AssetAccessor;Z)V",ordinal=0))
    private void efpi$observeNaturalEnd(DynamicAnimation animation,LivingEntityPatch<?> patch,
            AssetAccessor<? extends DynamicAnimation> next,boolean natural,Operation<Void> original){
        Runnable proof=ExecutionExecutorTailRelease.prepareNaturalCompletion(patch,(AnimationPlayer)(Object)this,animation,natural&&next==null);
        original.call(animation,patch,next,natural);
        if(proof!=null)proof.run();
    }
}
