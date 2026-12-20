package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionEffectDiagnostics;
import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class ExecutionEffectSoundEntityMixin {
    @Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$independentTeleport(double x, double y, double z, CallbackInfo ci) {
        Entity entity = (Entity)(Object)this;
        if (!ExecutionIndependentActions.scoped(entity)) return;
        boolean blocked = ExecutionIndependentActions.suppressSelfTeleport(entity);
        ExecutionEffectDiagnostics.teleport(entity, blocked);
        if (blocked) ci.cancel();
    }

    @Inject(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void efpi$observeSound(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
        Entity emitter = (Entity)(Object)this;
        boolean blocked = ExecutionIndependentActions.suppressSound(emitter, sound);
        ExecutionEffectDiagnostics.sound(emitter.level(), emitter, sound, "ENTITY_SOUND", blocked);
        if (blocked) ci.cancel();
    }
}

