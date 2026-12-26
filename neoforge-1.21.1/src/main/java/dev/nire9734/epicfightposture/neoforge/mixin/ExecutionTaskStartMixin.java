package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.nire9734.epicfightposture.ExecutionStartObservation;
import dev.nire9734.epicfightposture.ExecutionRideSafety;
import dev.nire9734.epicfightposture.ExecutionTaskState;
import dev.nire9734.epicfightposture.ExecutionMotionTrace;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import net.shelmarow.combat_evolution.effect.CEMobEffects;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.ExecutionYawProtection;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ExecutionTask.class, remap = false)
public abstract class ExecutionTaskStartMixin implements ExecutionTaskState.TaskView {
    @Shadow @Final private LivingEntity target;
    @Shadow @Final private LivingEntity executor;
    @Shadow @Final private ExecutionTypeManager.Type executionType;

    @Override public LivingEntity efpi$target() { return target; }
    @Override public LivingEntity efpi$executor() { return executor; }
    @Override public ExecutionTypeManager.Type efpi$executionType() { return executionType; }
    @Unique private boolean efpi$committed;
    @Unique private ExecutionMotionTrace efpi$motionTrace;
    @Unique private boolean efpi$executorEffectAbsent;
    @Override public boolean efpi$startConfirmed() { return efpi$committed; }

    @WrapMethod(method = "onStart")
    private void efpi$observeStart(Operation<Void> original) {
        ExecutionTask task = (ExecutionTask) (Object) this;
        ExecutionTaskState.trace(task, "START_ENTER");
        ExecutionStartObservation.start(this, () -> {
                    original.call();
                    ExecutionTaskState.trace(task, "START_RETURN");
                },
                () -> HookGuard.run("confirmed execution start", () -> {
                    ExecutionTaskState.trace(task, "CONFIRMED");
                    if (efpi$committed) return;
                    efpi$committed = true;
                    ExecutionTaskState.rememberConfirmed(task);
                    ExecutionVictimProtection.confirmed(task);
                    ExecutionYawProtection.confirmed(target);
                    efpi$motionTrace = ExecutionMotionTrace.begin(task);
                    ExecutionExecutorTailRelease.begin(task,efpi$executorEffectAbsent,()->executor.getEffect(CEMobEffects.ON_EXECUTION));
                    NeoForgePostureServerEvents.onExecutionConfirmed(target);
                }),
                () -> HookGuard.run("failed execution start", () -> {
                    ExecutionTaskState.trace(task, "START_FAILED");
                    NeoForgePostureServerEvents.onExecutionStartFailed(target);
                }), () -> {
                    ExecutionRideSafety.beforePlacement(executor,target);
                    efpi$executorEffectAbsent=ExecutionExecutorTailRelease.effectAbsent(executor,()->executor.getEffect(CEMobEffects.ON_EXECUTION));
                });
    }

    @Inject(method = "onTick", at = @At("HEAD"))
    private void efpi$traceMotionTick(CallbackInfo ci) {
        if (efpi$motionTrace != null) efpi$motionTrace.tick((ExecutionTask) (Object) this);
        ExecutionExecutorTailRelease.tick((ExecutionTask)(Object)this,()->executor.getEffect(CEMobEffects.ON_EXECUTION),()->executor.removeEffect(CEMobEffects.ON_EXECUTION));
    }

    @Inject(method = "onFinish", at = @At("HEAD"))
    private void efpi$traceFinish(CallbackInfo ci) {
        ExecutionTaskState.trace((ExecutionTask) (Object) this, "FINISH_ENTER");
        if (efpi$motionTrace != null) {
            efpi$motionTrace.finish((ExecutionTask) (Object) this);
            efpi$motionTrace = null;
        }
    }

    @Inject(method = "onFinish", at = @At("RETURN"))
    private void efpi$traceFinishReturn(CallbackInfo ci) {
        ExecutionTaskState.trace((ExecutionTask) (Object) this, "FINISH_RETURN");
        ExecutionExecutorTailRelease.finish((ExecutionTask)(Object)this);
    }

    // The audited CE variants invoke these in executor/victim order. Use the
    // owner and method name, not the accessor descriptor of a single EF build.
    @Inject(method = "onStart", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;playAnimationSynchronized",
            ordinal = 0, shift = At.Shift.AFTER))
    private void efpi$executorPlaybackReturned(CallbackInfo ci) {
        ExecutionStartObservation.playbackReturned(this, 0);
    }

    @Inject(method = "onStart", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;playAnimationSynchronized",
            ordinal = 1, shift = At.Shift.AFTER))
    private void efpi$victimPlaybackReturned(CallbackInfo ci) {
        ExecutionStartObservation.playbackReturned(this, 1);
    }
}

