package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static dev.nire9734.epicfightposture.ExecutionDamagePolicy.Outcome.*;

class ExecutionDamagePolicyTest {
    @Test void provenHpCommit() {
        assertEquals(HP_APPLIED, ExecutionDamagePolicy.classify(1, true, 1, false, false, 8, 8, 0, false));
    }
    @Test void priorToIncomingEvent() {
        assertEquals(PRE_EVENT_REJECTED, ExecutionDamagePolicy.classify(1, false, 0, false, false, 0, 0, 0, false));
    }
    @Test void incomingCancellationIsObservationNotAuthorization() {
        assertEquals(INCOMING_CANCEL_OBSERVED, ExecutionDamagePolicy.classify(1, false, 1, true, false, 0, 0, 0, false));
    }
    @Test void lateCancellation() {
        assertEquals(DAMAGE_CANCEL_OBSERVED, ExecutionDamagePolicy.classify(1, false, 1, false, true, 0, 0, 0, false));
    }
    @Test void downstreamNativeRejection() {
        assertEquals(NATIVE_REJECTED, ExecutionDamagePolicy.classify(1, false, 1, false, false, 0, 0, 0, false));
    }
    @Test void missingNativeHookCannotProveRejection() {
        assertEquals(NO_NATIVE_CALL_OBSERVED, ExecutionDamagePolicy.classify(0, false, 0, false, false, 0, 0, 0, false));
    }
    @Test void absorptionIsNotGuard() {
        assertEquals(ABSORBED_OR_NO_NET_LOSS, ExecutionDamagePolicy.classify(1, true, 1, false, false, 0, 0, 4, false));
    }
    @Test void hpDeltaAloneDoesNotProveAttribution() {
        assertEquals(UNRESOLVED, ExecutionDamagePolicy.classify(1, true, 1, false, false, 0, 4, 0, false));
    }
    @Test void acceptedWithoutCommitIsUnknown() {
        assertEquals(UNRESOLVED, ExecutionDamagePolicy.classify(1, true, 1, false, false, 0, 0, 0, false));
    }
    @Test void nestedOrRepeatedCallsAreAmbiguousEvenWithCommit() {
        assertEquals(AMBIGUOUS, ExecutionDamagePolicy.classify(1, true, 1, false, false, 8, 8, 0, true));
        assertEquals(AMBIGUOUS, ExecutionDamagePolicy.classify(2, true, 1, false, false, 8, 8, 0, false));
        assertEquals(AMBIGUOUS, ExecutionDamagePolicy.classify(1, true, 2, false, false, 8, 8, 0, false));
    }
}
