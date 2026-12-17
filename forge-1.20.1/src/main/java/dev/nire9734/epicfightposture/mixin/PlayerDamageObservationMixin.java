package dev.nire9734.epicfightposture.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.PostureManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerDamageObservationMixin {
    // Player overrides actuallyHurt; the call's bytecode owner is Player.
    @WrapOperation(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void efpi$observeHealthWrite(Player entity, float value, Operation<Void> original,
                                        DamageSource source, float amount) {
        PostureManager.observeHealthWrite(entity, source, () -> original.call(entity, value));
    }
}
