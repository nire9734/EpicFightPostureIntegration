package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reject attributed outgoing attacks before Player.hurt's native side effects.
 * In particular a custom grab may branch on the actual return value, not HP loss.
 * Do not touch riding, camera packets, boss state, or unrelated attacks.
 */
@Mixin(Player.class)
public abstract class ControlledAttackerPlayerHurtMixin {
    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("HEAD"), cancellable = true)
    private void efpi$controlledAttacker(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionVictimProtection.suppressDamage((Player) (Object) this, source))
            cir.setReturnValue(false);
    }
}
