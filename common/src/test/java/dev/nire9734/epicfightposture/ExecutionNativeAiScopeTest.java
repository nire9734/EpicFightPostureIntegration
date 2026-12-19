package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionNativeAiScopeTest {
    @Test void nestedUnprotectedAiDoesNotInheritVictim() {
        var scope = new ExecutionNativeAiScope<Object>();
        Object victim = new Object();
        assertNull(scope.owner());
        scope.run(victim, () -> {
            assertSame(victim, scope.owner());
            scope.run(null, () -> assertNull(scope.owner()));
            assertSame(victim, scope.owner());
        });
        assertNull(scope.owner());
    }

    @Test void exceptionRestoresParentAndDoesNotLeakToAnimationCallbacks() {
        var scope = new ExecutionNativeAiScope<Object>();
        Object victim = new Object(), nested = new Object();
        scope.run(victim, () -> {
            assertThrows(IllegalStateException.class, () -> scope.run(nested, () -> {
                assertSame(nested, scope.owner());
                throw new IllegalStateException("native goal failed");
            }));
            assertSame(victim, scope.owner());
        });
        assertNull(scope.owner());
    }
}
