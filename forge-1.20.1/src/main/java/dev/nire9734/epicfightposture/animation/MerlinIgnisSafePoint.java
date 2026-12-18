package dev.nire9734.epicfightposture.animation;

/** Conservative, stateless admission for a manual preview, not posture eligibility. */
final class MerlinIgnisSafePoint {
    enum Result { READY, NOT_LIVING, INVALID_PHASE, PHASE_PENDING, NOT_IDLE, COMBO_ACTIVE, COMBO_UNKNOWN }

    /** Only the verified server empty sentinel with no queued action may be idle.
     * The sentinel may be ended or soft-paused; hard pause and unknown queue are rejected. */
    static boolean nativeIdle(boolean nativeServer, boolean emptyPlaying, boolean emptyReal,
                              Boolean queued, boolean hardPaused, boolean passive) {
        return nativeServer && emptyPlaying && emptyReal && Boolean.FALSE.equals(queued)
                && !hardPaused && passive;
    }

    static Result inspect(boolean living, int phase, float health, float maxHealth,
                          boolean idle, Boolean comboActive) {
        if (!living) return Result.NOT_LIVING;
        if (phase < 0 || phase > 2 || !Float.isFinite(health) || !Float.isFinite(maxHealth)
                || health <= 0F || maxHealth <= 0F || health > maxHealth) return Result.INVALID_PHASE;
        float fraction = health / maxHealth;
        // Deliberately conservative at the exact boundaries (Merlin uses strictly below).
        if ((phase < 1 && fraction <= .7F) || (phase < 2 && fraction <= .4F)) return Result.PHASE_PENDING;
        if (!idle) return Result.NOT_IDLE;
        if (comboActive == null) return Result.COMBO_UNKNOWN;
        return comboActive ? Result.COMBO_ACTIVE : Result.READY;
    }

    private MerlinIgnisSafePoint() {}
}
