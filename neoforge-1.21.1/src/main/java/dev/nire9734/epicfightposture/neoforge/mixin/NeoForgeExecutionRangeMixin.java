package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionRange;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import dev.nire9734.epicfightposture.client.ClientPostureStore;

/**
 * Server side: weapon-scaled ranges for Combat Evolution executions and assassinations.
 * Combat Evolution passes fixed ranges (4.0 execution, 2.0 assassination);
 * {@link ExecutionRange} scales them by the held weapon and the server's
 * execution_range_multiplier. Injections are optional: on a Combat Evolution
 * build without these calls, its own ranges stay in effect.
 */
@Mixin(value = net.shelmarow.combat_evolution.execution.ExecutionHandler.class, remap = false)
public abstract class NeoForgeExecutionRangeMixin {
    // Server: ordinary player executions must originate in an EFPI posture break.
    @Redirect(method = "tryExecute", at = @At(value = "INVOKE",
            target = "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;isTargetGuardBreak(Lyesman/epicfight/api/asset/AssetAccessor;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Z"))
    private static boolean efpi$requirePostureBreak(AssetAccessor<? extends StaticAnimation> animation, LivingEntityPatch<?> patch) {
        if (patch.getOriginal() instanceof Player target && !NeoForgePostureServerEvents.permitsPvpExecution(target)) return false;
        return ExecutionHandler.isTargetGuardBreak(animation, patch);
    }

    // CE's packet tries assassination first. A native guard break must not
    // become an assassination bypass. Genuine rear assassinations against
    // non-broken targets keep CE's original eligibility and distance rules.
    @Inject(method = "canAssassinate", at = @At("RETURN"), cancellable = true)
    private static void efpi$rejectStaminaBreakAssassination(LivingEntityPatch<?> executor,
            LivingEntityPatch<?> patch, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() || !(executor.getOriginal() instanceof Player)
                || !(patch.getOriginal() instanceof Player target)
                || target.level().isClientSide() || NeoForgePostureServerEvents.permitsPvpExecution(target)) return;
        var animationPlayer = patch.getAnimator().getPlayerFor(null);
        if (animationPlayer != null && ExecutionHandler.isTargetGuardBreak(animationPlayer.getRealAnimation(), patch)) {
            cir.setReturnValue(false);
        }
    }

    // A second server-side gate at CE's final normal-execution eligibility
    // check, independent of the animation predicate.
    @Redirect(method = "tryExecute", at = @At(value = "INVOKE",
            target = "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;canExecute(Lnet/minecraft/world/entity/LivingEntity;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/LivingEntity;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Z"))
    private static boolean efpi$validateNormalExecution(LivingEntity executor, LivingEntityPatch<?> executorPatch,
            LivingEntity target, LivingEntityPatch<?> targetPatch) {
        if (executor instanceof Player && target instanceof Player victim
                && !NeoForgePostureServerEvents.permitsPvpExecution(victim)) return false;
        return ExecutionHandler.canExecute(executor, executorPatch, target, targetPatch);
    }

    @Inject(method = "isTargetGuardBreak", at = @At("RETURN"), cancellable = true)
    private static void efpi$clientPostureBreak(AssetAccessor<? extends StaticAnimation> animation,
            LivingEntityPatch<?> patch, CallbackInfoReturnable<Boolean> cir) {
        if (patch.getOriginal() instanceof Player target && target.level().isClientSide()) {
            var posture = ClientPostureStore.get(target.getId(), target.getUUID());
            if (posture != null && !posture.broken) cir.setReturnValue(false);
        }
    }

    private static final String LOOKED_AT =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;";
    private static final String IN_RANGE =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;targetIsInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;DDD)Z";
    private static final String BEHIND =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z";

    @ModifyArg(method = {"tryExecute", "tryAssassinate"},
            at = @At(value = "INVOKE", target = LOOKED_AT), index = 1, require = 0)
    private static double efpi$lookRange(Player player, double range) {
        return ExecutionRange.scaled(player, range);
    }

    @ModifyArg(method = "tryExecute", at = @At(value = "INVOKE", target = IN_RANGE), index = 3, require = 0)
    private static double efpi$executionRange(LivingEntity player, LivingEntity target,
                                              double minRange, double maxRange, double angle) {
        return ExecutionRange.scaledToTarget(player, target, maxRange);
    }

    @ModifyArg(method = {"tryAssassinate", "canPlayerAssassinate"},
            at = @At(value = "INVOKE", target = BEHIND), index = 2, require = 0)
    private static double efpi$assassinationRange(LivingEntity player, LivingEntity target, double range) {
        return ExecutionRange.scaledToTarget(player, target, range);
    }
}
