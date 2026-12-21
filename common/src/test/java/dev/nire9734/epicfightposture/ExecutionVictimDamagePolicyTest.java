package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionVictimDamagePolicyTest {
    private final Object victim = new Object(), executor = new Object(), other = new Object();

    @Test void knownAttackerWinsOverProjectileOwner() {
        assertSame(other, ExecutionVictimDamagePolicy.attacker(other, () -> {
            fail("must not look up owner when source already names a living actor");
            return victim;
        }));
        assertSame(victim, ExecutionVictimDamagePolicy.attacker(null, () -> victim));
        assertNull(ExecutionVictimDamagePolicy.attacker(null, () -> null));
    }

    @Test void victimDamageBlockedToExecutorAndThirdParty() {
        assertTrue(ExecutionVictimDamagePolicy.suppress(executor, victim, true, e -> e == victim, () -> false));
        assertTrue(ExecutionVictimDamagePolicy.suppress(other, victim, true, e -> e == victim, () -> false));
    }

    @Test void confirmedExecutionDamageAndSelfDamageRemainNative() {
        assertFalse(ExecutionVictimDamagePolicy.suppress(executor, victim, true, e -> e == victim, () -> true));
        assertFalse(ExecutionVictimDamagePolicy.suppress(victim, victim, true, e -> e == victim, () -> false));
    }

    @Test void unrelatedMissingOrDifferentLevelSourceNotBlocked() {
        assertFalse(ExecutionVictimDamagePolicy.suppress(executor, other, true, e -> e == victim, () -> false));
        assertFalse(ExecutionVictimDamagePolicy.suppress(executor, null, true, e -> e == victim, () -> false));
        assertFalse(ExecutionVictimDamagePolicy.suppress(executor, victim, false, e -> e == victim, () -> false));
    }

    @Test void ordinaryDamageDoesNotProbeExecutionTag() {
        assertFalse(ExecutionVictimDamagePolicy.suppress(executor, other, true, e -> false, () -> {
            fail("unprotected actor must not query CE tags");
            return false;
        }));
    }
}
