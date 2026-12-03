package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import org.spongepowered.asm.mixin.Mixin;
import dev.nire9734.epicfightposture.EpicFightDefenseHooks;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** Suppress only EF's natural stamina gain while the PvP recovery timer is active.
 * Other stamina changes (skill consumption, explicit skill refunds, commands) are untouched. */
@Mixin(value = PlayerPatch.class, remap = false)
public abstract class PvpStaminaRegenerationMixin {
    @WrapOperation(method = "preTickServer", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;setStamina(F)V"))
    private void efpi$delayNaturalRecovery(PlayerPatch<?> patch, float value, Operation<Void> original) {
        NeoForgePostureServerEvents.defenseHooks().applyNaturalStaminaChange(patch, value, v -> original.call(patch, v));
    }
    /** Capture the actual resource predicate after Epic Fight's consume event.
     * On older APIs without this call, preserve native failure and do not zero stamina. */
    @WrapOperation(method = "consumeForSkill", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/skill/Skill$Resource$ResourcePredicate;canExecute(Lyesman/epicfight/skill/SkillContainer;Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;F)Z"), require = 0)
    private boolean efpi$observeGuardPayment(Skill.Resource.ResourcePredicate predicate,
            SkillContainer container, PlayerPatch<?> patch, float amount, Operation<Boolean> original) {
        return EpicFightDefenseHooks.observePaymentPredicate(predicate, container, patch,
                original.call(predicate, container, patch, amount));
    }
}
