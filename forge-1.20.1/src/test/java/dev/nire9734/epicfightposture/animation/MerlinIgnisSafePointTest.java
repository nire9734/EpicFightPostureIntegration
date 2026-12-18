package dev.nire9734.epicfightposture.animation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.MerlinIgnisSafePoint.Result.*;

class MerlinIgnisSafePointTest {
    @Test void nativeEmptySentinelRequiresKnownUnqueuedPassiveServer() {
        int accepted = 0;
        for (int mask = 0; mask < 32; mask++) {
            boolean server = (mask & 1) != 0;
            boolean playing = (mask & 2) != 0;
            boolean real = (mask & 4) != 0;
            boolean hard = (mask & 8) != 0;
            boolean passive = (mask & 16) != 0;
            for (Boolean queued : new Boolean[]{null, false, true}) {
                boolean result = MerlinIgnisSafePoint.nativeIdle(server, playing, real, queued, hard, passive);
                boolean expected = mask == 23 && Boolean.FALSE.equals(queued);
                assertEquals(expected, result, "mask=" + mask + " queued=" + queued);
                if (result) accepted++;
            }
        }
        assertEquals(1, accepted);
    }

    @Test void phaseBoundariesAreConservative() {
        assertEquals(READY, MerlinIgnisSafePoint.inspect(true, 0, 71, 100, true, false));
        assertEquals(PHASE_PENDING, MerlinIgnisSafePoint.inspect(true, 0, 70, 100, true, false));
        assertEquals(READY, MerlinIgnisSafePoint.inspect(true, 1, 41, 100, true, false));
        assertEquals(PHASE_PENDING, MerlinIgnisSafePoint.inspect(true, 1, 40, 100, true, false));
        assertEquals(PHASE_PENDING, MerlinIgnisSafePoint.inspect(true, 0, 20, 100, true, false));
        assertEquals(READY, MerlinIgnisSafePoint.inspect(true, 2, 1, 100, true, false));
    }
    @Test void noAdmissionWithoutIdleAndKnownInactiveCombo() {
        assertEquals(NOT_IDLE, MerlinIgnisSafePoint.inspect(true, 2, 10, 100, false, false));
        assertEquals(COMBO_ACTIVE, MerlinIgnisSafePoint.inspect(true, 2, 10, 100, true, true));
        assertEquals(COMBO_UNKNOWN, MerlinIgnisSafePoint.inspect(true, 2, 10, 100, true, null));
        assertEquals(NOT_LIVING, MerlinIgnisSafePoint.inspect(false, 2, 10, 100, true, false));
    }
    @Test void malformedPhaseAndHealthNeverAdmitted() {
        for (int phase : new int[]{-1, 3}) assertEquals(INVALID_PHASE,
                MerlinIgnisSafePoint.inspect(true, phase, 10, 100, true, false));
        for (float hp : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 0, -1, 101}) assertEquals(INVALID_PHASE,
                MerlinIgnisSafePoint.inspect(true, 2, hp, 100, true, false));
        for (float max : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 0, -1}) assertEquals(INVALID_PHASE,
                MerlinIgnisSafePoint.inspect(true, 2, 10, max, true, false));
    }
}
