package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionVictimWindowTest {
    @Test void adoptedNativeTaskProtectsBeforePlaybackIsPublished() {
        var w = new ExecutionVictimWindow(10, 60);
        assertTrue(w.retain(10, true, false, true, false));
        assertTrue(w.retain(69, true, false, true, false));
    }

    @Test void trailingVictimOrExecutorPlaybackExtendsProtectionButNeverIndefinitely() {
        var w = new ExecutionVictimWindow(10, 60);
        assertTrue(w.retain(70, true, false, false, true));
        assertTrue(w.retain(169, true, false, false, true));
        assertFalse(w.retain(170, true, false, false, true));
        assertFalse(w.retain(171, true, false, true, true));
    }

    @Test void earlyTaskFinishUsesConsecutiveTailBound() {
        var w = new ExecutionVictimWindow(0, 200);
        assertTrue(w.retain(20, true, false, false, true));
        assertTrue(w.retain(119, true, false, false, true));
        assertFalse(w.retain(120, true, false, false, true));
    }

    @Test void noMatchingPlaybackAfterTaskEndsReleasesImmediatelyAndCannotRearm() {
        var w = new ExecutionVictimWindow(0, 60);
        assertTrue(w.retain(10, true, false, true, true));
        assertFalse(w.retain(11, true, false, false, false));
        assertFalse(w.retain(12, true, false, false, true));
    }

    @Test void invalidPairReplacementOrClockRewindReleasesWithoutRearming() {
        var invalid = new ExecutionVictimWindow(10, 60);
        assertFalse(invalid.retain(11, false, false, true, true));
        assertFalse(invalid.retain(12, true, false, true, true));
        var replaced = new ExecutionVictimWindow(10, 60);
        assertFalse(replaced.retain(11, true, true, true, true));
        assertFalse(replaced.retain(12, true, false, true, true));
        var rewind = new ExecutionVictimWindow(10, 60);
        assertFalse(rewind.retain(9, true, false, true, true));
    }

    @Test void stalledNativeTaskAlsoHasAbsoluteDeadline() {
        var w = new ExecutionVictimWindow(0, 10);
        assertTrue(w.retain(109, true, false, true, true));
        assertFalse(w.retain(110, true, false, true, true));
    }
}
