package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.GuardPosturePolicy;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.guard.ImpactGuardSkill;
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
        Entity attacker = GuardSkill.getOffender(event.getDamageSource());
        if (event.isParried() || !PostureManager.replacesPvpGuardCost(attacker, patch.getOriginal(), event.getDamageSource())) {
            return patch.consumeForSkill(skill, resource, originalCost);
        }
        boolean impactGuard = advanced && skill instanceof ImpactGuardSkill;
        float cost = PostureManager.pvpGuardCost(patch.getOriginal(), event.getDamageSource(), impact, impactGuard);
        float before = patch.getStamina();
        boolean paid = patch.consumeForSkill(skill, resource, cost);
        return PostureManager.afterPvpGuardPayment(patch.getOriginal(), before, paid, cost);
    }

    @ModifyVariable(method = "guard", at = @At("STORE"), ordinal = 0)
    private GuardSkill.BlockType efpi$onNormalGuard(
            GuardSkill.BlockType blockType, SkillContainer container,
            CapabilityItem itemCapability, TakeDamageEvent.Attack event,
            float knockback, float impact, boolean advanced) {
        // PvP payment ignores the native cumulative penalty. Clear it after the
        // exchange, so PvP blocks do not build up a subsequent PvE penalty.
        Entity offender = GuardSkill.getOffender(event.getDamageSource());
        if (!event.isParried() && PostureManager.replacesPvpGuardCost(offender, event.getPlayerPatch().getOriginal(), event.getDamageSource())) {
            container.getDataManager().setDataSync(yesman.epicfight.skill.SkillDataKeys.PENALTY.get(), 0F);
        }
        // Any paid normal guard counts, with any weapon (Guard and Impact Guard).
        if (!GuardPosturePolicy.shouldApply(blockType == GuardSkill.BlockType.GUARD, event.isParried())) {
            return blockType;
        }
        Entity attacker = GuardSkill.getOffender(event.getDamageSource());
        if (attacker instanceof LivingEntity living) {
            HookGuard.run("normal guard", () -> PostureManager.onGuarded(
                    living, event.getPlayerPatch().getOriginal(), event.getDamageSource(), impact, advanced && container.getSkill() instanceof yesman.epicfight.skill.guard.ImpactGuardSkill));
        }
        return blockType;
    }
}
