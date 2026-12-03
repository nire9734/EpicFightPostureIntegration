package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Player-versus-player Posture, using each player's Epic Fight stamina as
 * their Posture. Only players affect players:
 * <ul>
 *   <li>a hit drains the defender's stamina from the HP it actually removed,
 *       scaled by the attack's Impact (the same rule as against mobs);</li>
 *   <li>a parry or guard by another player drains the attacker's stamina by the
 *       attack's Impact, scaled by the defence type and by the attacker's
 *       equipment weight (Epic Fight's own stamina-cost rule);</li>
 *   <li>at zero stamina the player is guard broken with Epic Fight's NEUTRALIZE
 *       stun, which Combat Evolution recognises for executions on any player.</li>
 * </ul>
 * A broken player takes no further drain until the stun ends plus the usual
 * recovery time. Server thread only.
 *
 * @param <P> the loader's player type
 */
public final class PvpPostureEngine<P> {
    /** Loader access to Epic Fight stamina and stuns. */
    public interface Host<P> {
        boolean isEnabled();

        boolean isAlive(P player);

        float maxStamina(P player);

        float stamina(P player);

        void setStamina(P player, float stamina);

        /** Restarts Epic Fight's stamina regeneration delay, as stamina use does. */
        void delayStaminaRegeneration(P player);

        /** Epic Fight's equipment-weight adjustment of a stamina cost. */
        float weightAdjustedCost(P player, float cost);

        /** Applies NEUTRALIZE; true when the stun is now playing. */
        boolean applyNeutralize(P player);

        boolean isNeutralizeActive(P player);

        /** Includes Epic Fight's native guard-skill break animations. */
        boolean isGuardBreakActive(P player);

        /** Whether Combat Evolution is executing this player right now. */
        boolean isBeingExecuted(P player);

        PostureSettings settings();

        /** Direct-hit coefficient, including the global attack multiplier. */
        float attackCoefficient();
    }

    private enum Phase { BROKEN, RECOVERING }

    private static final class Lock {
        Phase phase;
        int recoveryTicks;

        Lock(Phase phase) {
            this.phase = phase;
        }
    }

    private final Host<P> host;
    private final Map<P, Lock> locks = new WeakHashMap<>();

    public PvpPostureEngine(Host<P> host) {
        this.host = host;
    }

    /** Whether the player can currently lose stamina to PvP Posture. */
    public boolean accepts(P player) {
        return player != null && host.isEnabled() && host.isAlive(player) && !locks.containsKey(player)
                && host.maxStamina(player) > 0.0F;
    }

    /** A player's attack removed {@code actualLoss} HP from another player. */
    public void onHit(P defender, float healthBefore, float maxHealth, float actualLoss, float impact) {
        if (!accepts(defender)) return;
        float drain = PostureBalance.attackPostureDamage(
                host.maxStamina(defender), maxHealth, healthBefore, actualLoss, impact, host.attackCoefficient());
        drain(defender, drain);
    }

    /** Another player parried {@code attacker}'s attack. */
    public void onParried(P attacker, float impact, boolean projectile) {
        PostureSettings settings = host.settings();
        onDefended(attacker, impact, GuardPosturePolicy.defenseMultiplier(
                1.0F, projectile, settings.projectileDefenseMultiplier()));
    }

    /** Another player blocked {@code attacker}'s attack with a paid normal guard or Impact Guard. */
    public void onGuarded(P attacker, float impact, boolean projectile) {
        PostureSettings settings = host.settings();
        if (!settings.guardPostureEnabled()) return;
        onDefended(attacker, impact, GuardPosturePolicy.defenseMultiplier(
                settings.guardPostureMultiplier(), projectile, settings.projectileDefenseMultiplier()));
    }

    /**
     * Epic Fight has already selected GUARD_BREAK against another player.
     * Clear the unpaid remainder without applying NEUTRALIZE or changing skill
     * affordability. Native guard breaks still occur during EFPI recovery.
     */
    public void onNativeGuardBreak(P attacker, P defender) {
        if (attacker == null || defender == null || attacker == defender
                || !host.isEnabled() || !host.isAlive(defender)
                || !(host.maxStamina(defender) > 0.0F)) return;
        host.setStamina(defender, 0.0F);
        host.delayStaminaRegeneration(defender);
        locks.put(defender, new Lock(Phase.BROKEN));
    }

    private void onDefended(P attacker, float impact, float multiplier) {
        if (!accepts(attacker)) return;
        float cost = PvpStaminaPolicy.defendedCost(impact, multiplier);
        if (cost <= 0.0F) return;
        drain(attacker, host.weightAdjustedCost(attacker, cost));
    }

    private void drain(P player, float amount) {
        if (!Float.isFinite(amount) || amount <= 0.0F) return;
        float remaining = Math.max(0.0F, host.stamina(player) - amount);
        host.setStamina(player, remaining);
        host.delayStaminaRegeneration(player);
        if (remaining <= 0.0F) {
            // Always break at zero, whatever the guard skill or weapon:
            // NEUTRALIZE exists for every player and Combat Evolution accepts it.
            locks.put(player, host.applyNeutralize(player)
                    ? new Lock(Phase.BROKEN) : recovering());
        }
    }

    /** Advances a broken player's lock; call once per server tick for each player. */
    public void tick(P player) {
        Lock lock = locks.get(player);
        if (lock == null) return;
        if (!host.isAlive(player)) {
            locks.remove(player);
            return;
        }
        if (lock.phase == Phase.BROKEN) {
            // Keep the lock through both kinds of break and any subsequent execution.
            if (!host.isGuardBreakActive(player) && !host.isBeingExecuted(player)) {
                lock.phase = Phase.RECOVERING;
                lock.recoveryTicks = PostureTuning.BREAK_RECOVERY_TICKS;
            }
            return;
        }
        if (--lock.recoveryTicks <= 0) locks.remove(player);
    }

    public void forget(P player) {
        locks.remove(player);
    }

    boolean isLocked(P player) {
        return locks.containsKey(player);
    }

    private static Lock recovering() {
        Lock lock = new Lock(Phase.RECOVERING);
        lock.recoveryTicks = PostureTuning.BREAK_RECOVERY_TICKS;
        return lock;
    }
}
