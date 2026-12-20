package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-side victim-only protection for adopted CE executions. Deliberately
 * independent of posture eligibility, damage amount, renderer and patch ownership.
 * Never mutates CE tasks, animation time, goals, attributes or another mod's state.
 */
public final class ExecutionVictimProtection {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Protection");
    private static volatile boolean armed;
    private static BiConsumer<LivingEntity, Boolean> sync = (victim, active) -> {};

    public static void installSync(BiConsumer<LivingEntity, Boolean> sink) {
        sync = sink;
    }

    private static void publish(LivingEntity victim, boolean active) {
        if (server(victim)) HookGuard.run("execution protection sync", () -> sync.accept(victim, active));
    }
    private static final Map<LivingEntity, Lease> VICTIMS = new WeakHashMap<>();
    private static final Map<LivingEntity, Lease> EXECUTORS = new WeakHashMap<>();
    private record GoalFrame(Mob mob, GoalSelector selector) {}
    private static final ExecutionNativeAiScope<GoalFrame> GOAL_SCOPE = new ExecutionNativeAiScope<>();
    private static final ExecutionNativeAiScope<Mob> PROJECTILE_SCOPE = new ExecutionNativeAiScope<>();

    private static final class Lease {
        final WeakReference<ExecutionTask> task;
        final WeakReference<LivingEntity> victim, executor;
        final String victimClip, executorClip;
        final ExecutionVictimWindow window;
        final ExecutionEffectTrace effectTrace;
        int reported;
        long lastSync = Long.MIN_VALUE;

        Lease(ExecutionTask task, LivingEntity victim, LivingEntity executor,
                String victimClip, String executorClip, int declaredTicks) {
            this.task = new WeakReference<>(task);
            this.victim = new WeakReference<>(victim);
            this.executor = new WeakReference<>(executor);
            this.victimClip = victimClip;
            this.executorClip = executorClip;
            this.effectTrace = new ExecutionEffectTrace(Integer.toString(System.identityHashCode(task)));
            this.window = new ExecutionVictimWindow(victim.level().getGameTime(), declaredTicks);
        }
    }

    private static boolean server(Entity entity) {
        return entity != null && entity.level() instanceof ServerLevel level
                && level.getServer().isSameThread();
    }

    /** Called only by the existing adopted-task confirmation callbacks. */
    public static void confirmed(ExecutionTask task) {
        HookGuard.run("execution victim protection confirmation", () -> {
            if (!((Object) task instanceof ExecutionTaskState.TaskView view)) return;
            LivingEntity victim = view.efpi$target(), executor = view.efpi$executor();
            if (!server(victim) || victim instanceof Player || !victim.isAlive()
                    || executor == null || executor == victim || executor.isRemoved()
                    || executor.level() != victim.level()) return;
            var type = view.efpi$executionType();
            Lease lease = new Lease(task, victim, executor,
                    type.executedAnimation().registryName().toString(),
                    type.executionAnimation().registryName().toString(), type.totalTick());
            release(VICTIMS.get(victim));
            // A new execution by this actor must not renew another victim's old lease.
            release(EXECUTORS.get(executor));
            VICTIMS.put(victim, lease);
            EXECUTORS.put(executor, lease);
            armed = true;
            lease.lastSync = victim.level().getGameTime();
            publish(victim, true);
        });
    }

    private static void release(Lease lease) {
        if (lease == null) return;
        LivingEntity victim = lease.victim.get(), executor = lease.executor.get();
        if (victim != null && VICTIMS.get(victim) == lease) {
            VICTIMS.remove(victim);
            publish(victim, false);
        }
        if (executor != null && EXECUTORS.get(executor) == lease) EXECUTORS.remove(executor);
        armed = !VICTIMS.isEmpty();
    }

