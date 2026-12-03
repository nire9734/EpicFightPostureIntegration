package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuardPosturePolicyTest {
    @Test
    void paidNormalGuardsGeneratePressureWithAnyWeapon() {
        assertTrue(GuardPosturePolicy.shouldApply(true, false));
        assertFalse(GuardPosturePolicy.shouldApply(true, true), "parries are counted separately");
        assertFalse(GuardPosturePolicy.shouldApply(false, false), "stamina guard breaks give nothing");
    }

    @Test
    void meleeDefenseIgnoresTheProjectileMultiplier() {
        assertEquals(1.0F, GuardPosturePolicy.defenseMultiplier(1.0F, false, 0.0F));
        assertEquals(0.25F, GuardPosturePolicy.defenseMultiplier(0.25F, false, 0.0F));
        assertEquals(0.25F, GuardPosturePolicy.defenseMultiplier(0.25F, false, Float.NaN));
    }

    @Test
    void projectileDefenseIsOffByDefaultAndScalesWhenEnabled() {
        // Default config: projectile_defense_posture_multiplier = 0.0
        assertEquals(0.0F, GuardPosturePolicy.defenseMultiplier(1.0F, true, 0.0F));
        assertEquals(0.0F, GuardPosturePolicy.defenseMultiplier(0.25F, true, 0.0F));
        assertEquals(1.0F, GuardPosturePolicy.defenseMultiplier(1.0F, true, 1.0F));
        assertEquals(0.125F, GuardPosturePolicy.defenseMultiplier(0.25F, true, 0.5F));
    }

    @Test
    void invalidProjectileMultipliersDisableProjectilePressure() {
        assertEquals(0.0F, GuardPosturePolicy.defenseMultiplier(1.0F, true, -1.0F));
        assertEquals(0.0F, GuardPosturePolicy.defenseMultiplier(1.0F, true, Float.NaN));
        assertEquals(0.0F, GuardPosturePolicy.defenseMultiplier(1.0F, true, Float.POSITIVE_INFINITY));
    }
}
