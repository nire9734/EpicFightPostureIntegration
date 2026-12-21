package dev.nire9734.epicfightposture;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import java.lang.reflect.Method;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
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
        default boolean efpi$startConfirmed() { return false; }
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

    static Object nativeTaskFor(LivingEntity entity) { return taskFor(entity.getUUID()); }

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

    /** A missing/unknown registry is not evidence of absence. */
    public static boolean confirmedTaskAbsent(LivingEntity entity) {
        if (entity == null || !ExecutionStartObservation.hasObservedTaskRegistry()) return false;
        try {
            return taskFor(entity.getUUID()) == null && ExecutionStartObservation.hasObservedTaskRegistry();
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE task absence probe", failure);
            return false;
        }
    }

    /** Strict pair and animation identity for a synchronous execution strike observation. */
    static ExecutionTask confirmedDamageTask(LivingEntity executor, LivingEntity victim,
            yesman.epicfight.world.damagesource.EpicFightDamageSource source) {
        if (executor == victim || executor.level() != victim.level() || victim.isRemoved()
                || executor.isRemoved() || !executor.isAlive() || !victim.isAlive()
                || !(victim.level() instanceof net.minecraft.server.level.ServerLevel level)
                || !level.getServer().isSameThread()
                || source.getEntity() != executor || !isExecutionDamage(source)) return null;
        Object candidate = taskFor(victim.getUUID());
        if (!(candidate instanceof ExecutionTask task) || !((Object) task instanceof TaskView view)
                || !view.efpi$startConfirmed() || task.isFinished() || view.efpi$target() != victim || view.efpi$executor() != executor)
            return null;
        var animation = source.getAnimation();
        return animation != null && animation.registryName().equals(view.efpi$executionType()
                .executionAnimation().registryName()) ? task : null;
    }

    // Confirmed task playback identity outlives the native task registry entry.
    // Both actor references are weak (the victim is the weak map key).
    private static final Map<LivingEntity, PlaybackLease> PLAYBACK = new WeakHashMap<>();
    private static final Map<LivingEntity, PlaybackLease> EXECUTOR_PLAYBACK = new WeakHashMap<>();

    private static final class PlaybackLease {
        final WeakReference<LivingEntity> executor, victim;
        final WeakReference<ExecutionTask> task;
        final String expectedExecutor, expectedVictim;
        boolean lastExecutor = true, lastVictim = true;
        PlaybackLease(ExecutionTask task, LivingEntity executor, LivingEntity victim, String expectedExecutor, String expectedVictim) {
            this.task = new WeakReference<>(task);
            this.executor = new WeakReference<>(executor);
            this.victim = new WeakReference<>(victim);
            this.expectedExecutor = expectedExecutor;
            this.expectedVictim = expectedVictim;
        }
    }

    public static void rememberConfirmed(ExecutionTask task) {
        HookGuard.run("confirmed execution playback identity", () -> {
            if (!((Object) task instanceof TaskView view)) return;
            LivingEntity target = view.efpi$target();
            if (!(target.level() instanceof net.minecraft.server.level.ServerLevel)) return;
            var type = view.efpi$executionType();
            forgetPlayback(target);
            LivingEntity executor = view.efpi$executor();
            PlaybackLease lease = new PlaybackLease(task, executor, target,
                    type.executionAnimation().registryName().toString(),
                    type.executedAnimation().registryName().toString());
            PLAYBACK.put(target, lease);
            EXECUTOR_PLAYBACK.put(executor, lease);
        });
    }

    /** Server-only exact CE executor authority for the narrow native model-yaw release hook.
     * Never creates or extends a playback lease. Do not authorize by animation class alone. */
    static boolean confirmedExecutorClip(LivingEntity executor, String clip) {
        if (executor == null || executor.isRemoved() || !executor.isAlive()
                || !(executor.level() instanceof net.minecraft.server.level.ServerLevel level)
                || !level.getServer().isSameThread()) return false;
        PlaybackLease lease = EXECUTOR_PLAYBACK.get(executor);
        if (lease == null || lease.executor.get() != executor || !lease.expectedExecutor.equals(clip)) return false;
        LivingEntity victim = lease.victim.get();
        ExecutionTask task = lease.task.get();
        return victim != null && !victim.isRemoved() && victim.level() == level
                && PLAYBACK.get(victim) == lease && task != null
                && taskFor(victim.getUUID()) == task && !task.isFinished()
                && (Object) task instanceof TaskView view && view.efpi$startConfirmed()
                && view.efpi$executor() == executor && view.efpi$target() == victim;
    }

    /** Null means no confirmed task identity available; callers may use the legacy probe. */
    public static Boolean expectedPlaybackActive(LivingEntity victim) {
        PlaybackLease lease = PLAYBACK.get(victim);
        if (lease == null) return null;
        LivingEntity executor = lease.executor.get();
        boolean executorActive = executor != null && executor.level() == victim.level()
                && EXECUTOR_PLAYBACK.get(executor) == lease && matchesPlayback(executor, lease.expectedExecutor);
        boolean victimActive = matchesPlayback(victim, lease.expectedVictim);
        if (executorActive != lease.lastExecutor || victimActive != lease.lastVictim) {
            lease.lastExecutor = executorActive;
            lease.lastVictim = victimActive;
            tracePosture(victim, "PLAYBACK_CHANGED");
        }
        return executorActive || victimActive;
    }

    static boolean matchesPlayback(LivingEntity entity, String expected) {
        if (entity == null || entity.isRemoved()) return false;
        try {
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            if (patch == null) return false;
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null || player.isEnd()) return false;
            var real = player.getRealAnimation();
            return real != null && !real.isEmpty() && expected.equals(real.registryName().toString());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("confirmed execution playback probe", failure);
            return false;
        }
    }

    private static final Map<LivingEntity, Integer> LAST_INDEPENDENT_TRACE = new WeakHashMap<>();

    /** Rate limit pressure diagnostics to one record per victim per 20 ticks. */
    public static void traceIndependentProtection(LivingEntity victim) {
        if (!ExecutionDiagnostics.enabled()) return;
        int now = victim.tickCount;
        Integer last = LAST_INDEPENDENT_TRACE.get(victim);
        if (last == null || now - last >= 20 || now < last) {
            LAST_INDEPENDENT_TRACE.put(victim, now);
            tracePosture(victim, "INDEPENDENT_EXECUTION_PROTECTED");
        }
    }

    public static void tracePosture(LivingEntity victim, String stage) {
        if (!ExecutionDiagnostics.enabled()) return;
        HookGuard.run("execution posture trace", () -> {
            PlaybackLease lease = PLAYBACK.get(victim);
            LOGGER.info("EFPI EXEC POSTURE stage={} target={} targetId={} uuid={} tick={} gameTime={} activeTask={} expectedExecutor={} expectedVictim={} executor={} victim={} executorRide={}",
                    stage, victim.getType(), victim.getId(), victim.getUUID(), victim.tickCount, victim.level().getGameTime(), hasActiveTask(victim),
                    lease == null ? "none" : lease.expectedExecutor,
                    lease == null ? "none" : lease.expectedVictim,
                    lease == null ? "unknown" : playback(lease.executor.get()), playback(victim),
                    ExecutionRideSafety.describe(lease == null ? null : lease.executor.get()));
        });
    }

    public static void forgetPlayback(LivingEntity victim) {
        PlaybackLease lease = PLAYBACK.remove(victim);
        if (lease == null) return;
        LivingEntity executor = lease.executor.get();
        if (executor != null && EXECUTOR_PLAYBACK.get(executor) == lease) EXECUTOR_PLAYBACK.remove(executor);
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

    /** One line per lifecycle boundary, including the held weapon's registry ID. */
    public static void trace(ExecutionTask task, String stage) {
        HookGuard.run("execution lifecycle trace", () -> {
            if (!((Object) task instanceof TaskView view)) {
                LOGGER.warn("EFPI EXEC TRACE stage={} task view unavailable", stage);
                return;
            }
            if (!ExecutionDiagnostics.enabled()) return;
            var executor = view.efpi$executor();
            var victim = view.efpi$target();
            var type = view.efpi$executionType();
            LOGGER.info("EFPI EXEC TRACE stage={} target={} targetId={} uuid={} gameTime={} adopted={} done={} ticks={} weapon={} expectedExecutor={} expectedVictim={} executor={} victim={} executorRide={}",
                    stage, victim.getType(), victim.getId(), victim.getUUID(), victim.level().getGameTime(),
                    taskFor(victim.getUUID()) == task, task.isFinished(), type.totalTick(),
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(executor.getMainHandItem().getItem()),
                    type.executionAnimation().registryName(), type.executedAnimation().registryName(),
                    playback(executor), playback(victim), ExecutionRideSafety.describe(executor));
        });
    }

    private static String playback(LivingEntity entity) {
        try {
            if (entity == null) return "no_entity";
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            if (patch == null) return "no_patch";
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null) return "no_player";
            var real = player.getRealAnimation();
            return (real == null || real.isEmpty() ? "empty" : real.registryName().toString())
                    + "[class=" + (real == null || real.isEmpty() ? "empty" : real.get().getClass().getName())
                    + ",elapsed=" + player.getElapsedTime() + ",end=" + player.isEnd() + "]";
        } catch (RuntimeException | LinkageError failure) {
            return "probe_failed:" + failure.getClass().getSimpleName();
        }
    }

    private ExecutionTaskState() {}
}


