package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.GuardBreakSounds;
import dev.nire9734.epicfightposture.HookGuard;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;

@Mixin(value = HurtableEntityPatch.class, remap = false)
public abstract class GuardBreakSoundObservationMixin {
    @Inject(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FFF)V", at = @At("TAIL"), require = 0)
    private void efpi$observeNeutralizeSound(SoundEvent sound, float volume, float minPitch,
            float maxPitch, CallbackInfo ci) {
        HookGuard.run("native guard break sound", () -> GuardBreakSounds.observeNative(
                ((HurtableEntityPatch<?>)(Object)this).getOriginal(), sound));
    }
}
