package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.AssassinationDiagnostics;
import dev.nire9734.epicfightposture.compat.AssassinationTargetTolerance;
import net.minecraft.world.phys.HitResult;
import dev.nire9734.epicfightposture.compat.humanoid.LightweightHumanoidPatch;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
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
public abstract class ExecutionRangeMixin {
    private static final String LOOKED_AT =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;";
    private static final String IN_RANGE =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;targetIsInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;DDD)Z";
    private static final String BEHIND =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z";

    // A prepared lightweight patch is not an active CE target. CE's native
    // humanoid-armature check alone would otherwise admit a policy-disabled one.
    // Leave native and addon-owned patches entirely unchanged.
    @Inject(method = "isTargetSupported", at = @At("HEAD"), cancellable = true)
    private static void efpi$requireActiveAutomaticPatch(LivingEntityPatch<?> executorPatch,
                                                         LivingEntityPatch<?> targetPatch,
                                                         CallbackInfoReturnable<Boolean> cir) {
        if ((targetPatch instanceof LightweightHumanoidPatch || targetPatch instanceof LightweightSpiderPatch)
                && (targetPatch.getOriginal() == null
                    || !VanillaHumanoidCompat.isCompatibilityEnabled(targetPatch.getOriginal().getType()))) {
            cir.setReturnValue(false);
        }
    }

    // CE calls canExecute for HUD, eligibility requests and actual server actions.
    @Inject(method = "canExecute", at = @At("HEAD"), cancellable = true)
    private static void efpi$enforcePvpPolicy(LivingEntity executor, LivingEntityPatch<?> executorPatch,
                                              LivingEntity target, LivingEntityPatch<?> targetPatch,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (!ExecutionRange.allowsExecution(executor, target)) cir.setReturnValue(false);
    }

    // CE's own execution-position method preserves custom entity offsets.
    @Shadow
    private static Vec3 getExecutionPosition(LivingEntity executor, LivingEntity target) {
        throw new AssertionError("Mixin shadow");
    }

    // Forge and NeoForge CE builds use different float/double locals for
    // rear geometry. Replace the PvE predicate at method entry instead of
    // depending on those local slots; native PvP geometry remains untouched.
    @Inject(method = "isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("HEAD"), cancellable = true)
    private static void efpi$rearGeometry(LivingEntity executor, LivingEntity target,
                                          double range, CallbackInfoReturnable<Boolean> cir) {
        if (!ExecutionRange.allowsAssassination(executor, target)) {
            ExecutionRange.clearAssassinationGrace(executor);
            cir.setReturnValue(false);
        } else if (ExecutionRange.usesMobRearGeometry(executor, target)) {
            boolean passed = ExecutionRange.mobRearGeometry(executor, target,
                    getExecutionPosition(executor, target), range);
            ExecutionRange.observeAssassinationGeometry(executor, target, passed);
            if (!passed && executor instanceof Player player) AssassinationTargetTolerance.clear(player);
            cir.setReturnValue(passed);
        } else {
            ExecutionRange.clearAssassinationGrace(executor);
        }
    }

    @Inject(method = "canPlayerAssassinate(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("RETURN"))
    private static void efpi$observeServerEligibility(ServerPlayer executor, LivingEntity target,
                                                      CallbackInfoReturnable<Boolean> cir) {
        ExecutionRange.observeAssassinationEligibility(executor, target, cir.getReturnValueZ());
        if (!cir.getReturnValueZ()) AssassinationTargetTolerance.clear(executor);
        try {
            AssassinationDiagnostics.record(executor, "ELIGIBILITY",
                    AssassinationDiagnostics.target(target) + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "tryAssassinate(Lnet/minecraft/server/level/ServerPlayer;)Z", at = @At("RETURN"))
    private static void efpi$clearAfterAssassinationAttempt(ServerPlayer executor, CallbackInfoReturnable<Boolean> cir) {
        ExecutionRange.clearAssassinationGrace(executor);
        AssassinationTargetTolerance.clear(executor);
        try {
            AssassinationDiagnostics.record(executor, "ATTEMPT", "result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    // Newer CE builds also expose a two-argument attempt entry point.
    @Inject(method = "tryAssassinate(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/Integer;)Z",
            at = @At("RETURN"), require = 0)
    private static void efpi$clearAfterAimedAssassinationAttempt(ServerPlayer executor, Integer targetId,
                                                                 CallbackInfoReturnable<Boolean> cir) {
        ExecutionRange.clearAssassinationGrace(executor);
        AssassinationTargetTolerance.clear(executor);
        try {
            AssassinationDiagnostics.record(executor, "ATTEMPT_AIMED",
                    "targetId=" + targetId + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), require = 0)
    private static void efpi$traceLook(Player player, double range, CallbackInfoReturnable<LivingEntity> cir) {
        try {
            AssassinationDiagnostics.record(player, "LOOK",
                    AssassinationDiagnostics.target(cir.getReturnValue()) + " range=" + AssassinationDiagnostics.number(range));
        } catch (RuntimeException | LinkageError ignored) {}
    }

    // Newer Forge CE has a separate strict raycast; absent on older CE builds.
    @Inject(method = "getAssassinationTarget(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void efpi$traceAssassinationTarget(Player player, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity nativeTarget = cir.getReturnValue();
        LivingEntity selected = nativeTarget;
        String source = nativeTarget == null ? "NONE" : "NATIVE";
        try {
            if (selected == null) {
                selected = AssassinationTargetTolerance.find(player);
                if (selected != null) source = "TOLERANCE";
            }
            // Client history belongs to the crosshair overload, not its nested
            // one-argument query. Otherwise a mismatch could refresh history.
            if (!player.level().isClientSide()) {
                if (selected != null) AssassinationTargetTolerance.remember(player, selected);
                else {
                    selected = AssassinationTargetTolerance.held(player);
                    if (selected != null) source = "HELD";
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            selected = nativeTarget;
            source = nativeTarget == null ? "NONE" : "NATIVE";
            AssassinationTargetTolerance.clear(player);
        }
        if (selected != nativeTarget) cir.setReturnValue(selected);
        try {
            AssassinationDiagnostics.record(player, "TARGET",
                    AssassinationDiagnostics.target(selected) + " source=" + source);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "getAssassinationTarget(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void efpi$traceCrosshairMatch(Player player, HitResult hit, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity nativeTarget = cir.getReturnValue();
        LivingEntity selected = nativeTarget;
        String source = nativeTarget == null ? "NONE" : "MATCH";
        try {
            if (selected != null) {
                AssassinationTargetTolerance.remember(player, selected);
            } else {
                LivingEntity candidate = AssassinationTargetTolerance.find(player);
                if (candidate != null) {
                    if (AssassinationTargetTolerance.crosshairAllows(player, hit, candidate)) {
                        selected = candidate;
                        source = "TOLERANCE";
                        AssassinationTargetTolerance.remember(player, selected);
                    } else AssassinationTargetTolerance.clear(player);
                } else {
                    candidate = AssassinationTargetTolerance.held(player);
                    if (AssassinationTargetTolerance.crosshairAllows(player, hit, candidate)) {
                        selected = candidate;
                        source = "HELD";
                        // Do not refresh the remembered tick.
                    } else AssassinationTargetTolerance.clear(player);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            selected = nativeTarget;
            source = nativeTarget == null ? "NONE" : "MATCH";
            AssassinationTargetTolerance.clear(player);
        }
        if (selected != nativeTarget) cir.setReturnValue(selected);
        try {
            AssassinationDiagnostics.record(player, "CROSSHAIR_MATCH",
                    "hit=" + (hit == null ? "NONE" : hit.getType()) + " target="
                    + AssassinationDiagnostics.target(selected) + " source=" + source);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "canAssassinate", at = @At("RETURN"), require = 0)
    private static void efpi$traceAssassinate(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch,
                                               CallbackInfoReturnable<Boolean> cir) {
        try {
            if (executorPatch == null || targetPatch == null) return;
            LivingEntity victim = targetPatch.getOriginal();
            AssassinationDiagnostics.record(executorPatch.getOriginal(), "CAN_ASSASSINATE",
                    AssassinationDiagnostics.target(victim) + " result=" + cir.getReturnValueZ()
                    + " hasAttackTarget=" + (victim instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null));
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "canExecute", at = @At("RETURN"), require = 0)
    private static void efpi$traceCanExecute(LivingEntity executor, LivingEntityPatch<?> executorPatch,
                                            LivingEntity target, LivingEntityPatch<?> targetPatch,
                                            CallbackInfoReturnable<Boolean> cir) {
        try {
            AssassinationDiagnostics.record(executor, "CAN_EXECUTE",
                    AssassinationDiagnostics.target(target) + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @ModifyArg(method = "tryExecute",
            at = @At(value = "INVOKE", target = LOOKED_AT), index = 1, require = 0)
    private static double efpi$lookRange(Player player, double range) {
        return ExecutionRange.scaled(player, range);
    }

    // Older CE has no dedicated assassination selector. Align its search with
    // the standard-size PvE weapon range, leaving ordinary execution untouched.
    @ModifyArg(method = "tryAssassinate",
            at = @At(value = "INVOKE", target = LOOKED_AT), index = 1, require = 0)
    private static double efpi$legacyAssassinationLookRange(Player player, double range) {
        return ExecutionRange.mobAssassinationRange(player, null, range);
    }

    @ModifyArg(method = "tryExecute", at = @At(value = "INVOKE", target = IN_RANGE), index = 3, require = 0)
    private static double efpi$executionRange(LivingEntity player, LivingEntity target,
                                              double minRange, double maxRange, double angle) {
        return ExecutionRange.scaledToTarget(player, target, maxRange);
    }

    @ModifyArg(method = {"tryAssassinate", "canPlayerAssassinate"},
            at = @At(value = "INVOKE", target = BEHIND), index = 2, require = 0)
    private static double efpi$assassinationRange(LivingEntity player, LivingEntity target, double range) {
        return ExecutionRange.assassinationCallRange(player, target, range);
    }
}
