package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class PatchInitializationTest {
    @Test void joinFlagDoesNotMeanCompletion() {
        var p = new PatchInitialization();
        p.construct(() -> assertFalse(p.ready()));
        assertEquals(PatchInitialization.State.CONSTRUCTED, p.state());
        p.join(() -> assertFalse(p.ready()));
        assertTrue(p.ready());
    }
    @Test void partialJoinFailureIsPermanentAndNotRetried() {
        var p = new PatchInitialization();
        p.construct(() -> {});
        var failure = new IllegalStateException();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> p.join(() -> { throw failure; })));
        assertTrue(p.failed());
        p.join(() -> fail("must not retry partial join"));
        p.construct(() -> fail("must not retry construction"));
        assertFalse(p.ready());
    }
    @Test void constructionFailureBlocksJoin() {
        var p = new PatchInitialization();
        assertThrows(IllegalStateException.class, () -> p.construct(() -> { throw new IllegalStateException(); }));
        p.join(() -> fail("must not join a partial construction"));
        assertTrue(p.failed());
    }
    @Test void successfulConstructionOnlyOnceAndNativeRepeatJoinPreserved() {
        var p = new PatchInitialization();
        AtomicInteger count = new AtomicInteger();
        p.construct(count::incrementAndGet);
        p.construct(() -> fail("must not reconstruct"));
        p.join(count::incrementAndGet);
        p.join(count::incrementAndGet);
        assertEquals(3, count.get());
        assertTrue(p.ready());
    }
}
