package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pause exact vanilla combat goals without removing/stopping any goal or changing its flags. */
@Mixin(WrappedGoal.class)
public abstract class ExecutionVictimGoalMixin {
    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$preventNewAttack(CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionVictimProtection.suppressStandardGoal((WrappedGoal)(Object)this))
            cir.setReturnValue(false);
    }

    @WrapMethod(method = "tick")
    private void efpi$pauseAttackTick(Operation<Void> original) {
        ExecutionVictimProtection.runGoalTick((WrappedGoal)(Object)this, () -> original.call());
    }
}
