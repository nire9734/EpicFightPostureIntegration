package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static dev.nire9734.epicfightposture.ExecutionDefenseAuthorization.Defense.*;

class ExecutionDefenseAuthorizationTest {
    @Test void eligibleOnlyForAuditedDefenseKinds() {
        assertTrue(ExecutionDefenseAuthorization.eligible(ATTACK_COOLDOWN, false, 1, 1, false, 0, false, 8));
        assertTrue(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(null, false, 1, 1, false, 0, false, 8));
    }
    @Test void guardUsesSameStrictAuthorization() {
        assertTrue(ExecutionDefenseAuthorization.eligible(COMBAT_GUARD, false, 1, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_GUARD, true, 1, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_GUARD, false, 1, 2, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_GUARD, false, 1, 1, false, 1, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_GUARD, false, 1, 1, false, 0, true, 8));
    }
    @Test void requiresOneNonNestedNativeCall() {
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, true, 1, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 0, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 2, 1, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 0, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 2, false, 0, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 1, true, 0, false, 8));
    }
    @Test void neverOverridesEventsOrCommittedDamage() {
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 1, false, 1, false, 8));
        assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 1, false, 0, true, 8));
    }
    @Test void requiresPositiveFiniteDamage() {
        for (float amount : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertFalse(ExecutionDefenseAuthorization.eligible(COMBAT_PARRY, false, 1, 1, false, 0, false, amount));
        }
    }
}

