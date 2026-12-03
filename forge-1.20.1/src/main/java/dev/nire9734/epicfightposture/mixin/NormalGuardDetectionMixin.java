package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.GuardPosturePolicy;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * Both Epic Fight guard implementations store a BlockType after spending stamina.
 * Impact Guard delegates to GuardSkill.guard, so it is detected here as well.
 * GUARD means a paid normal block; ADVANCED_GUARD is a parry and GUARD_BREAK
 * means the defender could not pay the guard cost. Guard breaks never damage
 * the attacker; PvP guard breaks instead clear the defender's remaining stamina.
 */
@Mixin(value = {GuardSkill.class, ParryingSkill.class}, remap = false)
public abstract class NormalGuardDetectionMixin {
    @ModifyVariable(method = "guard", at = @At("STORE"), ordinal = 0)
    private GuardSkill.BlockType efpi$onNormalGuard(
            GuardSkill.BlockType blockType, SkillContainer container,
            CapabilityItem itemCapability, TakeDamageEvent.Attack event,
            float knockback, float impact, boolean advanced) {
        // Preserve Epic Fight's guard-break animation; only normalize PvP stamina.
        if (blockType == GuardSkill.BlockType.GUARD_BREAK) {
            Entity attacker = GuardSkill.getOffender(event.getDamageSource());
            if (attacker instanceof LivingEntity living) {
                HookGuard.run("pvp guard break", () -> PostureManager.onNativeGuardBreak(
                        living, event.getPlayerPatch().getOriginal()));
            }
            return blockType;
        }
        // Any paid normal guard counts, with any weapon (Guard and Impact Guard).
        if (!GuardPosturePolicy.shouldApply(blockType == GuardSkill.BlockType.GUARD, event.isParried())) {
            return blockType;
        }
        Entity attacker = GuardSkill.getOffender(event.getDamageSource());
        if (attacker instanceof LivingEntity living) {
            HookGuard.run("normal guard", () -> PostureManager.onGuarded(
                    living, event.getPlayerPatch().getOriginal(), event.getDamageSource(), impact));
        }
        return blockType;
    }
}
