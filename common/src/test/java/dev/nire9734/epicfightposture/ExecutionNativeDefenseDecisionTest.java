package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.ExecutionNativeDefenseDecision.Result.*;

class ExecutionNativeDefenseDecisionTest {
    @Test void nativeFalseDoesNotProbe() {
        assertEquals(NATIVE_FALSE, ExecutionNativeDefenseDecision.decide(false,
                () -> { throw new AssertionError(); }, () -> true, () -> true));
        assertFalse(ExecutionNativeDefenseDecision.preserve(NATIVE_FALSE));
    }
    @Test void preservesUnlessAllProofsSucceed() {
        assertEquals(NOT_AUTHORIZED, ExecutionNativeDefenseDecision.decide(true, () -> false, () -> true, () -> true));
        assertEquals(INCOMPATIBLE, ExecutionNativeDefenseDecision.decide(true, () -> true, () -> false, () -> true));
        assertEquals(UNPROVEN_ORIGIN, ExecutionNativeDefenseDecision.decide(true, () -> true, () -> true, () -> false));
        assertEquals(BYPASSED, ExecutionNativeDefenseDecision.decide(true, () -> true, () -> true, () -> true));
        assertFalse(ExecutionNativeDefenseDecision.preserve(BYPASSED));
        for (var r : new ExecutionNativeDefenseDecision.Result[]{NOT_AUTHORIZED, INCOMPATIBLE, UNPROVEN_ORIGIN, PROBE_FAILED})
            assertTrue(ExecutionNativeDefenseDecision.preserve(r));
    }
    @Test void faultPreservesNativeResult() {
        assertEquals(PROBE_FAILED, ExecutionNativeDefenseDecision.decide(true, () -> true,
                () -> { throw new IllegalStateException(); }, () -> true));
        assertEquals(PROBE_FAILED, ExecutionNativeDefenseDecision.decide(true, () -> true,
                () -> true, () -> { throw new NoClassDefFoundError(); }));
    }
}
