package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionEffectDiagnostics;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class ExecutionEffectSoundEntityMixin {
    @Inject(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At("HEAD"), require = 0)
    private void efpi$observeSound(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
        Entity emitter = (Entity)(Object)this;
        ExecutionEffectDiagnostics.sound(emitter.level(), emitter, sound, "ENTITY_SOUND");
    }
}
