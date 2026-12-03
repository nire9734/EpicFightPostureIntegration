package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import dev.nire9734.epicfightposture.GuardPosturePolicy;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import yesman.epicfight.api.event.types.entity.TakeDamageEvent;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

/**
 * Paid normal blocks generate Posture pressure; parries are handled separately.
 * Native PvP guard breaks clear the defender's remaining stamina.
 * Impact Guard delegates to GuardSkill.guard, so it is detected here as well.
 */
@Mixin(value = {GuardSkill.class, ParryingSkill.class}, remap = false)
public abstract class NormalGuardDetectionMixin {
    @ModifyVariable(method = "guard", at = @At("STORE"), ordinal = 0)
    private GuardSkill.BlockType efpi$onNormalGuard(
            GuardSkill.BlockType blockType, SkillContainer container,
            CapabilityItem itemCapability, ServerPlayerPatch playerPatch,
            TakeDamageEvent.Income event, float knockback, float impact, boolean advanced) {
        // Preserve Epic Fight's guard-break animation; only normalize PvP stamina.
        if (blockType == GuardSkill.BlockType.GUARD_BREAK) {
            Entity attacker = GuardSkill.getOffender(event.getDamageSource());
            if (attacker instanceof LivingEntity living) {
                HookGuard.run("pvp guard break", () -> NeoForgePostureServerEvents.onNativeGuardBreak(
                        living, playerPatch.getOriginal()));
            }
            return blockType;
        }
        // Any paid normal guard counts, with any weapon (Guard and Impact Guard).
        if (!GuardPosturePolicy.shouldApply(blockType == GuardSkill.BlockType.GUARD, event.isParried())) {
            return blockType;
        }
        Entity attacker = GuardSkill.getOffender(event.getDamageSource());
        if (attacker instanceof LivingEntity living) {
            HookGuard.run("normal guard", () -> NeoForgePostureServerEvents.onGuarded(
                    living, playerPatch.getOriginal(), event.getDamageSource(), impact));
        }
        return blockType;
    }
}
