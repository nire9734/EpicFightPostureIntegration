package dev.nire9734.epicfightposture;

/**
 * Loader-specific operations used by {@link PostureEngine}. Each loader
 * implements this once with its own Minecraft, Epic Fight and Combat Evolution
 * APIs; the engine owns every state transition and timing rule.
 *
 * @param <E> the loader's living entity type
 */
public interface PostureHost<E> {
    /** True only on the logical server. */
    boolean isServerEntity(E entity);

    boolean isAlive(E entity);

    float health(E entity);

    int tickCount(E entity);

    int entityId(E entity);

    boolean isBlacklisted(E entity);

    /** Loader-specific temporary rig revalidation may not end an already confirmed task. */
    default boolean retainConfirmedExecutionWhileExcluded(E entity) { return false; }

    /** Full Posture eligibility: not a player, alive, not blacklisted, supported patch. */
    boolean isEligible(E entity);

    /** Whether Combat Evolution is currently executing this entity. */
    boolean isExecuting(E entity);

    /** An actual, unfinished CE task owns this exact target. Not a UUID-only signal. */
    default boolean hasActiveExecutionTask(E entity) { return false; }

    /** True only if the observed native registry proves no entry for the target. */
    default boolean hasConfirmedAbsentExecutionTask(E entity) { return false; }

    /** Read-only evidence of an independent execution system; never adopts CE ownership. */
    default boolean hasIndependentExecutionPlayback(E entity) { return false; }

    /** Playback progress for a verified independent victim animation, for render-grant retention. */
    default NeutralizeWatchdog.Sample independentExecutionSample(E entity) {
        return hasIndependentExecutionPlayback(entity) ? NeutralizeWatchdog.Sample.unknown()
                : NeutralizeWatchdog.Sample.inactive();
    }

    /** Whether a CE victim animation is still playing after a confirmed execution task. */
    boolean isExecutionVictimAnimationActive(E entity);

    /** Confirmed executor/victim pair, with legacy victim-only fallback where unavailable. */
    default boolean isExecutionPlaybackActive(E entity) { return isExecutionVictimAnimationActive(entity); }

    /** Read-only diagnostics, not coverage counters. */
    default void traceExecutionPosture(E entity, String stage) {}
    default void clearExecutionPlayback(E entity) {}

    PostureInputs liveInputs(E entity);

    /** Effective health from the entity type's registered base attributes. */
    float innateEffectiveHealth(E entity);

    void stopUsingItem(E entity);

    /** Applies Epic Fight's NEUTRALIZE stun and reports whether it is now playing. */
    NeutralizeResult applyNeutralize(E entity);

    /** Whether the NEUTRALIZE animation is still the entity's current animation. */
    boolean isNeutralizeActive(E entity);

    /** Read-only break check for external execution arbitration; must not repair a patch. */
    default boolean isNeutralizeActiveForOwnership(E entity) { return isNeutralizeActive(entity); }

    /** Read-only playback sample for an EFPI-owned ordinary guard break. */
    default NeutralizeWatchdog.Sample neutralizeSample(E entity) {
        return isNeutralizeActive(entity) ? NeutralizeWatchdog.Sample.unknown()
                : NeutralizeWatchdog.Sample.inactive();
    }

    /** Read-only control sample; loaders must not install or repair a patch here. */
    default GuardBreakPlayback.Sample neutralizeControlSample(E entity) { return GuardBreakPlayback.Sample.inactive(); }

    /** Gameplay lifecycle, distinct from the diagnostic coverage callback. */
    default void guardBreakConfirmed(E entity, Object generation) {}

    /** Release only this generation, never a replacement execution or break. */
    default void guardBreakReleased(E entity, Object generation) {}

    /** Sends the entity's current snapshot to tracking clients if it changed. */
    void syncNow(E entity);

    /** Tells tracking clients that the entity no longer has Posture. */
    void syncRemove(E entity);

    void observeExecution(E entity, String stage);

    void observeGuardBreak(E entity, boolean active, String failureReason);

    /** Global server settings, read once per event. */
    PostureSettings settings();

    /** Direct-hit coefficient for this entity, including its config multiplier. */
    float attackCoefficient(E entity);

    /** Parry multiplier for this entity (an entity override replaces the global one). */
    float parryMultiplier(E entity);

    /** Outcome of a guard-break attempt; {@code failureReason} is "none" when active. */
    record NeutralizeResult(boolean active, String failureReason) {
        public static NeutralizeResult success() {
            return new NeutralizeResult(true, "none");
        }

        public static NeutralizeResult failure(String reason) {
            return new NeutralizeResult(false, reason == null ? "UNKNOWN" : reason);
        }
    }
}

