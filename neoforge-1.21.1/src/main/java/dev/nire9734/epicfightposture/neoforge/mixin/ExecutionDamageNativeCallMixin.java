package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionDamageTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class ExecutionDamageNativeCallMixin {
    // Observe virtual dispatch, including overrides that never reach LivingEntity.hurt.
    @WrapOperation(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), require = 0)
    private boolean efpi$observeExecutionHurt(Entity target, DamageSource source, float amount, Operation<Boolean> original) {
        if (!ExecutionDamageTracker.observing()) return original.call(target, source, amount);
        return ExecutionDamageTracker.nativeHurt((Player) (Object) this, target, source, amount, () -> original.call(target, source, amount));
    }
}
