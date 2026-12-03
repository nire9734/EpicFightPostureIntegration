package dev.nire9734.epicfightposture;

/** Pure stamina math for PvP Posture. */
public final class PvpStaminaPolicy {
    /** Stamina lost by a parried attacker per point of Impact (a guard scales it down). */
    public static final float PARRIED_COST_PER_IMPACT = 1.0F;

    /**
     * Stamina an attacker loses when another player defends: the attack's Impact
     * times the defence multiplier (1.0 parry, the guard multiplier for guards).
     * Equipment weight is applied afterwards by Epic Fight's own rule.
     */
    public static float defendedCost(float impact, float defenceMultiplier) {
        if (!Float.isFinite(impact) || impact <= 0.0F
                || !Float.isFinite(defenceMultiplier) || defenceMultiplier <= 0.0F) {
            return 0.0F;
        }
        return impact * PARRIED_COST_PER_IMPACT * defenceMultiplier;
    }

    private PvpStaminaPolicy() {
    }
}
