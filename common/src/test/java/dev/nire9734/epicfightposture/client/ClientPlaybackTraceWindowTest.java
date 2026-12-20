package dev.nire9734.epicfightposture.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClientPlaybackTraceWindowTest {
    @Test void samplesOnceAndOnlyOneDrawPerSample() {
        var window = new ClientPlaybackTraceWindow();
        assertFalse(window.takeDraw());
        assertTrue(window.sample(10, 7));
        assertTrue(window.takeDraw());
        assertFalse(window.takeDraw());
        for (int i = 10; i < 15; i++) assertFalse(window.sample(i, 7));
        assertTrue(window.sample(15, 7));
        assertTrue(window.takeDraw());
    }

    @Test void recordsStateChangesAndClockResetWithoutDelay() {
        var window = new ClientPlaybackTraceWindow();
        assertTrue(window.sample(100, 7));
        assertTrue(window.sample(100, 3));
        assertFalse(window.sample(100, 3));
        assertTrue(window.sample(101, 0));
        assertTrue(window.sample(1, 0));
    }
}
