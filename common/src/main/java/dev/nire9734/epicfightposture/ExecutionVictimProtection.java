package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import dev.nire9734.epicfightposture.animation.registry.ExecutionVisualBinding;
import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BiFunction;
import java.util.UUID;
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
 * Server-side victim-only protection for one EFPI-owned incapacitation.
 * Guard breaks and adopted CE executions share one registry and action gates.
 * This registry never grants execution damage authorization.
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
    private record EffectGoalFrame(GoalFrame selectorFrame, Goal goal) {}
    private static final ExecutionNativeAiScope<EffectGoalFrame> EFFECT_GOAL_SCOPE = new ExecutionNativeAiScope<>();

    /** Exact registered goal in the currently executing selector, never inferred by name. */
    static Class<?> effectGoalClass(Mob mob) {
        EffectGoalFrame effect = EFFECT_GOAL_SCOPE.owner();
        return effect != null && effect.selectorFrame() == GOAL_SCOPE.owner()
                && effect.selectorFrame().mob() == mob ? effect.goal().getClass() : null;
    }

    private record Handoff(Lease lease, ExecutionTask task, UUID key, Handoff parent) {}
    private static final ThreadLocal<Handoff> HANDOFF = new ThreadLocal<>();

    private static final class Lease {
        final WeakReference<ExecutionTask> task;
        final WeakReference<LivingEntity> victim, executor;
        final String victimClip, executorClip;
        final ExecutionVictimWindow window;
        final WeakReference<ServerLevel> level;
        final Object generation;
        final GuardBreakControlWindow guardWindow;
        final BiPredicate<LivingEntity, Object> guardOwner;
        final BiFunction<LivingEntity, Object, GuardBreakPlayback.Sample> guardSample;

        boolean guardBreak() { return guardWindow != null; }
        final ExecutionEffectTrace effectTrace;
        int reported;
        final java.util.Set<String> blockedGoalStarts = new java.util.HashSet<>();
        long lastSync = Long.MIN_VALUE;
        boolean visualBindingReported;

        Lease(ExecutionTask task, LivingEntity victim, LivingEntity executor,
                String victimClip, String executorClip, int declaredTicks) {
            this.level = new WeakReference<>((ServerLevel) victim.level());
            this.generation = null;
            this.guardWindow = null;
            this.guardOwner = null;
            this.guardSample = null;
            this.task = new WeakReference<>(task);
            this.victim = new WeakReference<>(victim);
            this.executor = new WeakReference<>(executor);
            this.victimClip = victimClip;
            this.executorClip = executorClip;
            this.effectTrace = new ExecutionEffectTrace(Integer.toString(System.identityHashCode(task)));
            this.window = new ExecutionVictimWindow(victim.level().getGameTime(), declaredTicks);
        }

        Lease(LivingEntity victim, Object generation, BiPredicate<LivingEntity, Object> owner,
                BiFunction<LivingEntity, Object, GuardBreakPlayback.Sample> sample) {
            this.level = new WeakReference<>((ServerLevel) victim.level());
            this.victim = new WeakReference<>(victim);
            this.executor = new WeakReference<>(null);
            this.task = new WeakReference<>(null);
            this.victimClip = this.executorClip = null;
            this.window = null;
            this.generation = generation;
            this.guardOwner = owner;
            this.guardSample = sample;
            this.guardWindow = new GuardBreakControlWindow(victim.level().getGameTime());
            this.effectTrace = new ExecutionEffectTrace("GB-" + System.identityHashCode(generation));
        }
    }

    private static boolean server(Entity entity) {
        return entity != null && entity.level() instanceof ServerLevel level
                && level.getServer().isSameThread();
    }

    /** Called synchronously by the shared Posture engine, not a native stun observer. */
    public static void guardBreakConfirmed(LivingEntity victim, Object generation,
            BiPredicate<LivingEntity, Object> owner,
            BiFunction<LivingEntity, Object, GuardBreakPlayback.Sample> sample) {
        HookGuard.run("guard break control confirmation", () -> {
            if (!server(victim) || victim instanceof Player || !victim.isAlive()
                    || victim.isRemoved() || generation == null) return;
            Lease prior = VICTIMS.get(victim);
            if (prior != null && (prior.generation == generation
                    || (!prior.guardBreak() && active(victim)))) return;
            Lease lease = new Lease(victim, generation, owner, sample);
            if (!lease.guardWindow.retain(victim.level().getGameTime(), owner.test(victim, generation),
                    sample.apply(victim, generation))) {
                if (ExecutionDiagnostics.enabled()) LOGGER.info("EFPI CONTROL stage=GUARD_BREAK_NOT_GRANTED targetId={} tick={}",
                        victim.getId(), victim.tickCount);
                return;
            }
            install(victim, lease);
        });
    }

    public static void guardBreakReleased(LivingEntity victim, Object generation) {
        if (!armed || !server(victim)) return;
        Lease lease = VICTIMS.get(victim);
        if (lease != null && lease.guardBreak() && lease.generation == generation
                && lease.victim.get() == victim) release(lease);
    }

    /** Bound a same-thread transition to the actual CE registration transaction.
     * Capture the prior guard while it is still owned, before native insertion.
     * The scope never grants a new guard or execution on its own.
     */
    public static void withRegistration(UUID key, Object candidate, Runnable original) {
        if (!armed) {
            original.run();
            return;
        }
        Handoff parent = HANDOFF.get(), frame = null;
        if (candidate instanceof ExecutionTask task
                && candidate instanceof ExecutionTaskState.TaskView view) {
            try {
                LivingEntity target = view.efpi$target();
                if (server(target) && target.getUUID().equals(key)) {
                    Lease prior = VICTIMS.get(target);
                    if (prior != null && prior.guardBreak() && handoffFor(prior) == null && active(target))
                        frame = new Handoff(prior, task, key, parent);
                }
            } catch (RuntimeException | LinkageError failure) {
                HookGuard.report("guard break handoff entry", failure);
            }
        }
        if (frame == null) {
            original.run();
            return;
        }
        HANDOFF.set(frame);
        try {
            original.run();
        } finally {
            if (parent == null) HANDOFF.remove(); else HANDOFF.set(parent);
            // A failed or foreign registration cannot revive a stale break.
            // A successfully installed execution is a different lease.
            LivingEntity target = frame.lease.victim.get();
            if (server(target) && VICTIMS.get(target) == frame.lease) active(target);
        }
    }

    private static Handoff handoffFor(Lease lease) {
        for (Handoff frame = HANDOFF.get(); frame != null; frame = frame.parent) {
            if (frame.lease == lease) return frame;
        }
        return null;
    }

    /** Strict read-only PvE arbitration; no grant creation, refresh or sync. */
    public static boolean ownsGuardBreakForArbitration(LivingEntity victim) {
        if (!armed || !server(victim)) return false;
        Lease lease = VICTIMS.get(victim);
        if (lease == null || !lease.guardBreak()) return false;
        return checkSafely(() -> lease.victim.get() == victim && lease.level.get() == victim.level()
                && !victim.isRemoved() && victim.isAlive()
                && lease.guardOwner.test(victim, lease.generation)
                && lease.guardWindow.canRetain(victim.level().getGameTime(), true,
                        lease.guardSample.apply(victim, lease.generation)));
    }

    /** Report the active protection kind to the operator command. */
    static PostureEngine.DebugBreakResult debugProtectionReason(LivingEntity victim) {
        if (!active(victim)) return null;
        Lease lease = VICTIMS.get(victim);
        return lease != null && lease.guardBreak() && !ExecutionTaskState.hasActiveTask(victim)
                ? PostureEngine.DebugBreakResult.ALREADY_BROKEN
                : PostureEngine.DebugBreakResult.EXECUTING;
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
            // A new execution by this actor must not renew another victim's old lease.
            Lease executorPrior = EXECUTORS.get(executor);
            if (executorPrior != VICTIMS.get(victim)) release(executorPrior);
            install(victim, lease);
        });
    }

    /** Replacement is atomic on the server thread: no false/true client gap. */
    private static void install(LivingEntity victim, Lease lease) {
        Lease prior = VICTIMS.put(victim, lease);
        if (prior != null) {
            LivingEntity oldExecutor = prior.executor.get();
            if (oldExecutor != null && EXECUTORS.get(oldExecutor) == prior) EXECUTORS.remove(oldExecutor);
        }
        LivingEntity executor = lease.executor.get();
        if (executor != null) EXECUTORS.put(executor, lease);
        armed = true;
        lease.lastSync = victim.level().getGameTime();
        publish(victim, true);
        if (ExecutionDiagnostics.enabled() && (lease.guardBreak() || (prior != null && prior.guardBreak())))
            LOGGER.info("EFPI CONTROL stage={} targetId={} tick={} token={}",
                    lease.guardBreak() ? "GUARD_BREAK_START" : "GUARD_BREAK_TO_EXECUTION",
                    victim.getId(), victim.tickCount, lease.effectTrace.task());
    }

    private static void release(Lease lease) {
        if (lease == null) return;
        LivingEntity victim = lease.victim.get(), executor = lease.executor.get();
        if (victim != null && VICTIMS.get(victim) == lease) {
            VICTIMS.remove(victim);
            publish(victim, false);
            if (ExecutionDiagnostics.enabled() && lease.guardBreak()) LOGGER.info("EFPI CONTROL stage=GUARD_BREAK_END targetId={} tick={} token={}",
                    victim.getId(), victim.tickCount, lease.effectTrace.task());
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
            if (lease.guardBreak()) {
                boolean owned = lease.victim.get() == victim && !victim.isRemoved() && victim.isAlive()
                        && lease.level.get() == victim.level() && lease.guardOwner.test(victim, lease.generation);
                long now = victim.level().getGameTime();
                if (lease.guardWindow.withinLifetime(now, owned)) {
                    Handoff frame = handoffFor(lease);
                    if (frame != null
                            && ExecutionStartObservation.registeredHere(frame.task, frame.key)
                            && ExecutionTaskState.nativeTaskFor(victim) == frame.task
                            && !frame.task.isFinished()) return true;
                    if (lease.guardWindow.retain(now, true,
                            lease.guardSample.apply(victim, lease.generation))) return true;
                }
                release(lease);
                return false;
            }
            LivingEntity executor = lease.executor.get();
            boolean valid = lease.victim.get() == victim && !victim.isRemoved()
                    && lease.level.get() == victim.level() && executor != null && !executor.isRemoved()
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

    /** Read-only visual identity attached to the existing protection heartbeat.
     * Guard protection and the post-task cleanup window never issue a pair proof.
     */
    public static ExecutionVisualBinding visualBinding(LivingEntity victim){
        if(!armed||!server(victim)||!victim.isAlive()||victim.isRemoved())return null;
        try{
            Lease lease=VICTIMS.get(victim);
            if(lease==null||lease.guardBreak()||lease.victim.get()!=victim||lease.level.get()!=victim.level())return null;
            var executor=lease.executor.get();var task=lease.task.get();
            if(executor==null||!executor.isAlive()||executor.isRemoved()||executor.level()!=victim.level()
                    ||EXECUTORS.get(executor)!=lease||task==null||task.isFinished()
                    ||ExecutionTaskState.nativeTaskFor(victim)!=task
                    ||!((Object)task instanceof ExecutionTaskState.TaskView view)||!view.efpi$startConfirmed()
                    ||view.efpi$target()!=victim||view.efpi$executor()!=executor)return null;
            var type=view.efpi$executionType();
            if(type==null||!lease.victimClip.equals(type.executedAnimation().registryName().toString())
                    ||!lease.executorClip.equals(type.executionAnimation().registryName().toString())
                    ||!exactRealClip(victim,type.executedAnimation())
                    ||!exactRealClip(executor,type.executionAnimation()))return null;
            var proof=RuntimeAnimationRegistry.nativeVisualBinding(type);
            if(proof!=null){
                var executorDigest=RuntimeAnimationRegistry.executorVisualDigest(type);
                if(executorDigest!=null)proof=proof.withExecutor(executor.getId(),executor.getUUID(),executorDigest);
            }
            if(proof!=null&&!lease.visualBindingReported&&ExecutionDiagnostics.enabled()){
                lease.visualBindingReported=true;
                LOGGER.info("[EFPI-PAIR-RETARGET] server proof targetId={} executor={} victim={} digest={}",
                        victim.getId(),proof.executorClip(),proof.victimClip(),proof.victimDigest());
            }
            return proof;
        }catch(RuntimeException|LinkageError unavailable){return null;}
    }

    private static boolean exactRealClip(LivingEntity entity,AssetAccessor<? extends StaticAnimation> clip){
        var patch=EpicFightCapabilities.getEntityPatch(entity,LivingEntityPatch.class);
        if(patch==null||clip==null||clip.isEmpty())return false;
        var player=patch.getAnimator().getPlayerFor(null);
        return player!=null&&!player.isEmpty()&&!player.isEnd()&&player.getRealAnimation()==clip;
    }

    private static void reportOnce(LivingEntity mob, int flag, String action) {
        if (!ExecutionDiagnostics.enabled()) return;
        Lease lease = VICTIMS.get(mob);
        if (lease == null || (lease.reported & flag) != 0) return;
        lease.reported |= flag;
        LOGGER.info("EFPI EXEC PROTECTION action={} target={} targetId={} tick={} phase={}",
                action, mob.getType(), mob.getId(), mob.tickCount,
                lease.guardBreak() ? "GUARD_BREAK" : "EXECUTION");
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
                    ExecutionVictimProtection::active, () -> {
                        Lease lease = VICTIMS.get(attacker);
                        // Only an exact confirmed CE strike can exempt outgoing
                        // damage; a tag alone is not ownership evidence.
                        return lease != null && !lease.guardBreak()
                                && source instanceof yesman.epicfight.world.damagesource.EpicFightDamageSource epic
                                && checkSafely(() -> ExecutionTaskState.confirmedDamageTask(attacker, damaged, epic) != null);
                    })) return false;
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

    /** CONTROL.4b: reject eligibility before native canUse, never start/stop a Goal.
     * Existing vanilla tick gates remain independent of this NEW-start-only decision. */
    public static boolean suppressGoalStart(WrappedGoal wrapped) {
        if (GOAL_SCOPE.owner() == null || wrapped == null || wrapped.isRunning()) return false;
        if (suppressStandardGoal(wrapped)) return true;
        GoalFrame frame = frameFor(wrapped);
        if (frame == null || !ExecutionGoalStartRules.blocks(frame.mob(), wrapped.getGoal())
                || !active(frame.mob())) return false;
        Lease lease = VICTIMS.get(frame.mob());
        if (lease == null) return false;
        if (!ExecutionDiagnostics.enabled()) return true;
        String goal = wrapped.getGoal().getClass().getName();
        if (lease.blockedGoalStarts.size() < 64 && lease.blockedGoalStarts.add(goal))
            LOGGER.info("EFPI CONTROL stage=CUSTOM_GOAL_START_BLOCKED task={} target={} targetId={} tick={} phase={} goal={}",
                    lease.effectTrace.task(), frame.mob().getType(), frame.mob().getId(), frame.mob().tickCount,
                    lease.guardBreak() ? "GUARD_BREAK" : "EXECUTION", goal);
        return true;
    }

    /** Only recognized attack goal families may supply a projectile creation scope.
     * Custom subclasses still execute their tick; unknown phase goals remain untouched.
     */
    public static void runGoalTick(WrappedGoal wrapped, Runnable nativeTick) {
        if (GOAL_SCOPE.owner() == null && PROJECTILE_SCOPE.owner() == null && EFFECT_GOAL_SCOPE.owner() == null) {
            nativeTick.run();
            return;
        }
        if (suppressStandardGoal(wrapped)) return;
        GoalFrame frame = frameFor(wrapped);
        Goal goal = wrapped.getGoal();
        boolean attack = frame != null && (goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal
                || goal instanceof RangedBowAttackGoal<?> || goal instanceof RangedCrossbowAttackGoal<?>);
        Runnable scopedTick = () -> {
            if (!attack && PROJECTILE_SCOPE.owner() == null) nativeTick.run();
            else PROJECTILE_SCOPE.run(attack ? frame.mob() : null, nativeTick);
        };
        // Record provenance, not permission to pause or mutate custom goals.
        if (frame == null && EFFECT_GOAL_SCOPE.owner() == null) scopedTick.run();
        else EFFECT_GOAL_SCOPE.run(frame == null ? null : new EffectGoalFrame(frame, goal), scopedTick);
    }

    /** Only the existing exact, registered native attack-goal tick scope. */
    static boolean nativeAttackMount(Mob mob) {
        GoalFrame frame = GOAL_SCOPE.owner();
        return PROJECTILE_SCOPE.owner() == mob && frame != null && frame.mob() == mob && active(mob);
    }

    /** Do not cancel disk-loaded projectiles, unknown phase-goal spawns or animation callbacks outside native attack goals. */
    public static boolean suppressNewProjectile(Entity entity, boolean loadedFromDisk) {
        if (!armed || loadedFromDisk || !(entity instanceof Projectile projectile) || !server(entity)) return false;
        Mob mob = PROJECTILE_SCOPE.owner();
        GoalFrame frame = GOAL_SCOPE.owner();
        return mob != null && frame != null && frame.mob() == mob && checkSafely(() -> {
            if (projectile.getOwner() != mob || !active(mob)
                    || !ExecutionRideSafety.canCancelSpawn(mob, entity)) return false;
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


