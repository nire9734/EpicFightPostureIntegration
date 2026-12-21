package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class ExecutionRideMixin {
    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void efpi$independentMount(Entity vehicle, boolean forced, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionIndependentActions.suppressMount((Entity)(Object)this, vehicle, forced)) cir.setReturnValue(false);
    }
}
