package dev.nire9734.epicfightposture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionVelocityPolicyTest {
    @Test void newImpulseAndRedirectBlocked() {
        assertTrue(ExecutionVelocityPolicy.addsMotion(0, 0, 0, 0, 0.8, 0));
        assertTrue(ExecutionVelocityPolicy.addsMotion(0.5, 0, 0, -0.2, 0, 0));
        assertTrue(ExecutionVelocityPolicy.addsMotion(0.5, 0, 0, 0.2, 0, 0.1));
    }
    @Test void ordinaryDampingAndStopRemainAllowed() {
        assertFalse(ExecutionVelocityPolicy.addsMotion(0.5, -0.5, 0, 0.2, -0.2, 0));
        assertFalse(ExecutionVelocityPolicy.addsMotion(0.5, 0, 0, 0, 0, 0));
        assertFalse(ExecutionVelocityPolicy.addsMotion(0.5, 0, 0, 0.5, 0, 0));
    }
}
