package dev.nire9734.epicfightposture;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Opt-in observation of native CE task motion. This records actual entity positions,
 * not inferred animation root tracks or collision/support proofs. Lifecycle ownership
 * remains with CE. No world queries, force, animation evaluation or new packets.
 */
public final class ExecutionMotionTrace {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Motion");
    private static final boolean DETAIL = Boolean.getBoolean("efpi.executionMotionDiagnostics");
    private static final boolean ENABLED = DETAIL || Boolean.getBoolean("efpi.runtimeDiagnostics");
    static final int MAX_TICK_SAMPLES = 240;

    static final class Budget {
        private long last = Long.MIN_VALUE;
        private int count;
        boolean take(long tick) {
            if (count >= MAX_TICK_SAMPLES || tick <= last) return false;
            last = tick;
            count++;
            return true;
        }
        int count() { return count; }
    }

    private final Budget budget = new Budget();
    private final long started;
    private final Vec3 executorOrigin, victimOrigin;
    private final String executorClip, victimClip;
    private final String token;
    private boolean finished;
    private int executorAirborne,victimAirborne;
    private double executorMaxHorizontal,victimMaxHorizontal;

    private ExecutionMotionTrace(ExecutionTask task, ExecutionTaskState.TaskView view) {
        LivingEntity executor = view.efpi$executor(), victim = view.efpi$target();
        started = victim.level().getGameTime();
        executorOrigin = executor.position();
        victimOrigin = victim.position();
        executorClip = view.efpi$executionType().executionAnimation().registryName().toString();
        victimClip = view.efpi$executionType().executedAnimation().registryName().toString();
        token = victim.getUUID() + "/" + started + "/" + Integer.toHexString(System.identityHashCode(task));
    }

    public static ExecutionMotionTrace begin(ExecutionTask task) {
        if (!ENABLED) return null;
        try {
            if (!(task instanceof ExecutionTaskState.TaskView view) || !valid(task, view, true)) return null;
            ExecutionMotionTrace trace = new ExecutionMotionTrace(task, view);
            trace.write(view, "START");
            return trace;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution motion trace start", failure);
            return null;
        }
    }

    private static boolean valid(ExecutionTask task, ExecutionTaskState.TaskView view, boolean active) {
        LivingEntity victim = view.efpi$target(), executor = view.efpi$executor();
        return view.efpi$startConfirmed() && victim != null && executor != null
                && victim != executor && victim.level() instanceof ServerLevel level
                && level.getServer().isSameThread() && executor.level() == level
                && (!active || (!victim.isRemoved() && !executor.isRemoved()
                    && !task.isFinished() && ExecutionTaskState.nativeTaskFor(victim) == task));
    }

    public void tick(ExecutionTask task) {
        if (finished) return;
        try {
            if (!(task instanceof ExecutionTaskState.TaskView view) || !valid(task, view, true)) {
                finished = true;
                LOGGER.info("EFPI MOTION stage=INVALIDATED task={} samples={}", token, budget.count());
                return;
            }
            if (budget.take(view.efpi$target().level().getGameTime())) {
                if(!view.efpi$executor().onGround())executorAirborne++;
                if(!view.efpi$target().onGround())victimAirborne++;
                Vec3 ea=view.efpi$executor().position().subtract(executorOrigin);
                Vec3 va=view.efpi$target().position().subtract(victimOrigin);
                executorMaxHorizontal=Math.max(executorMaxHorizontal,Math.hypot(ea.x,ea.z));
                victimMaxHorizontal=Math.max(victimMaxHorizontal,Math.hypot(va.x,va.z));
                if(DETAIL)write(view, "TICK");
                if (DETAIL && budget.count() == MAX_TICK_SAMPLES)
                    LOGGER.info("EFPI MOTION stage=LIMIT task={} samples={}", token, budget.count());
            }
        } catch (RuntimeException | LinkageError failure) {
            finished = true;
            HookGuard.report("execution motion trace tick", failure);
        }
    }

    public void finish(ExecutionTask task) {
        if (finished) return;
        finished = true;
        HookGuard.run("execution motion trace finish", () -> {
            if (task instanceof ExecutionTaskState.TaskView view && valid(task, view, false)){
                write(view, "FINISH");
                LOGGER.info("EFPI MOTION stage=SUMMARY task={} samples={} executorAirborne={} victimAirborne={} executorMaxHorizontal={} victimMaxHorizontal={} (observed, not support proof)",
                        token,budget.count(),executorAirborne,victimAirborne,executorMaxHorizontal,victimMaxHorizontal);
            }
        });
    }

    private void write(ExecutionTaskState.TaskView view, String stage) {
        LivingEntity executor = view.efpi$executor(), victim = view.efpi$target();
        LOGGER.info("EFPI MOTION stage={} task={} gameTime={} offsetTick={} executorType={} victimType={} expectedExecutor={} expectedVictim={} relative={} executor={} victim={}",
                stage, token, victim.level().getGameTime(), victim.level().getGameTime() - started,
                executor.getType(), victim.getType(), executorClip, victimClip,
                vec(executor.position().subtract(victim.position())),
                actor(executor, executorOrigin), actor(victim, victimOrigin));
    }

    private static String vec(Vec3 v) {
        return v.x + "," + v.y + "," + v.z;
    }

    private static String actor(LivingEntity entity, Vec3 origin) {
        var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
        var player = patch == null || patch.getAnimator() == null ? null : patch.getAnimator().getPlayerFor(null);
        var clip = player == null ? null : player.getRealAnimation();
        String clipId = clip == null || clip.isEmpty() ? "-" : clip.registryName().toString();
        var box = entity.getBoundingBox();
        return "[id=" + entity.getId() + ",pos=" + vec(entity.position())
                + ",fromStart=" + vec(entity.position().subtract(origin))
                + ",velocity=" + vec(entity.getDeltaMovement())
                + ",entityYaw=" + entity.getYRot() + ",bodyYaw=" + entity.yBodyRot
                + ",headYaw=" + entity.yHeadRot + ",pitch=" + entity.getXRot()
                + ",patchYaw=" + (patch == null ? "unknown" : patch.getYRot())
                + ",turnLocked=" + (patch == null ? "unknown" : patch.getEntityState().turningLocked())
                + ",clip=" + clipId + ",elapsed=" + (player == null ? "unknown" : player.getElapsedTime())
                + ",ended=" + (player == null ? "unknown" : player.isEnd())
                + ",onGround=" + entity.onGround() + ",water=" + entity.isInWater()
                + ",lava=" + entity.isInLava() + ",box=" + box.minX + "," + box.minY + "," + box.minZ
                + "," + box.maxX + "," + box.maxY + "," + box.maxZ + "]";
    }
}
