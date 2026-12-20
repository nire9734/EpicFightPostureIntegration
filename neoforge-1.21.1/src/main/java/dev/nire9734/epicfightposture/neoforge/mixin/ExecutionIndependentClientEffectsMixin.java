package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import dev.nire9734.epicfightposture.ExecutionEffectDiagnostics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ExecutionIndependentClientEffectsMixin {
    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticle(ParticleOptions particle,
            double x, double y, double z, double dx, double dy, double dz, CallbackInfo ci) {
        boolean blocked = ExecutionIndependentActions.suppressParticle((ClientLevel)(Object)this, particle);
        ExecutionEffectDiagnostics.particle((ClientLevel)(Object)this, particle, blocked);
        if (blocked) ci.cancel();
    }
    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticleForced(ParticleOptions particle, boolean force,
            double x, double y, double z, double dx, double dy, double dz, CallbackInfo ci) {
        boolean blocked = ExecutionIndependentActions.suppressParticle((ClientLevel)(Object)this, particle);
        ExecutionEffectDiagnostics.particle((ClientLevel)(Object)this, particle, blocked);
        if (blocked) ci.cancel();
    }
    @Inject(method = "addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticleVisible(ParticleOptions particle,
            double x, double y, double z, double dx, double dy, double dz, CallbackInfo ci) {
        boolean blocked = ExecutionIndependentActions.suppressParticle((ClientLevel)(Object)this, particle);
        ExecutionEffectDiagnostics.particle((ClientLevel)(Object)this, particle, blocked);
        if (blocked) ci.cancel();
    }
    @Inject(method = "addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentParticleVisibleForced(ParticleOptions particle, boolean force,
            double x, double y, double z, double dx, double dy, double dz, CallbackInfo ci) {
        boolean blocked = ExecutionIndependentActions.suppressParticle((ClientLevel)(Object)this, particle);
        ExecutionEffectDiagnostics.particle((ClientLevel)(Object)this, particle, blocked);
        if (blocked) ci.cancel();
    }
}
