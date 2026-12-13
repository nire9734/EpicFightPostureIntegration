package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.neoforge.animation.NeoForgePostureAnimations;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeGolemExecutionSupport;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.mob.IronGolemPatch;
import yesman.epicfight.world.damagesource.StunType;

/** Adds native golem victim poses without replacing its AI, renderer or EF patch. */
@Mixin(value = IronGolemPatch.class, remap = false)
public abstract class NeoForgeGolemExecutionMixin implements CustomExecuteEntity {
    @Inject(method = "getHitAnimation(Lyesman/epicfight/world/damagesource/StunType;)Lyesman/epicfight/api/animation/AnimationManager$AnimationAccessor;",
            at = @At("RETURN"), cancellable = true)
    private void efpi$golemNeutralize(StunType type,
            CallbackInfoReturnable<AnimationAccessor<? extends StaticAnimation>> cir) {
        if (type == StunType.NEUTRALIZE && cir.getReturnValue() == null
                && NeoForgeGolemExecutionSupport.isCompatible((LivingEntityPatch<?>) (Object) this)) {
            cir.setReturnValue(NeoForgePostureAnimations.GOLEM_NEUTRALIZED);
        }
    }

    @Override
    public boolean canBeExecuted(LivingEntityPatch<?> executorPatch) {
        return NeoForgeGolemExecutionSupport.isCompatible((LivingEntityPatch<?>) (Object) this);
    }

    @Override
    public boolean canUseCustomType(LivingEntityPatch<?> executorPatch, ExecutionTypeManager.Type originalType) {
        return NeoForgeGolemExecutionSupport.isCompatible((LivingEntityPatch<?>) (Object) this)
                && NeoForgeGolemExecutionSupport.victim(originalType) != null;
    }

    @Override
    public ExecutionTypeManager.Type getExecutionType(LivingEntityPatch<?> executorPatch,
                                                       ExecutionTypeManager.Type originalType) {
        return NeoForgeGolemExecutionSupport.replaceVictimAnimation((LivingEntityPatch<?>) (Object) this, originalType);
    }

    @Override
    public boolean canBeAssassinate(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch) {
        return NeoForgeGolemExecutionSupport.isCompatible(targetPatch)
                && CustomExecuteEntity.super.canBeAssassinate(executorPatch, targetPatch);
    }
}
