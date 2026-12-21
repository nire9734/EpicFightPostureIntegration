package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server-authoritative Posture flow shared by Forge and NeoForge: when Posture
 * is reduced, when a guard break is attempted, and how states move through
 * NORMAL, BROKEN, EXECUTING and RECOVERING. Each loader supplies a
 * {@link PostureHost} for its own APIs and keeps only the way it detects
 * damage (Forge observes the native health write and defers application;
 * NeoForge uses its post-damage event) before calling {@link #applyAttack}.
 *
 * Runs on the logical server thread only, like the entity tick it serves.
 *
 * @param <E> the loader's living entity type
 */
public final class PostureEngine<E> {
    private final PostureHost<E> host;
    private final Map<E, PostureRuntimeState> states = new WeakHashMap<>();

    public PostureEngine(PostureHost<E> host) {
        this.host = host;
    }

    /** Snapshot sent to clients. */
    public record SyncState(float current, float max, boolean broken) {
    }

    /** Operator command outcome; never reports success for an unconfirmed stun. */
    public enum DebugBreakResult {
        SUCCESS, NOT_ALIVE, UNSUPPORTED, EXECUTING, ALREADY_BROKEN, RECOVERING, BREAK_IN_PROGRESS, BREAK_REJECTED
    }

    /**
     * Deliberately exhaust Posture without a combat hit. The same native break
     * transaction used by attacks and parries sets zero, confirms NEUTRALIZE,
     * records resistance and handles rejected stuns. No HP or damage event.
     */
    public DebugBreakResult debugBreak(E entity) {
        if (entity == null || !host.isServerEntity(entity) || !canReceive(entity))
            return DebugBreakResult.NOT_ALIVE;
        if (isExecutionDamageProtected(entity) || host.isExecuting(entity)
                || host.isExecutionPlaybackActive(entity))
            return DebugBreakResult.EXECUTING;
        if (!host.isEligible(entity)) return DebugBreakResult.UNSUPPORTED;
        PostureRuntimeState existing = states.get(entity);
        if (existing != null && existing.breakInProgress) return DebugBreakResult.BREAK_IN_PROGRESS;
        if ((existing != null && existing.postureState == PostureState.BROKEN)
                || host.isNeutralizeActiveForOwnership(entity))
            return DebugBreakResult.ALREADY_BROKEN;
        if (existing != null && !existing.acceptsPostureDamage())
            return DebugBreakResult.RECOVERING;

        PostureRuntimeState state = state(entity);
        float previous = state.current;
        int previousDelay = state.regenDelay;
        boolean confirmed = breakPosture(entity, state, host.settings());
        // As with reduce(), do not retain a zero NORMAL bar if ownership
        // changed during stopUsingItem or the native stun callback.
        if (!confirmed && states.get(entity) == state && state.acceptsPostureDamage()) {
            state.current = previous;
            state.regenDelay = previousDelay;
        }
        host.syncNow(entity);
        return confirmed ? DebugBreakResult.SUCCESS : DebugBreakResult.BREAK_REJECTED;
    }

    // ---- damage ----------------------------------------------------------

    /**
     * Whether a pending hit on this entity can still reduce Posture. Creates
     * the state if needed, as a hit is about to be measured.
     */
    public boolean acceptsAttack(E entity) {
        return entity != null && host.isServerEntity(entity) && canReceive(entity)
                && !isExecutionDamageProtected(entity)
                && host.isEligible(entity) && state(entity).acceptsPostureDamage();
    }

    /** Damage protection is independent of ownership/confirmation and never allocates state. */
    public boolean isExecutionDamageProtected(E entity) {
        if (entity == null || !host.isServerEntity(entity)) return false;
        PostureRuntimeState state = states.get(entity);
        return (state != null && state.postureState == PostureState.EXECUTING)
                || host.hasActiveExecutionTask(entity)
                || host.hasIndependentExecutionPlayback(entity);
    }

    /** Direct-hit pressure from HP actually lost. */
    public void applyAttack(E entity, float healthBefore, float maxHealth, float actualLoss, float impact) {
        if (entity == null || !host.isServerEntity(entity) || !canReceive(entity)
                || isExecutionDamageProtected(entity) || !host.isEligible(entity)) {
            return;
        }
        float damage = PostureBalance.attackPostureDamage(
                host.liveInputs(entity).basePosture(), maxHealth, healthBefore, actualLoss, impact,
                host.attackCoefficient(entity));
        damagePosture(entity, damage, host.settings());
    }

    /** A successful parry against this attacker. */
    public void onParried(E attacker, boolean projectile) {
        onParriedAndReportBreak(attacker, projectile);
    }

    /** True only when this call newly confirmed its own native guard break. */
    public boolean onParriedAndReportBreak(E attacker, boolean projectile) {
        PostureSettings settings = host.settings();
        return applyDefense(attacker, GuardPosturePolicy.defenseMultiplier(
                1.0F, projectile, settings.projectileDefenseMultiplier()), settings);
    }

    /** A paid normal guard (or Impact Guard) against this attacker. */
    public void onGuarded(E attacker, boolean projectile) {
        PostureSettings settings = host.settings();
        if (!settings.guardPostureEnabled()) return;
        applyDefense(attacker, GuardPosturePolicy.defenseMultiplier(
                settings.guardPostureMultiplier(), projectile, settings.projectileDefenseMultiplier()), settings);
    }

    private boolean applyDefense(E attacker, float multiplier, PostureSettings settings) {
        if (!Float.isFinite(multiplier) || multiplier <= 0.0F) return false;
        if (attacker == null || !host.isServerEntity(attacker) || !canReceive(attacker)
                || isExecutionDamageProtected(attacker) || !host.isEligible(attacker)) {
            return false;
        }
        PostureRuntimeState state = state(attacker);
        if (!state.acceptsPostureDamage()) return false;

        // Type-level base attributes keep parry percentages stable across level
        // mods that rewrite a mob's attribute instances.
        float damage = PostureBalance.parryDamage(
                state.max,
                settings.parryBaseMaxFraction(),
                settings.parryBaseMinFraction(),
                host.innateEffectiveHealth(attacker),
                PostureTuning.EHP_REFERENCE_HEALTH,
                (float) PostureTuning.EHP_EXPONENT);
        damage *= host.parryMultiplier(attacker);
        damage = PostureBalance.guardDamage(damage, multiplier);
        return reduce(attacker, state, damage, settings);
    }

    private void damagePosture(E entity, float damage, PostureSettings settings) {
        if (!canReceive(entity) || !Float.isFinite(damage) || damage <= 0.0F
                || isExecutionDamageProtected(entity)) return;
        PostureRuntimeState state = state(entity);
        if (!state.acceptsPostureDamage()) return;
        reduce(entity, state, damage, settings);
    }

    private boolean reduce(E entity, PostureRuntimeState state, float damage, PostureSettings settings) {
        if (state.breakInProgress || isExecutionDamageProtected(entity) || !state.acceptsPostureDamage()) return false;
        float resistance = PostureBalance.breakResistanceMultiplier(
                state.completedBreaks, settings.breakResistanceStep(), settings.breakResistanceMax());
        float previous = state.current;
        int previousDelay = state.regenDelay;
        boolean broken = state.applyDamage(damage, resistance, settings.regenDelayTicks());
        if (!(state.current < previous)) return false;
        boolean confirmed = broken && breakPosture(entity, state, settings);
        // An external callback may start a task without confirming EFPI's own
        // state. Do not leave a zero NORMAL bar for a rejected pending break.
        if (broken && !confirmed && states.get(entity) == state
                && state.acceptsPostureDamage() && isExecutionDamageProtected(entity)) {
            state.current = previous;
            state.regenDelay = previousDelay;
        }
        host.syncNow(entity);
        return confirmed;
    }

    private boolean breakPosture(E entity, PostureRuntimeState state, PostureSettings settings) {
        if (state.breakInProgress || !canCommitBreak(entity, state)) return false;
        state.breakInProgress = true;
        try {
            return commitNativeBreak(entity, state, settings);
        } finally {
            state.breakInProgress = false;
        }
    }

    private boolean commitNativeBreak(E entity, PostureRuntimeState state, PostureSettings settings) {
        host.traceExecutionPosture(entity, "GUARD_BREAK_ATTEMPT");
        state.prepareBreak(settings.regenDelayTicks());
        host.stopUsingItem(entity);
        if (!canCommitBreak(entity, state)) return false;

        PostureHost.NeutralizeResult result = host.applyNeutralize(entity);
        if (!canCommitBreak(entity, state)) return false;
        boolean active = result != null && result.active();
        if (active) {
            // Combat Evolution checks the NEUTRALIZE animation identity.
            state.confirmBreak();
            host.guardBreakConfirmed(entity, state.neutralizeWatchdog);
        } else {
            // A rejected stun does not justify dropping Posture tracking.
            beginRecovery(entity, state);
        }
        host.observeGuardBreak(entity, active,
                active ? "none" : result == null ? "UNKNOWN" : result.failureReason());
        return active;
    }

    private boolean canCommitBreak(E entity, PostureRuntimeState state) {
        return canReceive(entity) && states.get(entity) == state
                && state.acceptsPostureDamage() && !isExecutionDamageProtected(entity);
    }

    /** Read-only revalidation, never adopts a native break or allocates state. */
    public boolean hasActiveConfirmedBreak(E entity) {
        if (entity == null || !host.isServerEntity(entity) || !canReceive(entity)
                || host.isBlacklisted(entity)) return false;
        PostureRuntimeState state = states.get(entity);
        return state != null && state.postureState == PostureState.BROKEN
                && !host.isExecuting(entity) && !host.hasActiveExecutionTask(entity)
                && !host.hasIndependentExecutionPlayback(entity)
                && host.isNeutralizeActive(entity);
    }

    /**
     * External execution arbitration: only a confirmed and still-active EFPI
     * break owns this window. Never allocate a state or use the HUD's broader
     * broken flag (which also covers executions).
     */
    public boolean ownsActiveGuardBreak(E entity) {
        if (entity == null || !host.isServerEntity(entity) || !canReceive(entity)) return false;
        PostureRuntimeState state = states.get(entity);
        return state != null && state.postureState == PostureState.BROKEN
                && !host.isBlacklisted(entity) && !host.isExecuting(entity)
                && !host.hasActiveExecutionTask(entity) && !host.hasIndependentExecutionPlayback(entity)
                && host.isNeutralizeActiveForOwnership(entity);
    }

    /** The opaque watchdog instance identifies this one confirmed break, not a HUD flag. */
    public boolean ownsGuardBreakGeneration(E entity, Object generation) {
        if (generation == null || entity == null || !host.isServerEntity(entity)
                || !canReceive(entity) || host.isBlacklisted(entity)) return false;
        PostureRuntimeState state = states.get(entity);
        return state != null && state.postureState == PostureState.BROKEN
                && state.neutralizeWatchdog == generation;
    }

    /** Strict read-only sample; never advances the existing watchdog. */
    public GuardBreakPlayback.Sample guardBreakControlSample(E entity, Object generation) {
        return ownsGuardBreakGeneration(entity, generation) && ownsActiveGuardBreak(entity)
                ? host.neutralizeControlSample(entity) : GuardBreakPlayback.Sample.inactive();
    }

    private void beginRecovery(E entity, PostureRuntimeState state) {
        Object generation = state.neutralizeWatchdog;
        state.beginRecovery(PostureTuning.BREAK_RECOVERY_TICKS);
        if (generation != null) host.guardBreakReleased(entity, generation);
    }

    // ---- executions ------------------------------------------------------

    /** An adopted CE task returned normally after both synchronous playback calls. */
    public void onExecutionConfirmed(E target) {
        if (target == null || !host.isServerEntity(target) || !canReceive(target)
                || !host.isEligible(target)) {
            return;
        }
        // An assassination can start before the target ever took Posture damage.
        PostureRuntimeState state = state(target);
        Object generation = state.neutralizeWatchdog;
        state.startExecution();
        if (generation != null) host.guardBreakReleased(target, generation);
        host.stopUsingItem(target);
        host.observeExecution(target, "STARTED");
        host.observeExecution(target, "CONFIRMED");
        host.syncNow(target);
    }

    // ---- tick ------------------------------------------------------------

    /**
     * Advances one server tick. Returns true while the entity still has a
     * Posture state, so the caller can run its periodic synchronization.
     */
    public boolean tick(E entity) {
        if (entity == null || !host.isServerEntity(entity)) return false;
        PostureRuntimeState state = states.get(entity);
        if (!canReceive(entity)) {
            // Retain only an EFPI-confirmed execution for death rendering.
            // A CE UUID by itself cannot establish ownership, even at death.
            if (state != null && (state.postureState != PostureState.EXECUTING
                    || !host.isExecuting(entity) || (host.isBlacklisted(entity)
                            && !keepExcludedExecution(entity, state)))) {
                forget(entity, true);
            }
            return false;
        }

        if (state == null) return false;
        if (host.isBlacklisted(entity)) {
            if (keepExcludedExecution(entity, state)) {
                tickLocked(entity, state);
                return true;
            }
            forget(entity, true);
            return false;
        }

        // Spread attribute reads over ten ticks; recalculation only on changed inputs.
        if (Math.floorMod(host.tickCount(entity) + host.entityId(entity),
                PostureTuning.MAX_POSTURE_REFRESH_INTERVAL_TICKS) == 0) {
            state.refreshMaximum(host.liveInputs(entity));
        }

        switch (state.postureState) {
            case BROKEN, EXECUTING -> tickLocked(entity, state);
            case RECOVERING -> {
                if (state.advanceRecovery(PostureTuning.BREAK_RECOVERY_TICKS)) host.syncNow(entity);
            }
            case NORMAL -> {
                state.advanceRegeneration(host.settings().regenFractionPerSecond());
                if (state.isDisposable()) {
                    // Send the final full snapshot, then stop ticking. The client keeps
                    // the full bar; the next hit recreates an identical fresh state.
                    host.syncNow(entity);
                    states.remove(entity);
                    return false;
                }
            }
        }
        return true;
    }

    private boolean keepExcludedExecution(E entity, PostureRuntimeState state) {
        return state != null && state.postureState == PostureState.EXECUTING
                && host.retainConfirmedExecutionWhileExcluded(entity);
    }

    private void tickLocked(E entity, PostureRuntimeState state) {
        if (state.postureState == PostureState.EXECUTING) {
            // UUID is a continuation signal only, never a start confirmation.
            boolean playbackActive = host.isExecutionPlaybackActive(entity);
            boolean nativeSignal = host.isExecuting(entity);
            if (host.hasActiveExecutionTask(entity)
                    || (nativeSignal && !host.hasConfirmedAbsentExecutionTask(entity))) {
                state.postExecutionAnimationWaitTicks = 0;
                state.current = 0.0F;
                return;
            }
            // A UUID without a registry entry is not proof of a live task.
            // Keep a bounded grace for playback or a stale native flag, without
            // mutating the native task map, animation or UUID.
            if (playbackActive || nativeSignal) {
                if (state.postExecutionAnimationWaitTicks == 0)
                    host.traceExecutionPosture(entity, playbackActive
                            ? "POST_TASK_PLAYBACK_WAIT" : "STALE_EXECUTION_SIGNAL_WAIT");
                // CE can release its task before the nonlethal victim clip ends.
                // A stalled or looping add-on animation must not lock Posture forever.
                // Count only consecutive server ticks after the task has ended.
                if (++state.postExecutionAnimationWaitTicks
                        < PostureTuning.MAX_POST_EXECUTION_ANIMATION_WAIT_TICKS) return;
                host.observeExecution(entity, playbackActive ? "VICTIM_ANIMATION_TIMEOUT" : "STALE_EXECUTION_SIGNAL_TIMEOUT");
            }
            host.traceExecutionPosture(entity, playbackActive ? "PLAYBACK_TIMEOUT_RECOVERY"
                    : nativeSignal ? "STALE_EXECUTION_SIGNAL_RECOVERY" : "PLAYBACK_ENDED_RECOVERY");
            host.clearExecutionPlayback(entity);
            beginRecovery(entity, state);
            host.syncNow(entity);
            return;
        }

        // A real CE task may be active even when start confirmation was lost.
        // Retain the existing break/render grant without adopting that task.
        if (host.hasActiveExecutionTask(entity)) return;

        // A verified independent execution may take over the existing native
        // neutralize clip. Retain only the already-owned render grant; do not
        // pretend that an external execution is an adopted CE task.
        if (host.hasIndependentExecutionPlayback(entity)) {
            if (state.independentExecutionWatchdog == null) {
                state.independentExecutionWatchdog = new NeutralizeWatchdog();
                host.traceExecutionPosture(entity, "INDEPENDENT_RENDER_GRANT_RETAINED");
            }
            var external = state.independentExecutionWatchdog.tick(host.independentExecutionSample(entity));
            if (external == NeutralizeWatchdog.Outcome.WAIT) return;
            host.traceExecutionPosture(entity, "INDEPENDENT_RENDER_GRANT_" + external.name());
            beginRecovery(entity, state);
            host.syncNow(entity);
            return;
        }
        if (state.independentExecutionWatchdog != null) {
            host.traceExecutionPosture(entity, "INDEPENDENT_RENDER_GRANT_ENDED");
            beginRecovery(entity, state);
            host.syncNow(entity);
            return;
        }

        // A confirmed execution changes state synchronously, before this
        // ordinary-break watchdog can act. Never infer adoption from UUID alone.
        if (state.neutralizeWatchdog == null) state.neutralizeWatchdog = new NeutralizeWatchdog();
        NeutralizeWatchdog.Outcome outcome = state.neutralizeWatchdog.tick(host.neutralizeSample(entity));
        if (outcome == NeutralizeWatchdog.Outcome.WAIT) {
            if (state.brokenTicks < Integer.MAX_VALUE) state.brokenTicks++;
            return;
        }
        host.traceExecutionPosture(entity, "GUARD_BREAK_PLAYBACK_" + outcome.name());
        if (outcome != NeutralizeWatchdog.Outcome.ENDED) {
            host.observeExecution(entity, "BROKEN_" + outcome.name());
        }
        beginRecovery(entity, state);
        host.syncNow(entity);
    }

    // ---- synchronization -------------------------------------------------

    /**
     * Snapshot for clients. With {@code includePristine}, an eligible entity
     * without a state reports a full bar without allocating a ticking state.
     * An existing state is reported even during death, so a viewer that starts
     * tracking mid-execution still sees it.
     */
    public SyncState snapshot(E entity, boolean includePristine) {
        if (entity == null || !host.isServerEntity(entity)) return null;
        PostureRuntimeState state = states.get(entity);
        if (host.isBlacklisted(entity) && !keepExcludedExecution(entity, state)) return null;
        if (state != null) {
            if (!canReceive(entity) && state.postureState != PostureState.EXECUTING) return null;
            return new SyncState(state.current, state.max, state.isBrokenForHud());
        }
        if (!includePristine || !canReceive(entity) || !host.isEligible(entity)) return null;
        float max = host.liveInputs(entity).maximumPosture();
        return new SyncState(max, max, false);
    }

    /** Drops the entity's state, optionally telling tracking clients. */
    public void forget(E entity, boolean notifyClients) {
        if (entity == null) return;
        PostureRuntimeState removed = states.remove(entity);
        if (removed != null && removed.neutralizeWatchdog != null)
            host.guardBreakReleased(entity, removed.neutralizeWatchdog);
        if (removed != null && removed.postureState == PostureState.EXECUTING)
            host.traceExecutionPosture(entity, "EXECUTION_STATE_FORGOTTEN");
        host.clearExecutionPlayback(entity);
        if (removed != null && notifyClients && host.isServerEntity(entity)) {
            host.syncRemove(entity);
        }
    }

    boolean hasState(E entity) {
        return states.containsKey(entity);
    }

    PostureRuntimeState stateForTests(E entity) {
        return states.get(entity);
    }

    private PostureRuntimeState state(E entity) {
        PostureRuntimeState existing = states.get(entity);
        if (existing != null) return existing;
        PostureRuntimeState created = new PostureRuntimeState(host.liveInputs(entity));
        states.put(entity, created);
        return created;
    }

    private boolean canReceive(E entity) {
        return PostureDeathSafety.canReceivePosture(host.isAlive(entity), host.health(entity));
    }
}

