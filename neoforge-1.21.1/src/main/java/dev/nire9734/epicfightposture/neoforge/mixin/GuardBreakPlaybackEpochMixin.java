package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.GuardBreakPlayback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.asset.AssetAccessor;

/** Observe playback assignment only. No animation, timing or EF state mutation. */
@Mixin(value = AnimationPlayer.class, remap = false)
public abstract class GuardBreakPlaybackEpochMixin implements GuardBreakPlayback {
    @Unique private long efpi$epoch;

    @Inject(method = "setPlayAnimation(Lyesman/epicfight/api/asset/AssetAccessor;)V", at = @At("HEAD"))
    private void efpi$observeAssignment(AssetAccessor<?> animation, CallbackInfo ci) {
        efpi$epoch++;
    }

    @Override public long efpi$playbackEpoch() { return efpi$epoch; }
}
