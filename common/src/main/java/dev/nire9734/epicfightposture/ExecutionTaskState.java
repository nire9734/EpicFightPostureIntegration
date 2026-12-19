package dev.nire9734.epicfightposture;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Read-only CE task and damage probes. Never adopts a task or changes playback. */
public final class ExecutionTaskState {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution");

    public static boolean hasActiveTask(LivingEntity entity) {
        if (entity == null) return false;
        try {
            return TickTaskManager.getTask(entity.getUUID()) instanceof ExecutionTask task
                    && task.getTarget() == entity && !task.isFinished();
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE active task probe", failure);
            return false;
        }
    }

    public static boolean isExecutionDamage(DamageSource source) {
        try {
            return source != null && (source.is(CEDamageTypeTags.EXECUTION)
                    || source.is(CEDamageTypeTags.EXECUTION_FINISHED));
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE execution damage tag", failure);
            return false;
        }
    }

    /** One line per lifecycle boundary; does not inspect player inventories or retain objects. */
    public static void trace(ExecutionTask task, String stage) {
        HookGuard.run("execution lifecycle trace", () -> {
            var executor = task.getExecutor();
            var victim = task.getTarget();
            var type = task.getExecutionType();
            LOGGER.info("EFPI EXEC TRACE stage={} target={} targetId={} adopted={} done={} ticks={} expectedExecutor={} expectedVictim={} executor={} victim={}",
                    stage, victim.getType(), victim.getId(),
                    TickTaskManager.getTask(victim.getUUID()) == task, task.isFinished(), type.totalTick(),
                    type.executionAnimation().registryName(), type.executedAnimation().registryName(),
                    playback(executor), playback(victim));
        });
    }

    private static String playback(LivingEntity entity) {
        try {
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            if (patch == null) return "no_patch";
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null) return "no_player";
            var real = player.getRealAnimation();
            return (real == null || real.isEmpty() ? "empty" : real.registryName().toString())
                    + "[elapsed=" + player.getElapsedTime() + ",end=" + player.isEnd() + "]";
        } catch (RuntimeException | LinkageError failure) {
            return "probe_failed:" + failure.getClass().getSimpleName();
        }
    }

    private ExecutionTaskState() {}
}
