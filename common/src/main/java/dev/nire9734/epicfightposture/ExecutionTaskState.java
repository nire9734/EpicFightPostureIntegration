package dev.nire9734.epicfightposture;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import java.lang.reflect.Method;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Read-only CE task and damage probes. Never adopts a task or changes playback. */
public final class ExecutionTaskState {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution");

    /** Implemented on CE's real task by the existing start mixins on both loaders. */
    public interface TaskView {
        LivingEntity efpi$target();
        LivingEntity efpi$executor();
        ExecutionTypeManager.Type efpi$executionType();
    }

    // Some CE versions expose getTask publicly; the older compile baseline does not.
    // Resolve the optional API once, and otherwise read the native map already
    // observed by ExecutionTaskRegistrationMixin. No direct linkage to the getter.
    private static volatile Method publicLookup = findPublicLookup();

    private static Method findPublicLookup() {
        try {
            return TickTaskManager.class.getMethod("getTask", UUID.class);
        } catch (NoSuchMethodException unavailable) {
            return null;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE public task lookup resolution", failure);
            return null;
        }
    }

    private static Object taskFor(UUID id) {
        // After the first native insertion the exact registry is available;
        // avoid reflection on the hot attack path, including negative lookups.
        if (ExecutionStartObservation.hasObservedTaskRegistry())
            return ExecutionStartObservation.observedTask(id);
        Method lookup = publicLookup;
        if (lookup != null) {
            try {
                return lookup.invoke(null, id);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                publicLookup = null;
                HookGuard.report("CE public task lookup invocation", failure);
            }
        }
        return ExecutionStartObservation.observedTask(id);
    }

    public static boolean hasActiveTask(LivingEntity entity) {
        if (entity == null) return false;
        try {
            return taskFor(entity.getUUID()) instanceof ExecutionTask task
                    && (Object) task instanceof TaskView view
                    && view.efpi$target() == entity && !task.isFinished();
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
            if (!((Object) task instanceof TaskView view)) {
                LOGGER.warn("EFPI EXEC TRACE stage={} task view unavailable", stage);
                return;
            }
            var executor = view.efpi$executor();
            var victim = view.efpi$target();
            var type = view.efpi$executionType();
            LOGGER.info("EFPI EXEC TRACE stage={} target={} targetId={} adopted={} done={} ticks={} expectedExecutor={} expectedVictim={} executor={} victim={}",
                    stage, victim.getType(), victim.getId(),
                    taskFor(victim.getUUID()) == task, task.isFinished(), type.totalTick(),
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
