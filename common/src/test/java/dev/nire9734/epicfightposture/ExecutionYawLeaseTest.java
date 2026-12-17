package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionYawLeaseTest {
    @Test void retainsOnlySameLockedClip() {
        var lease = new ExecutionYawLease();
        assertTrue(lease.begin("assassination", -220.759F));
        assertTrue(lease.retain("assassination", true));
        assertEquals(-220.759F, lease.yaw());
        assertFalse(lease.retain("assassination", false));
        assertFalse(lease.armed());
        assertFalse(lease.retain("assassination", true));
    }

    @Test void endedOrReplacedClipReleases() {
        var lease = new ExecutionYawLease();
        assertTrue(lease.begin("full", 47.657F));
        assertFalse(lease.retain(null, true));
        assertTrue(lease.begin("full", 47.657F));
        assertFalse(lease.retain("other", true));
        assertFalse(lease.armed());
    }

    @Test void freshConfirmedStartReplacesPreviousAndNonfiniteClears() {
        var lease = new ExecutionYawLease();
        assertTrue(lease.begin("full", 10F));
        assertTrue(lease.begin("full", 20F));
        assertEquals(20F, lease.yaw());
        assertFalse(lease.begin("full", Float.NaN));
        assertFalse(lease.armed());
        assertFalse(lease.begin(null, 0F));
    }

    @Test void entityLocalLeasesDoNotShareYawOrLifetime() {
        var first = new ExecutionYawLease();
        var second = new ExecutionYawLease();
        first.begin("full", 90F);
        second.begin("full", -90F);
        first.clear();
        assertTrue(second.retain("full", true));
        assertEquals(-90F, second.yaw());
    }
}
