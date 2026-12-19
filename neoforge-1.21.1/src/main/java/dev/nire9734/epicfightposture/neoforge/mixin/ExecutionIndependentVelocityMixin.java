package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercept only velocity writes, not position, teleport, move or an animation update. */
@Mixin(Entity.class)
public abstract class ExecutionIndependentVelocityMixin {
    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentVelocity(Vec3 requested, CallbackInfo ci) {
        if (ExecutionIndependentActions.suppressVelocity((Entity)(Object)this, requested)) ci.cancel();
    }

    @Inject(method = "setDeltaMovement(DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentVelocityXYZ(double x, double y, double z, CallbackInfo ci) {
        Entity entity = (Entity)(Object)this;
        if (ExecutionIndependentActions.scoped(entity)
                && ExecutionIndependentActions.suppressVelocity(entity, new Vec3(x, y, z))) ci.cancel();
    }
    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentPush(double x, double y, double z, CallbackInfo ci) {
        if (ExecutionIndependentActions.suppressImpulse((Entity)(Object)this, x, y, z)) ci.cancel();
    }

    @Inject(method = "addDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentAdd(Vec3 impulse, CallbackInfo ci) {
        if (impulse != null && ExecutionIndependentActions.suppressImpulse((Entity)(Object)this,
                impulse.x, impulse.y, impulse.z)) ci.cancel();
    }
}
