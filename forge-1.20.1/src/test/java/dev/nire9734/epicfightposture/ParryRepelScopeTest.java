package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ParryRepelScopeTest {
    private final Object patch = new Object(), defender = new Object(), offender = new Object();
    private boolean check(boolean shortStun, boolean active) {
        return ParryRepelScope.suppressShort(patch, defender, offender, shortStun, () -> active);
    }

    @Test void exactReceiptRequiresSamePatchDefenderOffenderAndShortAndIsSingleUse() {
        assertFalse(check(true, true));
        ParryRepelScope.run(patch, defender, offender, () -> {
            assertFalse(ParryRepelScope.suppressShort(new Object(), defender, offender, true, () -> true));
            assertFalse(ParryRepelScope.suppressShort(patch, new Object(), offender, true, () -> true));
            assertFalse(ParryRepelScope.suppressShort(patch, defender, new Object(), true, () -> true));
            assertFalse(check(false, true));
            assertTrue(check(true, true));
            assertFalse(check(true, true));
        });
        assertFalse(check(true, true));
    }

    @Test void noReceiptOrLostNativeBreakFallsThrough() {
        ParryRepelScope.run(null, defender, offender, () -> assertFalse(check(true, true)));
        ParryRepelScope.run(patch, defender, offender, () -> {
            assertFalse(check(true, false));
            assertFalse(check(true, true));
        });
    }

    @Test void nestedUnownedAndOwnedRepelRestoreParentEvenAfterThrow() {
        AtomicInteger nativeCalls = new AtomicInteger();
        Object nestedPatch = new Object();
        ParryRepelScope.run(patch, defender, offender, () -> {
            nativeCalls.incrementAndGet();
            assertThrows(IllegalStateException.class, () -> ParryRepelScope.run(null, defender, offender, () -> {
                nativeCalls.incrementAndGet();
                assertFalse(check(true, true));
                throw new IllegalStateException();
            }));
            ParryRepelScope.run(nestedPatch, defender, offender, () -> {
                nativeCalls.incrementAndGet();
                assertFalse(check(true, true));
                assertTrue(ParryRepelScope.suppressShort(nestedPatch, defender, offender, true, () -> true));
            });
            assertTrue(check(true, true));
        });
        assertEquals(3, nativeCalls.get());
        assertFalse(check(true, true));
    }

    @Test void nativeExceptionNeverRetriesAndReceiptIsCleared() {
        AtomicInteger nativeCalls = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> ParryRepelScope.run(patch, defender, offender, () -> {
            nativeCalls.incrementAndGet();
            throw new IllegalStateException();
        }));
        assertEquals(1, nativeCalls.get());
        assertFalse(check(true, true));
    }

    @Test void failedRevalidationDoesNotSuppressAndDoesNotRetry() {
        AtomicInteger calls = new AtomicInteger();
        ParryRepelScope.run(patch, defender, offender, () -> {
            assertFalse(ParryRepelScope.suppressShort(patch, defender, offender, true, () -> {
                calls.incrementAndGet();
                throw new IllegalStateException();
            }));
            assertFalse(check(true, true));
        });
        assertEquals(1, calls.get());
    }
}
