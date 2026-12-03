package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvpPostureEngineTest {
    static final class Fighter {
        boolean alive = true;
        float maxStamina = 15.0F;
        float stamina = 15.0F;
        float weight = 1.0F;
        boolean stunApplies = true;
        boolean stunned;
        boolean nativeGuardBroken;
        boolean executed;
        int regenDelays;
    }

    static final class FakeHost implements PvpPostureEngine.Host<Fighter> {
        boolean enabled = true;
        PostureSettings settings = new PostureSettings(0.22F, 0.10F, 0.5F, 2.0F, 300, 0.02F, true, 0.25F, 0.0F);

        @Override public boolean isEnabled() { return enabled; }
        @Override public boolean isAlive(Fighter p) { return p.alive; }
        @Override public float maxStamina(Fighter p) { return p.maxStamina; }
        @Override public float stamina(Fighter p) { return p.stamina; }
        @Override public void setStamina(Fighter p, float s) { p.stamina = s; }
        @Override public void delayStaminaRegeneration(Fighter p) { p.regenDelays++; }
        @Override public float weightAdjustedCost(Fighter p, float cost) { return cost * p.weight; }
        @Override public boolean applyNeutralize(Fighter p) { p.stunned = p.stunApplies; return p.stunApplies; }
        @Override public boolean isNeutralizeActive(Fighter p) { return p.stunned; }
        @Override public boolean isGuardBreakActive(Fighter p) { return p.stunned || p.nativeGuardBroken; }
        @Override public boolean isBeingExecuted(Fighter p) { return p.executed; }
        @Override public PostureSettings settings() { return settings; }
        @Override public float attackCoefficient() { return PostureTuning.BASE_ATTACK_POSTURE_COEFFICIENT; }
    }

    private FakeHost host;
    private PvpPostureEngine<Fighter> engine;
    private Fighter player;

    @BeforeEach
    void setUp() {
        host = new FakeHost();
        engine = new PvpPostureEngine<>(host);
        player = new Fighter();
    }

    @Test
    void hitsDrainStaminaLikeMobPosture() {
        // Removing the whole HP bar at Impact 3 drains 75% of max stamina.
        engine.onHit(player, 20.0F, 20.0F, 20.0F, 3.0F);
        assertEquals(15.0F * 0.25F, player.stamina, 1.0E-4F);
        assertEquals(1, player.regenDelays, "regeneration restarts like any stamina use");
    }

    @Test
    void blockedAttacksDrainTheAttackerByImpactAndWeight() {
        engine.onParried(player, 3.0F, false);
        assertEquals(12.0F, player.stamina, 1.0E-4F, "parry: Impact x 1.0");

        engine.onGuarded(player, 4.0F, false);
        assertEquals(11.0F, player.stamina, 1.0E-4F, "guard: Impact x 0.25");

        player.weight = 2.0F;
        engine.onParried(player, 1.0F, false);
        assertEquals(9.0F, player.stamina, 1.0E-4F, "heavier equipment costs more");
    }

    @Test
    void projectilesAndDisabledGuardsCostNothingByDefault() {
        engine.onParried(player, 3.0F, true);
        assertEquals(15.0F, player.stamina);
        host.settings = new PostureSettings(0.22F, 0.10F, 0.5F, 2.0F, 300, 0.02F, false, 0.25F, 0.0F);
        engine.onGuarded(player, 3.0F, false);
        assertEquals(15.0F, player.stamina);
    }

    @Test
    void zeroStaminaAlwaysBreaksAndLocksUntilRecovered() {
        engine.onParried(player, 20.0F, false);
        assertEquals(0.0F, player.stamina);
        assertTrue(player.stunned);
        assertTrue(engine.isLocked(player));

        player.stamina = 15.0F;
        engine.onHit(player, 20.0F, 20.0F, 10.0F, 3.0F);
        engine.onParried(player, 3.0F, false);
        assertEquals(15.0F, player.stamina, "no drain while broken");

        engine.tick(player);
        assertTrue(engine.isLocked(player), "still stunned");
        player.stunned = false;
        // One tick notices the stun ended, then the recovery window runs.
        for (int i = 0; i <= PostureTuning.BREAK_RECOVERY_TICKS; i++) {
            engine.tick(player);
            engine.onParried(player, 3.0F, false);
            if (engine.isLocked(player)) assertEquals(15.0F, player.stamina, "no drain while recovering");
        }
        assertFalse(engine.isLocked(player));
    }

    @Test
    void rejectedStunStillGivesTheRecoveryWindow() {
        player.stunApplies = false;
        engine.onParried(player, 20.0F, false);
        assertTrue(engine.isLocked(player));
        for (int i = 0; i < PostureTuning.BREAK_RECOVERY_TICKS; i++) engine.tick(player);
        assertFalse(engine.isLocked(player));
    }

    @Test
    void disabledOrDeadPlayersAreIgnored() {
        host.enabled = false;
        engine.onParried(player, 3.0F, false);
        engine.onHit(player, 20.0F, 20.0F, 10.0F, 3.0F);
        assertEquals(15.0F, player.stamina);

        host.enabled = true;
        player.alive = false;
        engine.onParried(player, 3.0F, false);
        assertEquals(15.0F, player.stamina);
    }

    @Test
    void nativePvpGuardBreakClearsRemainderAndPreservesNativeAnimation() {
        Fighter attacker = new Fighter();
        player.stamina = 4.0F;
        player.nativeGuardBroken = true;
        engine.onNativeGuardBreak(attacker, player);
        assertEquals(0.0F, player.stamina);
        assertEquals(15.0F, attacker.stamina, "failed guards do not drain the attacker");
        assertFalse(player.stunned, "do not replace the native animation with NEUTRALIZE");
        assertEquals(1, player.regenDelays);
        for (int i = 0; i < 100; i++) engine.tick(player);
        assertTrue(engine.isLocked(player), "protect throughout native guard break");

        player.stamina = 10.0F;
        engine.onHit(player, 20.0F, 20.0F, 5.0F, 3.0F);
        assertEquals(10.0F, player.stamina);
        player.nativeGuardBroken = false;
        player.executed = true;
        for (int i = 0; i < 100; i++) engine.tick(player);
        assertTrue(engine.isLocked(player), "protect through execution");
        player.executed = false;
        engine.tick(player);
        for (int i = 0; i < PostureTuning.BREAK_RECOVERY_TICKS - 1; i++) engine.tick(player);
        assertTrue(engine.isLocked(player));
        engine.tick(player);
        assertFalse(engine.isLocked(player));
    }

    @Test
    void nativeGuardBreakIgnoresDisabledSelfAndNonPlayerSources() {
        Fighter attacker = new Fighter();
        player.stamina = 4.0F;
        host.enabled = false;
        engine.onNativeGuardBreak(attacker, player);
        host.enabled = true;
        engine.onNativeGuardBreak(player, player);
        engine.onNativeGuardBreak(null, player);
        assertEquals(4.0F, player.stamina);
        assertEquals(0, player.regenDelays);
        assertFalse(engine.isLocked(player));
    }

    @Test
    void nativeGuardBreakStillClearsStaminaDuringRecovery() {
        Fighter attacker = new Fighter();
        engine.onNativeGuardBreak(attacker, player);
        engine.tick(player);
        player.stamina = 4.0F;
        player.nativeGuardBroken = true;
        engine.onNativeGuardBreak(attacker, player);
        assertEquals(0.0F, player.stamina);
        for (int i = 0; i < 100; i++) engine.tick(player);
        assertTrue(engine.isLocked(player));
    }

    @Test
    void defendedCostPolicy() {
        assertEquals(3.0F, PvpStaminaPolicy.defendedCost(3.0F, 1.0F), 1.0E-6F);
        assertEquals(0.0F, PvpStaminaPolicy.defendedCost(Float.NaN, 1.0F));
        assertEquals(0.0F, PvpStaminaPolicy.defendedCost(3.0F, 0.0F));
    }

    @Test
    void lockHoldsWhileAnExecutionReplacesTheStun() {
        Fighter defender = new Fighter();
        engine.onHit(defender, 20.0F, 20.0F, 20.0F, 50.0F);
        assertTrue(engine.isLocked(defender));
        defender.stunned = false;
        defender.executed = true;
        for (int i = 0; i < 200; i++) engine.tick(defender);
        assertTrue(engine.isLocked(defender), "no drain while being executed");
        defender.executed = false;
        for (int i = 0; i <= PostureTuning.BREAK_RECOVERY_TICKS; i++) engine.tick(defender);
        assertFalse(engine.isLocked(defender));
    }
}
