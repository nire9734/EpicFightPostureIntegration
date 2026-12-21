package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.shelmarow.combat_evolution.ai.iml.IDamageSourceData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

/** Invocation-local observation and authorization boundary for confirmed CE strikes. */
public final class ExecutionDamageTracker {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution");
    // Keep a sentinel even for unconfirmed/nested calls, so a subsequent
    // nested confirmed attack cannot acquire top-level authorization.
    private record Invocation(Frame frame, boolean nested) {}
    private static final Invocation UNCONFIRMED = new Invocation(null, true);
    private static final ThreadLocal<Invocation> ACTIVE = new ThreadLocal<>();

    private static Frame currentFrame() {
        Invocation context = ACTIVE.get();
        return context == null ? null : context.frame();
    }

    private static final class Frame {
        final Object task;
        final LivingEntity executor, victim;
        final EpicFightDamageSource source;
        final float before, absorptionBefore;
        final int phase;
        final boolean finished;
        int nativeCalls, incoming, nativeDepth;
        boolean nativeAccepted, incomingCanceled, damageCanceled, ambiguous;
        float requested = Float.NaN, eventAmount = Float.NaN, committedLoss;
        Frame(Object task, LivingEntity executor, LivingEntity victim, EpicFightDamageSource source) {
            this.task = task;
            this.executor = executor;
            this.victim = victim;
            this.source = source;
            boolean trace = ExecutionDiagnostics.enabled();
            before = trace ? victim.getHealth() : Float.NaN;
            absorptionBefore = trace ? victim.getAbsorptionAmount() : Float.NaN;
            phase = trace && (Object) source instanceof IDamageSourceData data ? data.getSourcePhaseIndex() : -1;
            finished = trace && source.is(net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags.EXECUTION_FINISHED);
        }
    }

    private static Frame begin(LivingEntityPatch<?> patch, Entity target, EpicFightDamageSource source) {
        try {
            if (!(patch.getOriginal() instanceof Player executor) || !(target instanceof LivingEntity victim)
                    || victim instanceof Player || source == null) return null;
            if (!ExecutionTaskState.isExecutionDamage(source)) return null;
            var task = ExecutionTaskState.confirmedDamageTask(executor, victim, source);
            if (task == null) {
                if (ExecutionDiagnostics.enabled()) LOGGER.info("EFPI EXEC DAMAGE outcome=UNCONFIRMED_STRIKE executor={} target={} targetId={} tick={}",
                        executor.getId(), victim.getType(), victim.getId(), victim.tickCount);
                return null;
            }
            return new Frame(task, executor, victim, source);
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution strike observation setup", failure);
            return null;
        }
    }

    /** The original operation is called exactly once, with its result/exception unchanged. */
    public static AttackResult observe(LivingEntityPatch<?> patch, Entity target, EpicFightDamageSource source,
                                       Supplier<AttackResult> original) {
        Invocation parent = ACTIVE.get();
        Frame frame = begin(patch, target, source);
        // Do not ascribe nested attack work to the parent, even with identical source.
        if (parent != null && parent.frame() != null) parent.frame().ambiguous = true;
        ACTIVE.set(frame == null ? UNCONFIRMED : new Invocation(frame, parent != null));
        AttackResult result = null;
        boolean returned = false;
        try {
            result = original.get();
            returned = true;
            return result;
        } finally {
            if (parent == null) ACTIVE.remove(); else ACTIVE.set(parent);
            if (frame != null && ExecutionDiagnostics.enabled()) {
                final AttackResult observed = result;
                final boolean completed = returned;
                HookGuard.run("execution strike observation result", () -> report(frame, observed, completed));
            }
        }
    }

    private static Frame matching(Entity target, DamageSource source) {
        Frame frame = currentFrame();
        return frame != null && frame.victim == target && frame.source == source ? frame : null;
    }

    /** Capture the virtual hurt call, before a modded override can return early. */
    public static boolean nativeHurt(Player executor, Entity target, DamageSource source, float amount, BooleanSupplier original) {
        Frame frame = matching(target, source);
        if (frame == null || frame.executor != executor) {
            Invocation parent = ACTIVE.get();
            if (parent == null || parent.frame() == null) return original.getAsBoolean();
            // An unrelated native call must never inherit the outer authorization.
            parent.frame().ambiguous = true;
            ACTIVE.set(UNCONFIRMED);
            try {
                return original.getAsBoolean();
            } finally {
                ACTIVE.set(parent);
            }
        }
        frame.nativeCalls++;
        frame.requested = amount;
        frame.nativeDepth++;
        if (frame.nativeDepth > 1) frame.ambiguous = true;
        try {
            boolean accepted = original.getAsBoolean();
            frame.nativeAccepted |= accepted;
            return accepted;
        } finally {
            frame.nativeDepth--;
        }
    }

    public static boolean observing() { return currentFrame() != null; }

    /** Pure return-site probes can skip their argument preparation as well. */
    public static boolean diagnosticsObserving() {
        return ExecutionDiagnostics.enabled() && observing();
    }

    // Diagnostic-only context. No authorizing or revalidation side effects.
    static boolean diagnosticInvocationActive() { return ACTIVE.get() != null; }

    static net.minecraft.world.entity.Mob nativeEffectVictim() {
        Invocation context = ACTIVE.get();
        Frame frame = context == null ? null : context.frame();
        return frame != null && !context.nested() && !frame.ambiguous && frame.nativeDepth == 1
                && frame.nativeCalls == 1 && frame.victim instanceof net.minecraft.world.entity.Mob mob ? mob : null;
    }

