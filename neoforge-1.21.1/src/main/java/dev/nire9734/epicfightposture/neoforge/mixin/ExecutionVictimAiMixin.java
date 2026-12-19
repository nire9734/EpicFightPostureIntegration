package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the native AI call sites; never stop the Mob/animation tick or rewrite its position. */
@Mixin(Mob.class)
public abstract class ExecutionVictimAiMixin {
    @WrapOperation(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/goal/GoalSelector;tick()V"), require = 0)
    private void efpi$nativeGoals(GoalSelector selector, Operation<Void> original) {
        ExecutionVictimProtection.runGoals((Mob)(Object)this, selector, () -> original.call(selector));
    }

    @WrapOperation(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/goal/GoalSelector;tickRunningGoals(Z)V"), require = 0)
    private void efpi$nativeRunningGoals(GoalSelector selector, boolean all, Operation<Void> original) {
        ExecutionVictimProtection.runGoals((Mob)(Object)this, selector, () -> original.call(selector, all));
    }

    @WrapOperation(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;tick()V"), require = 0)
    private void efpi$nativeNavigation(PathNavigation navigation, Operation<Void> original) {
        if (!ExecutionVictimProtection.suppressNativeMotion((Mob)(Object)this)) original.call(navigation);
    }

    @WrapOperation(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/control/MoveControl;tick()V"), require = 0)
    private void efpi$nativeMove(MoveControl control, Operation<Void> original) {
        Mob mob = (Mob)(Object)this;
        if (ExecutionVictimProtection.suppressNativeMotion(mob)) ExecutionVictimProtection.clearNativeMoveInput(mob);
        else original.call(control);
    }

    @WrapOperation(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/control/JumpControl;tick()V"), require = 0)
    private void efpi$nativeJump(JumpControl control, Operation<Void> original) {
        Mob mob = (Mob)(Object)this;
        if (ExecutionVictimProtection.suppressNativeMotion(mob)) mob.setJumping(false);
        else original.call(control);
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$nativeMelee(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionVictimProtection.suppressNativeAttack((Mob)(Object)this)) cir.setReturnValue(false);
    }
}
