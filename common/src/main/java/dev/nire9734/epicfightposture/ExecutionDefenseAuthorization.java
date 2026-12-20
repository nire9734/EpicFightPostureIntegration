package dev.nire9734.epicfightposture;

/**
 * Portable, conservative pre-event policy for native defense adapters.
 * The tracker supplies actor, source, server and live-task identity proof.
 * This policy does not perform any damage or change any entity state.
 */
public final class ExecutionDefenseAuthorization {
    public enum Defense {
        ATTACK_COOLDOWN, COMBAT_PARRY, COMBAT_GUARD
    }

    static boolean eligible(Defense defense, boolean nested, int nativeDepth,
            int nativeCalls, boolean ambiguous, int incoming,
            boolean damageObserved, float requested) {
        return defense != null && !nested && nativeDepth == 1 && nativeCalls == 1
                && !ambiguous && incoming == 0 && !damageObserved
                && Float.isFinite(requested) && requested > 0;
    }

    private ExecutionDefenseAuthorization() {}
}

