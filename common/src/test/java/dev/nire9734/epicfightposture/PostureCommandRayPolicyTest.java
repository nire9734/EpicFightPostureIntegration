package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PostureCommandRayPolicyTest {
    @Test
    void rayRejectsHitsBeyondRangeAndAtOrBehindTheWall() {
        assertTrue(PostureCommandRayPolicy.isCloserVisibleHit(1024, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(1024.01, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(9, 9, Double.POSITIVE_INFINITY));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(10, 9, Double.POSITIVE_INFINITY));
        assertTrue(PostureCommandRayPolicy.isCloserVisibleHit(8, 9, Double.POSITIVE_INFINITY));
    }

    @Test
    void rayChoosesOnlyCloserHitAndAcceptsEyeInsideHitbox() {
        assertTrue(PostureCommandRayPolicy.isCloserVisibleHit(4, 100, 9));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(9, 100, 4));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(4, 100, 4));
        assertTrue(PostureCommandRayPolicy.isCloserVisibleHit(0, 100, 4));
        assertFalse(PostureCommandRayPolicy.isCloserVisibleHit(0, 0, 4));
    }
}
