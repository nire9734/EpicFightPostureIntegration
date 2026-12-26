package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.ParryBreakEvent;
import dev.nire9734.epicfightposture.ParryRepelScope;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.api.event.types.entity.TakeDamageEvent;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/** NeoForge EF 21.18.0+ introduced an extra SHORT stun AFTER setParried.
 * Preserve only a newly confirmed EFPI mob break from that same event.
 * Both sites are intentionally optional on older releases with no repel. */
@Mixin(value = ParryingSkill.class, remap = false)
public abstract class ParryRepelMixin {
    @WrapOperation(method = "guard", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/skill/guard/ParryingSkill;repel(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;)V"),
            require = 0, expect = 0)
    private void efpi$scopeRepel(ParryingSkill skill, ServerPlayer defender, Entity offender,
                                 Operation<Void> original, SkillContainer container, CapabilityItem item,
                                 ServerPlayerPatch playerPatch, TakeDamageEvent.Income event, float knockback, float impact, boolean advanced) {
        LivingEntityPatch<?>[] receipt = {null};
        HookGuard.run("parry repel receipt", () -> {
            if (!((Object) event instanceof ParryBreakEvent carrier)) return;
            LivingEntityPatch<?> patch = carrier.efpi$takeConfirmedBreakPatch();
            if (patch != null && patch.getOriginal() == offender && event.isParried()
                    && event.getEntityPatch().getOriginal() == defender
                    && playerPatch.getOriginal() == defender
                    && event.getDamageSource().getDirectEntity() == offender) receipt[0] = patch;
        });
        ParryRepelScope.run(receipt[0], defender, offender, () -> original.call(skill, defender, offender));
    }

    @WrapOperation(method = "repel", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/HurtableEntityPatch;applyStun(Lyesman/epicfight/world/damagesource/StunType;F)Z"),
            require = 0, expect = 0)
    private boolean efpi$preserveConfirmedBreak(HurtableEntityPatch<?> patch, StunType type, float duration,
                                                Operation<Boolean> original, ServerPlayer defender, Entity offender) {
        if (ParryRepelScope.suppressShort(patch, defender, offender, type == StunType.SHORT,
                () -> patch instanceof LivingEntityPatch<?> living && NeoForgePostureServerEvents.canProtectParryBreak(living))) {
            // Native repel ignores this return value. No SHORT applied; knockback continues.
            return false;
        }
        return original.call(patch, type, duration);
    }
}
