package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionPlayerHeading;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

@Mixin(value = PlayerPatch.class, remap = false)
public abstract class ExecutionPlayerHeadingMixin {
    // Only the native tick's automatic release, not explicit rotation events,
    // packet handlers, beginAction or the camera. Optional for other EF versions.
    @WrapOperation(method = "preTick", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;disableModelYRot(Z)V"), require = 0)
    private void efpi$retainExecutionModelHeading(PlayerPatch<?> patch, boolean synchronize, Operation<Void> original) {
        if (!ExecutionPlayerHeading.retainOnNativeRelease(patch, synchronize)) original.call(patch, synchronize);
    }
}