    public static void onLeave(Entity entity) {
        if (!armed || !server(entity) || !(entity instanceof LivingEntity living)) return;
        Lease victimLease = VICTIMS.get(living), executorLease = EXECUTORS.get(living);
        if (victimLease != null && victimLease.victim.get() == living) release(victimLease);
        if (executorLease != null && executorLease.executor.get() == living) release(executorLease);
    }

    private static boolean checkSafely(BooleanSupplier check) {
        try { return check.getAsBoolean(); }
        catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution victim protection probe", failure);
            return false;
        }
    }

    public static boolean active(LivingEntity victim) {
        if (!armed || !server(victim)) return false;
        Lease lease = VICTIMS.get(victim);
        if (lease == null) return false;
        try {
            LivingEntity executor = lease.executor.get();
            boolean valid = lease.victim.get() == victim && !victim.isRemoved() && executor != null && !executor.isRemoved()
                    && executor.level() == victim.level() && EXECUTORS.get(executor) == lease;
            Object nativeTask = valid ? ExecutionTaskState.nativeTaskFor(victim) : null;
            ExecutionTask expected = lease.task.get();
            boolean replaced = nativeTask != null && nativeTask != expected;
            boolean taskActive = valid && nativeTask != null && nativeTask == expected && !expected.isFinished();
            boolean playback = valid && !taskActive &&
                    (ExecutionTaskState.matchesPlayback(victim, lease.victimClip)
                    || ExecutionTaskState.matchesPlayback(executor, lease.executorClip));
            if (lease.window.retain(victim.level().getGameTime(), valid, replaced, taskActive, playback)) return true;
            release(lease);
            return false;
        } catch (RuntimeException | LinkageError failure) {
            release(lease);
            HookGuard.report("execution victim lifetime probe", failure);
            return false;
        }
    }

    private static void reportOnce(LivingEntity mob, int flag, String action) {
        Lease lease = VICTIMS.get(mob);
        if (lease == null || (lease.reported & flag) != 0) return;
        lease.reported |= flag;
        LOGGER.info("EFPI EXEC PROTECTION action={} target={} targetId={} tick={}",
                action, mob.getType(), mob.getId(), mob.tickCount);
    }

    // Only read the existing lease; diagnostics must not refresh or release it.
    static ExecutionEffectTrace effectTrace(Mob mob) {
        if (!armed || !server(mob)) return null;
        Lease lease = VICTIMS.get(mob);
        return lease != null && lease.victim.get() == mob ? lease.effectTrace : null;
    }

    static void reportIndependent(Mob mob, int flag, String action) {
        reportOnce(mob, flag, action);
    }

    /** Refresh expiry even when the target has no Posture state. */
    public static void tick(LivingEntity entity) {
        if (!armed || !server(entity) || !VICTIMS.containsKey(entity)) return;
        if (!active(entity)) return;
        Lease lease = VICTIMS.get(entity);
        long now = entity.level().getGameTime();
        if (lease != null && now - lease.lastSync >= 10) {
            lease.lastSync = now;
            publish(entity, true);
        }
    }

    /** Attacker attribution is authoritative; only use a projectile owner as a fallback. */
    public static boolean suppressDamage(LivingEntity damaged, DamageSource source) {
        if (!armed || !server(damaged) || source == null) return false;
        return checkSafely(() -> {
            LivingEntity attributed = source.getEntity() instanceof LivingEntity living ? living : null;
            LivingEntity attacker = ExecutionVictimDamagePolicy.attacker(attributed, () ->
                    source.getDirectEntity() instanceof Projectile projectile
                            && projectile.getOwner() instanceof LivingEntity owner ? owner : null);
            if (!ExecutionVictimDamagePolicy.suppress(damaged, attacker,
                    attacker != null && attacker.level() == damaged.level(),
                    ExecutionVictimProtection::active, () -> ExecutionTaskState.isExecutionDamage(source))) return false;
            reportOnce(attacker, 1, "DAMAGE_BLOCKED");
            return true;
        });
    }

    /** Run native goals normally; only specific standard attack operations are intercepted. */
    public static void runGoals(Mob mob, GoalSelector selector, Runnable nativeCall) {
        boolean blocked = active(mob);
        if (GOAL_SCOPE.owner() == null && !blocked) {
            nativeCall.run();
            return;
        }
        GOAL_SCOPE.run(blocked ? new GoalFrame(mob, selector) : null, nativeCall);
    }

    public static boolean suppressNativeAttack(Mob mob) {
        GoalFrame frame = GOAL_SCOPE.owner();
        if (frame == null || frame.mob() != mob || !active(mob)) return false;
        reportOnce(mob, 2, "NATIVE_MELEE_BLOCKED");
        return true;
    }

    private static GoalFrame frameFor(WrappedGoal wrapped) {
        GoalFrame frame = GOAL_SCOPE.owner();
        if (frame == null || !active(frame.mob())) return null;
        // A reentrant, unrelated selector is not the protected Mob's selector.
        try {
            for (WrappedGoal candidate : frame.selector().getAvailableGoals()) {
                if (candidate == wrapped) return frame;
            }
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution goal ownership probe", failure);
        }
        return null;
    }

    /** Exact vanilla types only: unknown/custom subclasses may own phase logic. */
    public static boolean suppressStandardGoal(WrappedGoal wrapped) {
        GoalFrame frame = frameFor(wrapped);
        if (frame == null) return false;
        Goal goal = wrapped.getGoal();
        Class<?> type = goal.getClass();
        boolean standard = type == MeleeAttackGoal.class || type == RangedAttackGoal.class
                || type == RangedBowAttackGoal.class || type == RangedCrossbowAttackGoal.class;
        if (standard) reportOnce(frame.mob(), 4, "STANDARD_GOAL_BLOCKED");
        return standard;
    }

    /** Only recognized attack goal families may supply a projectile creation scope.
     * Custom subclasses still execute their tick; unknown phase goals remain untouched.
     */
    public static void runGoalTick(WrappedGoal wrapped, Runnable nativeTick) {
        if (GOAL_SCOPE.owner() == null && PROJECTILE_SCOPE.owner() == null) {
            nativeTick.run();
            return;
        }
        if (suppressStandardGoal(wrapped)) return;
        GoalFrame frame = frameFor(wrapped);
        Goal goal = wrapped.getGoal();
        boolean attack = frame != null && (goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal
                || goal instanceof RangedBowAttackGoal<?> || goal instanceof RangedCrossbowAttackGoal<?>);
        if (!attack && PROJECTILE_SCOPE.owner() == null) nativeTick.run();
        else PROJECTILE_SCOPE.run(attack ? frame.mob() : null, nativeTick);
    }

    /** Do not cancel disk-loaded projectiles, unknown phase-goal spawns or animation callbacks outside native attack goals. */
    public static boolean suppressNewProjectile(Entity entity, boolean loadedFromDisk) {
        if (!armed || loadedFromDisk || !(entity instanceof Projectile projectile) || !server(entity)) return false;
        Mob mob = PROJECTILE_SCOPE.owner();
        GoalFrame frame = GOAL_SCOPE.owner();
        return mob != null && frame != null && frame.mob() == mob && checkSafely(() -> {
            if (projectile.getOwner() != mob || !active(mob)) return false;
            reportOnce(mob, 8, "NATIVE_PROJECTILE_BLOCKED");
            return true;
        });
    }

    public static boolean suppressNativeMotion(Mob mob) {
        if (!active(mob)) return false;
        reportOnce(mob, 16, "NATIVE_MOTION_BLOCKED");
        return true;
    }

    /** These are vanilla AI movement inputs, not CE position, root motion or velocity. */
    public static void clearNativeMoveInput(Mob mob) {
        mob.setXxa(0F);
        mob.setYya(0F);
        mob.setZza(0F);
    }

    private ExecutionVictimProtection() {}
}
