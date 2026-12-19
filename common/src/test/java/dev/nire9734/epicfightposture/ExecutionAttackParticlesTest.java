package dev.nire9734.epicfightposture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionAttackParticlesTest {
    @Test void onlyAuditedExactIdsMatch() {
        assertTrue(ExecutionAttackParticles.matches("legendary_monsters:soul_sweep"));
        assertTrue(ExecutionAttackParticles.matches("legendary_monsters:soul_sweep_red"));
        assertFalse(ExecutionAttackParticles.matches("legendary_monsters:soul_sigil"));
        assertFalse(ExecutionAttackParticles.matches("example:soul_sweep"));
        assertFalse(ExecutionAttackParticles.matches("minecraft:sweep_attack"));
    }
}
