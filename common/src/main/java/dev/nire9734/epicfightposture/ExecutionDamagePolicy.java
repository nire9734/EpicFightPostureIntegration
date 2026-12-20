package dev.nire9734.epicfightposture;

/** Diagnostic classification only; no outcome authorizes damage replay or cancellation. */
final class ExecutionDamagePolicy {
    enum Outcome {
        HP_APPLIED, ABSORBED_OR_NO_NET_LOSS, PRE_EVENT_REJECTED,
        INCOMING_CANCEL_OBSERVED, DAMAGE_CANCEL_OBSERVED,
        NATIVE_REJECTED, NO_NATIVE_CALL_OBSERVED, UNRESOLVED, AMBIGUOUS
    }

    static Outcome classify(int nativeCalls, boolean nativeAccepted, int incoming,
            boolean incomingCanceled, boolean damageCanceled, float committedLoss,
            float netLoss, float absorbed, boolean ambiguous) {
        if (ambiguous || nativeCalls > 1 || incoming > 1) return Outcome.AMBIGUOUS;
        if (committedLoss > 0) return Outcome.HP_APPLIED;
        // A before/after delta is not proof of attribution, especially with nested effects.
        if (netLoss > 0) return Outcome.UNRESOLVED;
        if (incomingCanceled) return Outcome.INCOMING_CANCEL_OBSERVED;
        if (damageCanceled) return Outcome.DAMAGE_CANCEL_OBSERVED;
        if (nativeCalls == 0) return Outcome.NO_NATIVE_CALL_OBSERVED;
        if (!nativeAccepted) return incoming == 0
                ? Outcome.PRE_EVENT_REJECTED : Outcome.NATIVE_REJECTED;
        return absorbed > 0 ? Outcome.ABSORBED_OR_NO_NET_LOSS : Outcome.UNRESOLVED;
    }

    private ExecutionDamagePolicy() {}
}
