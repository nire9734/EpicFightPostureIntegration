package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.PostureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * Both Epic Fight guard implementations store a BlockType after spending stamina.
 * Impact Guard delegates to GuardSkill.guard, so it is detected here as well.
 * GUARD means a paid normal block; ADVANCED_GUARD is a parry and GUARD_BREAK
 * means the defender could not pay the guard cost. Native guard breaks are left unchanged.
 */
@Mixin(value = {GuardSkill.class, ParryingSkill.class}, remap = false)
public abstract class NormalGuardDetectionMixin {
    @Redirect(method = "guard", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/player/ServerPlayerPatch;consumeForSkill(Lyesman/epicfight/skill/Skill;Lyesman/epicfight/skill/Skill$Resource;F)Z"))
    private boolean efpi$replacePvpGuardCost(ServerPlayerPatch patch, Skill skill, Skill.Resource resource, float originalCost,
            SkillContainer container, CapabilityItem itemCapability, TakeDamageEvent.Attack event,
            float knockback, float impact, boolean advanced) {
        return PostureManager.defenseHooks().payGuard(patch, skill, resource, originalCost,
                GuardSkill.getOffender(event.getDamageSource()), event.getDamageSource(),
                impact, advanced, event.isParried());
    }

    @ModifyVariable(method = "guard", at = @At("STORE"), ordinal = 0)
    private GuardSkill.BlockType efpi$onNormalGuard(
            GuardSkill.BlockType blockType, SkillContainer container,
            CapabilityItem itemCapability, TakeDamageEvent.Attack event,
            float knockback, float impact, boolean advanced) {
        PostureManager.defenseHooks().onGuardOutcome(
                GuardSkill.getOffender(event.getDamageSource()), event.getPlayerPatch().getOriginal(),
                event.getDamageSource(), impact, advanced, container.getSkill(),
                event.isParried(), blockType == GuardSkill.BlockType.GUARD,
                () -> container.getDataManager().setDataSync(yesman.epicfight.skill.SkillDataKeys.PENALTY.get(), 0F));
        return blockType;
    }
}
