package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionEffectTraceTest {
    @Test void samplesByKeyAndTickAndDeduplicatesOrigin() {
        var t = new ExecutionEffectTrace("12");
        assertEquals("12", t.task());
        assertTrue(t.sample("particle/a", 10));
        assertFalse(t.sample("particle/a", 10));
        assertTrue(t.sample("sound/a", 10));
        assertTrue(t.sample("particle/a", 11));
        assertTrue(t.report("particle/a|entity#attack"));
        assertFalse(t.report("particle/a|entity#attack"));
        assertTrue(t.report("particle/a|entity#other"));
        assertFalse(t.limitNotice());
    }

    @Test void sampleAndLineLimitsAreIndependentAndBounded() {
        var samples = new ExecutionEffectTrace("1");
        for (int i = 0; i < ExecutionEffectTrace.MAX_SAMPLES; i++) assertTrue(samples.sample("same", i));
        assertFalse(samples.sample("another", 900));
        assertTrue(samples.limitNotice());
        assertFalse(samples.limitNotice());
        var lines = new ExecutionEffectTrace("2");
        for (int i = 0; i < ExecutionEffectTrace.MAX_LINES; i++) assertTrue(lines.report("line" + i));
        assertFalse(lines.sample("any", 10));
        assertFalse(lines.report("additional"));
        assertTrue(lines.limitNotice());
        assertFalse(lines.limitNotice());
    }

    @Test void clientGrantRefreshRetainsBudgetButReleaseAndReplacementDoNot() {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        ClientExecutionProtection.clear();
        try {
            ClientExecutionProtection.receive(42, first, true);
            var a = ClientExecutionProtection.effectTrace(42, first);
            assertNotNull(a);
            ClientExecutionProtection.receive(42, first, true);
            assertSame(a, ClientExecutionProtection.effectTrace(42, first));
            ClientExecutionProtection.markReported(42, first, 32);
            assertSame(a, ClientExecutionProtection.effectTrace(42, first));
            ClientExecutionProtection.receive(42, first, false);
            assertNull(ClientExecutionProtection.effectTrace(42, first));
            ClientExecutionProtection.receive(42, first, true);
            assertNotSame(a, ClientExecutionProtection.effectTrace(42, first));
            ClientExecutionProtection.receive(42, second, true);
            assertNull(ClientExecutionProtection.effectTrace(42, first));
            assertNotNull(ClientExecutionProtection.effectTrace(42, second));
        } finally {
            ClientExecutionProtection.clear();
        }
    }
}
