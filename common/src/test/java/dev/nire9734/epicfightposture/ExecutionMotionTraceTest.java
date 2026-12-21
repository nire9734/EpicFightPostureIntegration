package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionMotionTraceTest {
    @Test void duplicateAndBackwardTicksDoNotConsumeBudget() {
        var budget = new ExecutionMotionTrace.Budget();
        assertTrue(budget.take(15));
        assertFalse(budget.take(15));
        assertFalse(budget.take(14));
        assertTrue(budget.take(16));
        assertEquals(2, budget.count());
    }

    @Test void longTaskIsBoundedAndNewTaskStartsFresh() {
        var budget = new ExecutionMotionTrace.Budget();
        for (int i = 0; i < ExecutionMotionTrace.MAX_TICK_SAMPLES; i++)
            assertTrue(budget.take(i));
        assertFalse(budget.take(1000));
        assertEquals(ExecutionMotionTrace.MAX_TICK_SAMPLES, budget.count());
        assertTrue(new ExecutionMotionTrace.Budget().take(1000));
    }
}
