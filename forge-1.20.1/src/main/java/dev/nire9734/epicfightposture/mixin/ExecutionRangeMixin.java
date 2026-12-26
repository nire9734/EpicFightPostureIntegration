package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import dev.nire9734.epicfightposture.ExecutionRideSafety;
import dev.nire9734.epicfightposture.compat.golem.GolemExecutionSupport;
import dev.nire9734.epicfightposture.compat.golem.GolemExecutionDiagnostics;
import dev.nire9734.epicfightposture.compat.golem.GolemCategoryFallbackPolicy;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Item;
import yesman.epicfight.world.capabilities.item.Style;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.config.CECommonConfig;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Unique;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import dev.nire9734.epicfightposture.AssassinationDiagnostics;
import dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry;
import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;
import dev.nire9734.epicfightposture.compat.AssassinationTargetTolerance;
import net.minecraft.world.phys.HitResult;
import dev.nire9734.epicfightposture.compat.humanoid.LightweightHumanoidPatch;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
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
    // The previous victim task must retain its exclusive ownership after
    // the executor's own operation lock is lifted.
    @Inject(method={"tryExecute(Lnet/minecraft/server/level/ServerPlayer;)Z","tryAssassinate(Lnet/minecraft/server/level/ServerPlayer;)Z"},at=@At("HEAD"),cancellable=true)
    private static void efpi$preventOverlappingExecutorTail(ServerPlayer actor,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionExecutorTailRelease.blocksNewExecution(actor))cir.setReturnValue(false);
    }

    @Inject(method="entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Z)Z",at=@At("HEAD"),cancellable=true)
    private static void efpi$preventOverlappingTailForce(LivingEntity actor,LivingEntity victim,boolean forced,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionExecutorTailRelease.blocksNewPair(actor,victim))cir.setReturnValue(false);
    }

    @Inject(method="entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;ZLnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;)Z",at=@At("HEAD"),cancellable=true)
    private static void efpi$preventOverlappingTailTypedForce(LivingEntity actor,LivingEntity victim,boolean forced,ExecutionTypeManager.Type type,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionExecutorTailRelease.blocksNewPair(actor,victim))cir.setReturnValue(false);
    }

    @Inject(method="canExecute",at=@At("HEAD"),cancellable=true)
    private static void efpi$preventOverlappingTailPair(LivingEntity actor,LivingEntityPatch<?> ap,LivingEntity victim,LivingEntityPatch<?> vp,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionExecutorTailRelease.blocksNewPair(actor,victim))cir.setReturnValue(false);
    }

    @Inject(method="canAssassinate",at=@At("HEAD"),cancellable=true)
    private static void efpi$preventOverlappingTailRear(LivingEntityPatch<?> ap,LivingEntityPatch<?> vp,CallbackInfoReturnable<Boolean> cir){
        if(ap!=null&&vp!=null&&ExecutionExecutorTailRelease.blocksNewPair(ap.getOriginal(),vp.getOriginal()))cir.setReturnValue(false);
    }

    @Inject(method="tryAssassinate(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/Integer;)Z",at=@At("HEAD"),cancellable=true,require=0)
    private static void efpi$preventOverlappingTailRearTarget(ServerPlayer actor,Integer id,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionExecutorTailRelease.blocksNewExecution(actor))cir.setReturnValue(false);
    }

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
                    ExecutionRange.mobExecutionPosition(executor, target), range);
            ExecutionRange.observeAssassinationGeometry(executor, target, passed);
            if (!passed && executor instanceof Player player) AssassinationTargetTolerance.clear(player);
            cir.setReturnValue(passed);
        } else {
            ExecutionRange.clearAssassinationGrace(executor);
        }
    }

    @Inject(method = "canPlayerAssassinate(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("RETURN"), cancellable = true)
    private static void efpi$observeServerEligibility(ServerPlayer executor, LivingEntity target,
                                                      CallbackInfoReturnable<Boolean> cir) {
        // Forge CE 2.3.8.1 rejects Player targets only in its HUD eligibility
        // method, not in tryAssassinate. Correct that exact version's negative
        // reply only when all remaining native action predicates also pass.
        if (!cir.getReturnValueZ() && target instanceof Player
                && efpi$forge2381PvpAssassinationEligible(executor, target)) {
            cir.setReturnValue(true);
        }
        ExecutionRange.observeAssassinationEligibility(executor, target, cir.getReturnValueZ());
        if (!cir.getReturnValueZ()) AssassinationTargetTolerance.clear(executor);
        if (!AssassinationDiagnostics.ENABLED) return;
        try {
            AssassinationDiagnostics.record(executor, "ELIGIBILITY",
                    AssassinationDiagnostics.target(target) + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Unique
    private static boolean efpi$forge2381PvpAssassinationEligible(ServerPlayer executor, LivingEntity target) {
        try {
            // Do not assume a future CE release has this same early rejection.
            boolean affectedVersion = ModList.get().getModContainerById("combat_evolution")
                    .map(container -> "2.3.8.1".equals(container.getModInfo().getVersion().toString()))
                    .orElse(false);
            if (!affectedVersion || executor == target || executor.level() != target.level()
                    || !ExecutionRange.allowsAssassination(executor, target)
                    || !CECommonConfig.ENABLED_ASSASSINATION.get()) return false;
            // The minimum compile-time CE dependency lacks this selector.
            // Reflection invokes the installed native method; no PvP aim fallback.
            Object selected = ExecutionHandler.class.getMethod("getAssassinationTarget", Player.class)
                    .invoke(null, executor);
            if (selected != target) return false;
            var executorPatch = EpicFightCapabilities.getEntityPatch(executor, ServerPlayerPatch.class);
            var targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            return executorPatch != null && targetPatch != null
                    && !executor.isSpectator() && !target.isSpectator()
                    && executorPatch.isEpicFightMode()
                    && (executorPatch.getEntityState().canUseSkill()
                        || executorPatch.getEntityState().canBasicAttack())
                    && ExecutionHandler.isBehindTarget(executor, target,
                        ExecutionRange.assassinationCallRange(executor, target, 2.0D))
                    && ExecutionHandler.canAssassinate(executorPatch, targetPatch)
                    && ExecutionHandler.canExecute(executor, executorPatch, target, targetPatch);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            // Fail closed if the installed CE API or configuration differs.
            return false;
        }
    }

    @Inject(method = "tryAssassinate(Lnet/minecraft/server/level/ServerPlayer;)Z", at = @At("RETURN"))
    private static void efpi$clearAfterAssassinationAttempt(ServerPlayer executor, CallbackInfoReturnable<Boolean> cir) {
        ExecutionRange.clearAssassinationGrace(executor);
        AssassinationTargetTolerance.clear(executor);
        if (!AssassinationDiagnostics.ENABLED) return;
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
        if (!AssassinationDiagnostics.ENABLED) return;
        try {
            AssassinationDiagnostics.record(executor, "ATTEMPT_AIMED",
                    "targetId=" + targetId + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), require = 0)
    private static void efpi$traceLook(Player player, double range, CallbackInfoReturnable<LivingEntity> cir) {
        if (!AssassinationDiagnostics.ENABLED) return;
        try {
            AssassinationDiagnostics.record(player, "LOOK",
                    AssassinationDiagnostics.target(cir.getReturnValue()) + " range=" + AssassinationDiagnostics.number(range));
        } catch (RuntimeException | LinkageError ignored) {}
    }

    // Optional on both loaders: CE versions differ, not just the loader.
    @Inject(method = "getAssassinationTarget(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void efpi$assassinationTarget(Player player, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity selected = AssassinationTargetTolerance.dedicated(player, cir.getReturnValue());
        if (selected != cir.getReturnValue()) cir.setReturnValue(selected);
    }

    @Inject(method = "getAssassinationTarget(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void efpi$crosshairTarget(Player player, HitResult hit, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity selected = AssassinationTargetTolerance.crosshair(player, hit, cir.getReturnValue());
        if (selected != cir.getReturnValue()) cir.setReturnValue(selected);
    }

    @Inject(method = "canAssassinate", at = @At("RETURN"), require = 0)
    private static void efpi$traceAssassinate(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch,
                                               CallbackInfoReturnable<Boolean> cir) {
        if (!AssassinationDiagnostics.ENABLED) return;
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
        if (!AssassinationDiagnostics.ENABLED) return;
        try {
            AssassinationDiagnostics.record(executor, "CAN_EXECUTE",
                    AssassinationDiagnostics.target(target) + " result=" + cir.getReturnValueZ());
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Redirect(method = "tryExecute",
            at = @At(value = "INVOKE", target = LOOKED_AT), require = 0)
    private static LivingEntity efpi$lookRange(Player player, double range) {
        return ExecutionRange.executionLook(player, range);
    }

    // Older CE has no dedicated assassination selector. Align its search with
    // the standard-size PvE weapon range, leaving ordinary execution untouched.
    @Redirect(method = "tryAssassinate",
            at = @At(value = "INVOKE", target = LOOKED_AT), require = 0)
    private static LivingEntity efpi$legacyAssassinationLook(Player player, double range) {
        return AssassinationTargetTolerance.legacy(player, range);
    }

    @ModifyArg(method = "tryExecute", at = @At(value = "INVOKE", target = IN_RANGE), index = 3, require = 0)
    private static double efpi$executionRange(LivingEntity player, LivingEntity target,
                                              double minRange, double maxRange, double angle) {
        return ExecutionRange.scaledToTarget(player, target, maxRange);
    }

    // Capture the actual item result too. Entity/datapack overrides still return
    // before CE's custom-type predicate and cannot authorize a fallback.
    @WrapOperation(method = "getExecutionType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;",
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager;getExecutionTypeByItem(Lnet/minecraft/world/item/Item;Lyesman/epicfight/world/capabilities/item/Style;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;"),
            require = 0)
    private static ExecutionTypeManager.Type efpi$captureGolemItem(Item item, Style style,
            LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            Operation<ExecutionTypeManager.Type> original,
            @Share("efpiCandidate") LocalRef<ExecutionTypeManager.Type> observedCandidate,
            @Share("efpiItemCandidate") LocalBooleanRef itemCandidate,
            @Share("efpiCategory") LocalRef<WeaponCategory> observedCategory,
            @Local(ordinal = 0) WeaponCategory category) {
        ExecutionTypeManager.Type selected = original.call(item, style, executor, target);
        observedCategory.set(category);
        observedCandidate.set(selected);
        itemCandidate.set(selected != null);
        if (selected != null)
            GolemExecutionDiagnostics.resolution(executor, target, "ITEM_CAPTURED", category, selected);
        return selected;
    }

    // A null item result proceeds through the ordinary category lookup.
    @WrapOperation(method = "getExecutionType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;",
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager;getExecutionTypeByCategory(Lyesman/epicfight/world/capabilities/item/WeaponCategory;Lyesman/epicfight/world/capabilities/item/Style;Lnet/minecraft/world/item/Item;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;"),
            require = 0)
    private static ExecutionTypeManager.Type efpi$captureGolemCategory(WeaponCategory category,
            Style style, Item item, LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            Operation<ExecutionTypeManager.Type> original,
            @Share("efpiCategory") LocalRef<WeaponCategory> observedCategory,
            @Share("efpiCandidate") LocalRef<ExecutionTypeManager.Type> observedCandidate,
            @Share("efpiItemCandidate") LocalBooleanRef itemCandidate) {
        itemCandidate.set(false);
        ExecutionTypeManager.Type selected = original.call(category, style, item, executor, target);
        observedCategory.set(category);
        observedCandidate.set(selected);
        GolemExecutionDiagnostics.resolution(executor, target, "CATEGORY_CAPTURED", category, selected);
        return selected;
    }

    @WrapOperation(method = "getExecutionType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;",
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/ai/iml/CustomExecuteEntity;canUseCustomType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;)Z"),
            require = 0)
    private static boolean efpi$observeGolemCategoryDecline(CustomExecuteEntity target, LivingEntityPatch<?> executor,
            ExecutionTypeManager.Type candidate, Operation<Boolean> original,
            @Share("efpiCandidate") LocalRef<ExecutionTypeManager.Type> observedCandidate,
            @Share("efpiCategoryDeclined") LocalBooleanRef declined) {
        boolean accepted = original.call(target, executor, candidate);
        declined.set(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(candidate, observedCandidate.get(), !accepted));
        if (target instanceof LivingEntityPatch<?> patch) {
            GolemExecutionDiagnostics.resolution(executor, patch, "CUSTOM_ACCEPTED_" + accepted, null, candidate);
        }
        return accepted;
    }

    @Inject(method = "getExecutionType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void efpi$resolveGolemCategoryFallback(LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            CallbackInfoReturnable<ExecutionTypeManager.Type> cir,
            @Share("efpiCategory") LocalRef<WeaponCategory> observedCategory,
            @Share("efpiCandidate") LocalRef<ExecutionTypeManager.Type> observedCandidate,
            @Share("efpiCategoryDeclined") LocalBooleanRef declined,
            @Share("efpiItemCandidate") LocalBooleanRef itemCandidate) {
        ExecutionTypeManager.Type selected = cir.getReturnValue();
        boolean eligible = GolemCategoryFallbackPolicy.matchesDeclinedCandidate(selected, observedCandidate.get(), declined.get());
        GolemExecutionDiagnostics.resolution(executor, target,
                "RESOLVER_RETURN categoryCaptured=" + (!itemCandidate.get() && observedCandidate.get() != null)
                        + " itemCaptured=" + itemCandidate.get()
                        + " same=" + (selected == observedCandidate.get()) + " declined=" + declined.get(),
                observedCategory.get(), selected);
        if (!eligible) return;
        ExecutionTypeManager.Type replacement =
                itemCandidate.get() ? GolemExecutionSupport.itemCandidate(observedCategory.get(), executor, target, selected)
                        : GolemExecutionSupport.categoryCandidate(observedCategory.get(), executor, target, selected);
        if (replacement != selected) cir.setReturnValue(replacement);
    }

    // Observe actual native resolver results only on player-initiated attempts.
    // These hooks never select/replace a Type nor invoke a resolver an additional time.
    @WrapOperation(method = "tryExecute", at = @At(value = "INVOKE",
            target = "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getExecutionType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;"), require = 0)
    private static ExecutionTypeManager.Type efpi$observeNormalPair(LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            Operation<ExecutionTypeManager.Type> original) {
        var type = original.call(executor, target);
        try {
            RuntimeAnimationRegistry.observeResolvedPair(AnimationAssetRegistry.Action.EXECUTION, executor, target, type);
        } catch (RuntimeException | LinkageError ignored) {
            // Optional observation must never change CE's selected result.
        }
        return type;
    }

    @WrapOperation(method = "tryAssassinate", at = @At(value = "INVOKE",
            target = "Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager;getAssassinationType(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)Lnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;"), require = 0)
    private static ExecutionTypeManager.Type efpi$observeRearPair(LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            Operation<ExecutionTypeManager.Type> original) {
        var type = original.call(executor, target);
        try {
            RuntimeAnimationRegistry.observeResolvedPair(AnimationAssetRegistry.Action.ASSASSINATION, executor, target, type);
        } catch (RuntimeException | LinkageError ignored) {
            // Optional observation must never change CE's selected result.
        }
        return type;
    }

    // Native start event and placement checks have already passed here.
    // Stop behavior exactly as CE requested, then dismount before its teleport.
    @WrapOperation(method = {"tryExecute", "tryAssassinate"},
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/ai/util/BehaviorUtils;stopCurrentBehavior(Lnet/minecraft/world/entity/LivingEntity;)V"), require = 0)
    private static void efpi$dismountBeforePlacement(LivingEntity target, Operation<Void> original,
            @Local(argsOnly = true) ServerPlayer executor) {
        original.call(target);
        ExecutionRideSafety.beforePlacement(executor, target);
    }

    @WrapOperation(method = {"entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Z)Z",
            "entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;ZLnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;)Z"},
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/ai/util/BehaviorUtils;stopCurrentBehavior(Lnet/minecraft/world/entity/LivingEntity;)V"), require = 0)
    private static void efpi$dismountBeforeForcedPlacement(LivingEntity target, Operation<Void> original,
            @Local(argsOnly = true, ordinal = 0) LivingEntity executor) {
        original.call(target);
        ExecutionRideSafety.beforePlacement(executor, target);
    }

    // Both observed CE versions pass the final Type's offset into this call.
    // Do not reconstruct the Type: addon metadata and dedicated types stay intact.
    @WrapOperation(method = {"tryExecute", "tryAssassinate"},
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;calculateExecutionPosition(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;)Lnet/shelmarow/combat_evolution/execution/ExecutionHandler$ExecutionTransform;"),
            require = 0)
    private static ExecutionHandler.ExecutionTransform efpi$placement(Level level, LivingEntity executor,
            LivingEntity target, Vec3 offset, Operation<ExecutionHandler.ExecutionTransform> original,
            @Local ExecutionTypeManager.Type type,
            @Share("efpiGolemVictimRejected") LocalBooleanRef victimRejected) {
        if (!GolemExecutionSupport.allowsPlacement(target, type)) {
            victimRejected.set(true);
            GolemExecutionDiagnostics.placement(executor, target, "VICTIM_REJECTED", type);
            return null;
        }
        if (!ExecutionRange.usesGenericPlacement(executor, target, type)) {
            var transform = original.call(level, executor, target, offset);
            GolemExecutionDiagnostics.placement(executor, target,
                    transform == null ? "CE_POSITION_NULL" : "POSITION_OK", type);
            return transform;
        }
        ExecutionHandler.ExecutionTransform transform = original.call(level, executor, target,
                ExecutionRange.executionOffset(target, offset));
        boolean allowed = transform != null && ExecutionRange.executionDestinationAllowed(executor, transform.position());
        GolemExecutionDiagnostics.placement(executor, target,
                transform == null ? "CE_POSITION_NULL" : allowed ? "POSITION_OK" : "TRAVEL_REJECTED", type);
        return allowed ? transform : null;
    }

    // Change only CE's existing normal-execution action-bar text after our
    // own victim veto. Genuine space failures retain the native message.
    @ModifyExpressionValue(method = "tryExecute",
            at = @At(value = "CONSTANT", args = "stringValue=text.combat_evolution.not_available_pos"),
            require = 0)
    private static String efpi$golemExecutionFailureMessage(String original,
            @Share("efpiGolemVictimRejected") LocalBooleanRef victimRejected) {
        return victimRejected.get()
                ? "epicfight_posture_integration.execution.no_compatible_animation" : original;
    }

    // CE's forced-execution overloads also create tasks using their own local type.
    // Validate it without applying the player-initiated generic movement policy.
    @WrapOperation(method = {"entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Z)Z",
            "entityForceExecute(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;ZLnet/shelmarow/combat_evolution/execution/ExecutionTypeManager$Type;)Z"},
            at = @At(value = "INVOKE", target = "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;calculateExecutionPosition(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;)Lnet/shelmarow/combat_evolution/execution/ExecutionHandler$ExecutionTransform;"),
            require = 0)
    private static ExecutionHandler.ExecutionTransform efpi$forcedGolemPlacement(Level level, LivingEntity executor,
            LivingEntity target, Vec3 offset, Operation<ExecutionHandler.ExecutionTransform> original,
            @Local ExecutionTypeManager.Type type) {
        if (!GolemExecutionSupport.allowsPlacement(target, type)) {
            GolemExecutionDiagnostics.placement(executor, target, "FORCE_VICTIM_REJECTED", type);
            return null;
        }
        var transform = original.call(level, executor, target, offset);
        GolemExecutionDiagnostics.placement(executor, target,
                transform == null ? "FORCE_CE_POSITION_NULL" : "FORCE_POSITION_OK", type);
        return transform;
    }

    @ModifyArg(method = {"tryAssassinate", "canPlayerAssassinate"},
            at = @At(value = "INVOKE", target = BEHIND), index = 2, require = 0)
    private static double efpi$assassinationRange(LivingEntity player, LivingEntity target, double range) {
        return ExecutionRange.assassinationCallRange(player, target, range);
    }
}