    /**
     * Necessary authorization for an audited adapter at its exact native
     * defense predicate. This is NOT sufficient proof of adapter compatibility
     * or direct call origin: the adapter must establish those separately.
     * Does not call hurt, change source tags, mutate health, or consume a hit.
     */
    public static boolean permitsNativeDefenseBypass(Entity target, DamageSource source,
            ExecutionDefenseAuthorization.Defense defense) {
        Frame frame = matching(target, source);
        Invocation context = ACTIVE.get();
        if (frame == null || context == null || !ExecutionDefenseAuthorization.eligible(
                defense, context.nested(), frame.nativeDepth, frame.nativeCalls,
                frame.ambiguous, frame.incoming,
                frame.incomingCanceled || frame.damageCanceled || !Float.isNaN(frame.eventAmount)
                        || frame.committedLoss != 0 || frame.nativeAccepted,
                frame.requested)) return false;
        try {
            if (!(frame.victim.level() instanceof net.minecraft.server.level.ServerLevel level)
                    || !level.getServer().isSameThread()
                    || frame.executor.isRemoved() || !frame.executor.isAlive()) return false;
            // Revalidate task identity (including exact actors, level, source,
            // animation and not-finished) at the point of possible intervention.
            return ExecutionTaskState.confirmedDamageTask(frame.executor, frame.victim, frame.source) == frame.task;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution native defense authorization", failure);
            return false;
        }
    }

    /**
     * Optional external-mod observation. A return-site ordinal is evidence,
     * never a permission to bypass damage rejection. Its semantic meaning
     * must be established using the exact observed version's bytecode.
     */
    public static void nativeReturnSite(Entity target, DamageSource source,
                                        String boundary, int site, boolean accepted) {
        if (!ExecutionDiagnostics.enabled()) return;
        Frame frame = matching(target, source);
        if (frame == null || frame.nativeDepth != 1 || frame.nativeCalls != 1 || frame.ambiguous) return;
        HookGuard.run("execution native return-site observation", () ->
                LOGGER.info("EFPI EXEC NATIVE RETURN task={} target={} targetId={} tick={} phase={} boundary={} site={} accepted={}",
                        System.identityHashCode(frame.task), frame.victim.getType(), frame.victim.getId(),
                        frame.victim.tickCount, frame.phase, boundary, site, accepted));
    }

    /** Diagnostic evidence only, restricted to the same native strike. */
    static void nativeDefenseDecision(Entity target, DamageSource source, String adapter,
            ExecutionDefenseAuthorization.Defense defense, String result) {
        if (!ExecutionDiagnostics.enabled()) return;
        Frame frame = matching(target, source);
        if (frame == null || frame.nativeDepth != 1) return;
        HookGuard.run("execution defense adapter observation", () ->
                LOGGER.info("EFPI EXEC NATIVE DEFENSE task={} target={} targetId={} tick={} phase={} adapter={} defense={} result={}",
                        System.identityHashCode(frame.task), frame.victim.getType(), frame.victim.getId(),
                        frame.victim.tickCount, frame.phase, adapter, defense, result));
    }

    public static void incoming(Entity target, DamageSource source) {
        Frame frame = matching(target, source);
        if (frame != null) frame.incoming++;
    }

    public static void incomingEnd(Entity target, DamageSource source, boolean canceled) {
        Frame frame = matching(target, source);
        if (frame != null) frame.incomingCanceled |= canceled;
    }

    /** Event amount is diagnostic, never the authoritative HP delta. */
    public static void damageEvent(Entity target, DamageSource source, float amount, boolean canceled) {
        Frame frame = matching(target, source);
        if (frame != null) {
            frame.eventAmount = amount;
            frame.damageCanceled |= canceled;
        }
    }

    public static void committed(Entity target, DamageSource source, float loss) {
        Frame frame = matching(target, source);
        if (frame != null && Float.isFinite(loss) && loss > 0) frame.committedLoss += loss;
    }

    private static void report(Frame f, AttackResult result, boolean returned) {
        float hpAfter = f.victim.getHealth();
        float absorptionAfter = f.victim.getAbsorptionAmount();
        var outcome = ExecutionDamagePolicy.classify(f.nativeCalls, f.nativeAccepted, f.incoming,
                f.incomingCanceled, f.damageCanceled, f.committedLoss, f.before - hpAfter,
                f.absorptionBefore - absorptionAfter, f.ambiguous || !returned);
        LOGGER.info("EFPI EXEC DAMAGE task={} executor={} target={} targetId={} tick={} animation={} phase={} final={} nativeCalls={} nativeAccepted={} requested={} incoming={} incomingCanceled={} damageCanceled={} eventAmount={} committedLoss={} hpBefore={} hpAfter={} absorptionBefore={} absorptionAfter={} result={} outcome={}",
                System.identityHashCode(f.task), f.executor.getId(), f.victim.getType(), f.victim.getId(),
                f.victim.tickCount, f.source.getAnimation().registryName(), f.phase, f.finished,
                f.nativeCalls, f.nativeAccepted, f.requested, f.incoming, f.incomingCanceled,
                f.damageCanceled, f.eventAmount, f.committedLoss, f.before, hpAfter, f.absorptionBefore,
                absorptionAfter, result == null ? "none" : result.resultType, outcome);
    }

    private ExecutionDamageTracker() {}
}
