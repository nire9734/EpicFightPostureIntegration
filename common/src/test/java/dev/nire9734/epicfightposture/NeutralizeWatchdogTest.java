package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeutralizeWatchdogTest {
    private static NeutralizeWatchdog.Sample sample(String phase, float elapsed, boolean repeat) {
        return new NeutralizeWatchdog.Sample(true, false, phase, elapsed, 1000F, repeat);
    }

    @Test void progressingSlowOrLongClipIsNotCutOff() {
        var w = new NeutralizeWatchdog();
        for (int i = 0; i < 4000; i++) {
            assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("clip", i * 0.0001F, false)));
        }
        assertEquals(NeutralizeWatchdog.Outcome.ENDED, w.tick(NeutralizeWatchdog.Sample.inactive()));
    }

    @Test void shortPauseLinkAndReversedPlaybackRemainValid() {
        var w = new NeutralizeWatchdog();
        w.tick(sample("link", 0F, false));
        for (int i = 0; i < 80; i++) assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("link", 0F, false)));
        for (int i = 1000; i > 0; i--) assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("clip", i * 0.01F, false)));
        assertEquals(NeutralizeWatchdog.Outcome.ENDED, w.tick(new NeutralizeWatchdog.Sample(true, true, "clip", 0F, 1000F, false)));
    }

    @Test void stalledAndRestartedClipCannotKeepLock() {
        var w = new NeutralizeWatchdog();
        w.tick(sample("clip", 1F, false));
        w.tick(sample("clip", 0F, false));
        for (int i = 0; i < NeutralizeWatchdog.MAX_NO_PROGRESS_TICKS - 1; i++) {
            assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("clip", i % 2, false)));
        }
        assertEquals(NeutralizeWatchdog.Outcome.STALLED, w.tick(sample("clip", 1F, false)));
    }

    @Test void continuouslyAdvancingLoopHasSeparateBound() {
        var w = new NeutralizeWatchdog();
        for (int i = 0; i < NeutralizeWatchdog.MAX_ABNORMAL_TICKS - 1; i++) {
            assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("clip", i, true)));
        }
        assertEquals(NeutralizeWatchdog.Outcome.REPEATING, w.tick(sample("clip", 600, true)));
    }

    @Test void alternatingPhasesCannotKeepLock() {
        var w = new NeutralizeWatchdog();
        int count = NeutralizeWatchdog.NORMAL_PHASE_CHANGES + NeutralizeWatchdog.MAX_ABNORMAL_TICKS;
        for (int i = 0; i < count; i++) assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(sample("phase" + i % 2, 0F, false)));
        assertEquals(NeutralizeWatchdog.Outcome.PHASE_CHURN, w.tick(sample("other", 0F, false)));
    }

    @Test void abnormalMonotonicProgressIsBoundedInBothDirections() {
        for (float sign : new float[]{1F, -1F}) {
            var w = new NeutralizeWatchdog();
            NeutralizeWatchdog.Outcome result = NeutralizeWatchdog.Outcome.WAIT;
            for (int i = 0; i < 3600 && result == NeutralizeWatchdog.Outcome.WAIT; i++)
                result = w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", 0.5F + sign * i * .01F, 1F, false));
            assertEquals(NeutralizeWatchdog.Outcome.UNOBSERVABLE, result);
        }
    }

    @Test void expandingDurationCannotExtendDeadline() {
        var w = new NeutralizeWatchdog();
        w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", 0F, 1F, false));
        for (int i = 1; i <= 600; i++) {
            assertEquals(i == 600 ? NeutralizeWatchdog.Outcome.UNOBSERVABLE : NeutralizeWatchdog.Outcome.WAIT,
                    w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", i * .01F, 1F + i * .01F, false)));
        }
    }

    @Test void endpointJitterDoesNotRenewProgress() {
        var w = new NeutralizeWatchdog();
        w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", 1F, 1F, false));
        NeutralizeWatchdog.Outcome outcome = NeutralizeWatchdog.Outcome.WAIT;
        for (int i = 1; i <= 202 && outcome == NeutralizeWatchdog.Outcome.WAIT; i++) {
            outcome = w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", 1F + (i % 2 == 0 ? -1 : 1) * 0.000001F, 1F, false));
        }
        assertEquals(NeutralizeWatchdog.Outcome.STALLED, outcome);
    }

    @Test void ultraSlowInRangeProgressNearEndpointIsNotRoundedAway() {
        for (boolean reverse : new boolean[]{false, true}) {
            var w = new NeutralizeWatchdog();
            for (int i = 0; i < 4000; i++) {
                float elapsed = reverse ? (4000 - i) * 1e-9F : i * 1e-9F;
                assertEquals(NeutralizeWatchdog.Outcome.WAIT,
                        w.tick(new NeutralizeWatchdog.Sample(true, false, "clip", elapsed, 1F, false)));
            }
        }
    }

    @Test void mixedAbnormalModesShareOneBudget() {
        var w = new NeutralizeWatchdog();
        for (int i = 0; i < 600; i++) {
            var sample = i % 2 == 0 ? NeutralizeWatchdog.Sample.unknown()
                    : new NeutralizeWatchdog.Sample(true, false, "loop", i * .001F, 1F, true);
            assertEquals(i == 599 ? NeutralizeWatchdog.Outcome.REPEATING : NeutralizeWatchdog.Outcome.WAIT, w.tick(sample));
        }
    }

    @Test void missingObservationCannotKeepLock() {
        var w = new NeutralizeWatchdog();
        for (int i = 0; i < NeutralizeWatchdog.MAX_ABNORMAL_TICKS - 1; i++) assertEquals(NeutralizeWatchdog.Outcome.WAIT, w.tick(NeutralizeWatchdog.Sample.unknown()));
        assertEquals(NeutralizeWatchdog.Outcome.UNOBSERVABLE, w.tick(NeutralizeWatchdog.Sample.unknown()));
    }
}
