package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionEffectDiagnostics;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
public abstract class ExecutionEffectSoundLevelMixin {
    @Inject(method = "playSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V",
            at = @At("HEAD"), require = 0)
    private void efpi$observeSoundAt(Player excluded, double x, double y, double z, SoundEvent sound,
            SoundSource category, float volume, float pitch, CallbackInfo ci) {
        ExecutionEffectDiagnostics.sound((Level)(Object)this, null, sound, "LEVEL_SOUND");
    }
    @Inject(method = "playSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V",
            at = @At("HEAD"), require = 0)
    private void efpi$observeSoundFrom(Player excluded, Entity emitter, SoundEvent sound,
            SoundSource category, float volume, float pitch, CallbackInfo ci) {
        ExecutionEffectDiagnostics.sound((Level)(Object)this, emitter, sound, "LEVEL_ENTITY_SOUND");
    }
}
