package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;

/** False is a bypass of an already true, audited defense predicate, never a hit replay. */
final class ExecutionNativeDefenseDecision {
    enum Result { NATIVE_FALSE, NOT_AUTHORIZED, INCOMPATIBLE, UNPROVEN_ORIGIN, BYPASSED, PROBE_FAILED }

    static Result decide(boolean nativeResult, BooleanSupplier authorized,
                         BooleanSupplier compatible, BooleanSupplier directOrigin) {
        if (!nativeResult) return Result.NATIVE_FALSE;
        try {
            if (!authorized.getAsBoolean()) return Result.NOT_AUTHORIZED;
            if (!compatible.getAsBoolean()) return Result.INCOMPATIBLE;
            if (!directOrigin.getAsBoolean()) return Result.UNPROVEN_ORIGIN;
            return Result.BYPASSED;
        } catch (RuntimeException | LinkageError failure) {
            return Result.PROBE_FAILED;
        }
    }

    static boolean preserve(Result result) {
        return result != Result.NATIVE_FALSE && result != Result.BYPASSED;
    }

    private ExecutionNativeDefenseDecision() {}
}
