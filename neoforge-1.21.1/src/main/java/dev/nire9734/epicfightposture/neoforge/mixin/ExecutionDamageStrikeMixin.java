package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionDamageTracker;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@Mixin(value = AttackAnimation.class, remap = false)
public abstract class ExecutionDamageStrikeMixin {
    @WrapOperation(method = "hurtCollidingEntities", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;attack(Lyesman/epicfight/world/damagesource/EpicFightDamageSource;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/InteractionHand;)Lyesman/epicfight/api/utils/AttackResult;"), require = 0)
    private AttackResult efpi$observeExecutionStrike(LivingEntityPatch<?> patch, EpicFightDamageSource source,
                                                     Entity target, InteractionHand hand, Operation<AttackResult> original) {
        return ExecutionDamageTracker.observe(patch, target, source, () -> original.call(patch, source, target, hand));
    }
}
