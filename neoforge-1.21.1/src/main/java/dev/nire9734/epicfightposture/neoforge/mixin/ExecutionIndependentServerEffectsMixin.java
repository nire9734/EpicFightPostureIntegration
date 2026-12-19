package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ExecutionIndependentServerEffectsMixin {
    @Inject(method = "sendParticles(Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDD)I",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticles(ParticleOptions particle, double x, double y, double z,
            int count, double dx, double dy, double dz, double speed, CallbackInfoReturnable<Integer> cir) {
        if (ExecutionIndependentActions.suppressParticle((ServerLevel)(Object)this, particle)) cir.setReturnValue(0);
    }
    @Inject(method = "sendParticles(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/particles/ParticleOptions;ZDDDIDDDD)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticlesToPlayer(ServerPlayer player, ParticleOptions particle, boolean force,
            double x, double y, double z, int count, double dx, double dy, double dz, double speed,
            CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionIndependentActions.suppressParticle((ServerLevel)(Object)this, particle)) cir.setReturnValue(false);
    }
    @Inject(method = "addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentProjectile(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionIndependentActions.suppressProjectile((ServerLevel)(Object)this, entity)) cir.setReturnValue(false);
    }
}
