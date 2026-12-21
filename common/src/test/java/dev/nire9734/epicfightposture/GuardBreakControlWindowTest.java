package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuardBreakControlWindowTest {
    private final Object player = new Object(), clip = new Object();
    private GuardBreakPlayback.Sample sample(long epoch, boolean link, float elapsed) {
        return new GuardBreakPlayback.Sample(player, epoch, clip, link, true, elapsed, 2F, false);
    }

    @Test void linkToRealClipAndSameTickQueriesAreAllowed() {
        var w = new GuardBreakControlWindow(100);
        assertTrue(w.retain(100, true, sample(10, true, 0)));
        assertTrue(w.retain(101, true, sample(10, true, .05F)));
        assertTrue(w.retain(102, true, sample(11, false, 0)));
        assertTrue(w.retain(102, true, sample(11, false, 0)));
        assertTrue(w.retain(103, true, sample(11, false, .05F)));
        assertFalse(w.retain(104, true, sample(12, true, 0)));
    }

    @Test void sameNameRestartCannotReviveLeaseEvenAtSameElapsedTime() {
        var w = new GuardBreakControlWindow(0);
        assertTrue(w.retain(1, true, sample(10, false, .4F)));
        assertFalse(w.retain(2, true, sample(11, false, .4F)));
        assertFalse(w.retain(3, true, sample(10, false, .5F)));
        var skipped = new GuardBreakControlWindow(0);
        assertTrue(skipped.retain(0, true, sample(10, true, 0)));
        assertFalse(skipped.retain(1, true, sample(12, false, 0)));
    }

    @Test void differentPlayerOrClipAndTimeRewindCannotRetainLease() {
        var other = new GuardBreakControlWindow(0);
        assertTrue(other.retain(0, true, sample(10, true, 0)));
        assertFalse(other.retain(1, true,
                new GuardBreakPlayback.Sample(player, 11, new Object(), false, true, 0, 2, false)));
        var replaced = new GuardBreakControlWindow(0);
        assertTrue(replaced.retain(0, true, sample(10, false, 0)));
        assertFalse(replaced.retain(1, true,
                new GuardBreakPlayback.Sample(new Object(), 10, clip, false, true, 0, 2, false)));
        var rewind = new GuardBreakControlWindow(0);
        assertTrue(rewind.retain(0, true, sample(10, false, .4F)));
        assertFalse(rewind.retain(1, true, sample(10, false, .1F)));
    }

    @Test void expiryAndOwnershipLossAreOneWayEvenDuringHandoff() {
        var w = new GuardBreakControlWindow(50);
        assertTrue(w.retain(50, true, sample(10, false, 0)));
        assertTrue(w.withinLifetime(649, true));
        assertFalse(w.withinLifetime(650, true));
        assertFalse(w.withinLifetime(51, true));
        var other = new GuardBreakControlWindow(0);
        assertFalse(other.withinLifetime(1, false));
        assertFalse(other.retain(2, true, sample(10, false, 0)));
    }

    @Test void unknownEndedAndRepeatingPlaybackDoNotAuthorizeControl() {
        assertFalse(new GuardBreakControlWindow(0).retain(0, true, null));
        assertFalse(new GuardBreakControlWindow(0).retain(0, true, GuardBreakPlayback.Sample.inactive()));
        assertFalse(new GuardBreakControlWindow(0).retain(0, true,
                new GuardBreakPlayback.Sample(player, 10, clip, false, true, .1F, 2F, true)));
        assertFalse(new GuardBreakControlWindow(0).retain(-1, true, sample(10, false, 0)));
    }

    @Test void arbitrationReadCannotRefreshEndOrReviveLease() {
        var w = new GuardBreakControlWindow(0);
        assertTrue(w.retain(0, true, sample(10, true, 0)));
        assertFalse(w.canRetain(1, true, sample(12, false, 0)));
        assertTrue(w.canRetain(1, true, sample(11, false, 0)));
        // A read of the promoted clip must not consume the native transition.
        assertTrue(w.retain(1, true, sample(11, false, 0)));
        assertFalse(w.canRetain(2, true, sample(12, false, 0)));
        assertTrue(w.canRetain(2, true, sample(11, false, .1F)));
        assertFalse(w.retain(2, true, sample(12, false, 0)));
        assertFalse(w.canRetain(3, true, sample(11, false, .2F)));
    }
}
