package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** Suppress only EF's natural stamina gain while the PvP recovery timer is active.
 * Other stamina changes (skill consumption, explicit skill refunds, commands) are untouched. */
@Mixin(value = PlayerPatch.class, remap = false)
public abstract class PvpStaminaRegenerationMixin {
    @Redirect(method = "preTickServer", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;setStamina(F)V"))
    private void efpi$delayNaturalRecovery(PlayerPatch<?> patch, float value) {
        NeoForgePostureServerEvents.defenseHooks().applyNaturalStaminaChange(patch, value);
    }
}
