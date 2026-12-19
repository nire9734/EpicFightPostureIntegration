package dev.nire9734.epicfightposture;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResurrectionExecutionArbitrationTest {
    @AfterEach
    void reset() { HookGuard.resetForTests(); }

    @Test void absentAddonDoesNotEvaluateOwnershipOrCancel() {
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean evaluated = new AtomicBoolean();
        ResurrectionExecutionArbitration.intercept(() -> false,
                () -> { evaluated.set(true); return true; },
                () -> cancelled.set(true));
        assertFalse(evaluated.get());
        assertFalse(cancelled.get());
    }

    @Test void cancelsOnlyPositiveArbitration() {
        AtomicBoolean cancelled = new AtomicBoolean();
        ResurrectionExecutionArbitration.intercept(() -> true, () -> false, () -> cancelled.set(true));
        assertFalse(cancelled.get());
        ResurrectionExecutionArbitration.intercept(() -> true, () -> true, () -> cancelled.set(true));
        assertTrue(cancelled.get());
    }

    @Test void failingOwnershipProbeLeavesNativeExecutionUntouched() {
        AtomicBoolean cancelled = new AtomicBoolean();
        ResurrectionExecutionArbitration.intercept(() -> true,
                () -> { throw new NoSuchMethodError("optional API changed"); },
                () -> cancelled.set(true));
        assertFalse(cancelled.get());
    }
}
