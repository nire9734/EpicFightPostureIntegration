package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionRange;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Server side: weapon-scaled ranges for Combat Evolution executions and assassinations.
 * Combat Evolution passes fixed ranges (4.0 execution, 2.0 assassination);
 * {@link ExecutionRange} scales them by the held weapon and the server's
 * execution_range_multiplier. Injections are optional: on a Combat Evolution
 * build without these calls, its own ranges stay in effect.
 */
@Mixin(value = net.shelmarow.combat_evolution.execution.ExecutionHandler.class, remap = false)
public abstract class NeoForgeExecutionRangeMixin {
    private static final String LOOKED_AT =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;";
    private static final String IN_RANGE =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;targetIsInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;DDD)Z";
    private static final String BEHIND =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z";

    // CE calls canExecute for HUD, eligibility requests and actual server actions.
    @Inject(method = "canExecute", at = @At("HEAD"), cancellable = true)
    private static void efpi$enforcePvpPolicy(LivingEntity executor, LivingEntityPatch<?> executorPatch,
                                              LivingEntity target, LivingEntityPatch<?> targetPatch,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (!ExecutionRange.allowsExecution(executor, target)) cir.setReturnValue(false);
    }

    // Both the client prompt and the actual server assassination call this
    // predicate. Do not veto canExecute here: ordinary executions remain valid.
    @Inject(method = "isBehindTarget", at = @At("HEAD"), cancellable = true)
    private static void efpi$enforceAssassinationPolicy(LivingEntity executor, LivingEntity target,
                                                       double range, CallbackInfoReturnable<Boolean> cir) {
        if (!ExecutionRange.allowsAssassination(executor, target)) cir.setReturnValue(false);
    }

    // CE first stores executor.position - target.position as a Vec3, then
    // independently checks distance to its execution position. Project only
    // that first local onto XZ. CE's own zero-vector check rejects vertical-only
    // alignment and its original +/-30 degree cosine threshold is untouched.
    @ModifyVariable(method = "isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("STORE"), ordinal = 0, require = 1, allow = 1)
    private static Vec3 efpi$mobRearDirection(Vec3 direction, LivingEntity executor, LivingEntity target, double range) {
        return ExecutionRange.assassinationDirection(direction, executor, target);
    }

    // The first float local is CE's target head yaw converted to radians.
    // Replace only that local, leaving native range/threshold/custom logic intact.
    @ModifyVariable(method = "isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("STORE"), ordinal = 0, require = 1, allow = 1)
    private static float efpi$mobRearYaw(float yawRadians, LivingEntity executor, LivingEntity target, double range) {
        return ExecutionRange.assassinationYawRadians(yawRadians, executor, target);
    }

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
