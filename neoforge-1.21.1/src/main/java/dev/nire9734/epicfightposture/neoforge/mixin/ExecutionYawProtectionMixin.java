package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionYawLease;
import dev.nire9734.epicfightposture.ExecutionYawProtection;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class ExecutionYawProtectionMixin implements ExecutionYawProtection.Host {
    @Unique private final ExecutionYawLease efpi$yawLease = new ExecutionYawLease();

    @Override
    public ExecutionYawLease efpi$executionYawLease() { return efpi$yawLease; }

    @Inject(method = "tick", at = @At("HEAD"))
    private void efpi$protectYawBeforeTick(CallbackInfo ci) {
        ExecutionYawProtection.correct((Mob)(Object)this, false);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void efpi$protectYawAfterTick(CallbackInfo ci) {
        ExecutionYawProtection.correct((Mob)(Object)this, true);
    }

    @Inject(method = "serverAiStep", at = @At("RETURN"))
    private void efpi$protectYawAfterAi(CallbackInfo ci) {
        ExecutionYawProtection.correct((Mob)(Object)this, false);
    }

    @Inject(method = "tickHeadTurn(FF)F", at = @At("RETURN"), require = 0)
    private void efpi$protectYawAfterHeadTurn(float yaw, float distance, CallbackInfoReturnable<Float> ci) {
        ExecutionYawProtection.correct((Mob)(Object)this, true);
    }
}
