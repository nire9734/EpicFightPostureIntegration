package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.WeakHashMap;

/** PvP posture shares the actual Epic Fight stamina resource. */
public final class PvpPostureEngine<P> {
    public record Settings(float referenceMax, int regenDelayTicks, float hitCoefficient,
                           float guardAttacker, float guardDefender, float impactAttacker,
                           float impactDefender, float parryAttacker, float armorDivisor,
                           float guardArmorMaxReduction, float projectileMultiplier) {}
    /** Single default balance used by both loader configs and regression tests. */
    public static final boolean DEFAULT_ENABLED = true;
    public static final Settings DEFAULT_SETTINGS = new Settings(
            100F, 60, .50F, 2F, 5F, 2F, 4F, 3F, 30F, .40F, 0F);

    public interface Host<P> {
        boolean isEnabled();
        boolean isAlive(P player);
        float maxStamina(P player);
        float stamina(P player);
        void setStamina(P player, float amount);
        void resetActionTick(P player);
        float stunArmor(P player);
        Settings settings();
        boolean applyNeutralize(P player);
        boolean isGuardBreakActive(P player);
        default boolean isGuardBreakPlayingForOwnership(P player) { return isGuardBreakActive(player); }
        boolean isBeingExecuted(P player);
    }
    // Restore only after a confirmed PvP break. Preserve the execution window.
    static final float WAKEUP_STAMINA_FRACTION = .30F;
    static final int WAKEUP_PROTECTION_TICKS = 20;
    // Failsafe for a native animation that never leaves the break state.
    // Never grant this recovery while a paired execution is in progress.
    static final int MAX_OWNED_BREAK_TICKS = 100;

    private static final class State {
        int delay, breakTicks, recoveryTicks;
        boolean pending, awaitingNativeBreak, ownsBreak, executionSeen;
    }
    private final Host<P> host;
    private final Map<P, State> states = new WeakHashMap<>();
    public PvpPostureEngine(Host<P> host) { this.host = host; }
    public boolean eligible(P p) { return p != null && host.isEnabled() && host.isAlive(p) && host.maxStamina(p) > 0; }
    private State state(P p) { return states.computeIfAbsent(p,k -> new State()); }
    public boolean accepts(P p) {
        if (!eligible(p)) return false;
        State s = states.get(p);
        // The native animation may have just ended, before the engine's
        // tick has handled wakeup. Never allow a pending hit to re-break at 0.
        return (s == null || (!s.pending && !s.awaitingNativeBreak && !s.ownsBreak
                && s.recoveryTicks <= 0))
                && !host.isGuardBreakActive(p) && !host.isBeingExecuted(p);
    }
    /** Only an adopted EFPI PvP break, not pending cost, native-only stun or wakeup. */
    public boolean ownsActiveGuardBreak(P p) {
        if (!eligible(p)) return false;
        State s = states.get(p);
        return s != null && s.ownsBreak && !s.executionSeen
                && !host.isBeingExecuted(p) && host.isGuardBreakPlayingForOwnership(p);
    }
    public PostureEngine.SyncState snapshot(P p) {
        if (!eligible(p)) return null;
        State s = states.get(p);
        return new PostureEngine.SyncState(host.stamina(p), host.maxStamina(p),
                host.isGuardBreakActive(p) || (s != null && s.pending) || host.isBeingExecuted(p));
    }
    private float armorFactor(P p, Settings cfg) {
        float armor = host.stunArmor(p);
        if (!Float.isFinite(armor)) armor = 0;
        return 1F / (1F + Math.max(0, armor) / cfg.armorDivisor());
    }
    /** Limit Stun Armor's discount on guard payments only, not direct hits. */
    private float guardArmorFactor(P p, Settings cfg) {
        float cap = cfg.guardArmorMaxReduction();
        if (!Float.isFinite(cap)) cap = DEFAULT_SETTINGS.guardArmorMaxReduction();
        cap = Math.max(0F, Math.min(1F, cap));
        return Math.max(1F - cap, armorFactor(p, cfg));
    }
    private float converted(P p, float points, Settings cfg) {
        return Math.max(0, points) * host.maxStamina(p) / cfg.referenceMax();
    }
    public void onHit(P defender, float healthBefore, float maxHealth, float actualLoss, float impact) {
        if (!accepts(defender)) return;
        Settings cfg = host.settings();
        float damage = PostureBalance.attackPostureDamage(host.maxStamina(defender), maxHealth,
                healthBefore, actualLoss, impact, cfg.hitCoefficient());
        drain(defender, damage * armorFactor(defender, cfg));
    }
    public void onParried(P attacker, float impact, boolean projectile) {
        if (!accepts(attacker)) return;
        Settings cfg = host.settings();
        drain(attacker, converted(attacker, impact * cfg.parryAttacker() * (projectile ? cfg.projectileMultiplier() : 1), cfg));
    }
    /** Paid block: only the attacker is charged here. The defender is charged at EF's native consume call. */
    public void onGuarded(P attacker, P defender, float impact, boolean projectile, boolean impactGuard) {
        if (!eligible(defender) || !accepts(attacker) || attacker == defender) return;
        Settings cfg = host.settings();
        drain(attacker, converted(attacker, impact * (impactGuard ? cfg.impactAttacker() : cfg.guardAttacker())
                * (projectile ? cfg.projectileMultiplier() : 1), cfg));
    }
    public boolean replacesGuardCost(P attacker, P defender, boolean projectile) {
        return attacker != defender && eligible(attacker) && eligible(defender)
                && !protectsWakeup(defender)
                && (!projectile || host.settings().projectileMultiplier() > 0);
    }
    private boolean protectsWakeup(P defender) {
        State state = states.get(defender);
        return state != null && (state.ownsBreak || state.recoveryTicks > 0);
    }

    public float guardCost(P defender, float impact, boolean projectile, boolean impactGuard) {
        Settings cfg = host.settings();
        return converted(defender, impact * (impactGuard ? cfg.impactDefender() : cfg.guardDefender())
                * (projectile ? cfg.projectileMultiplier() : 1) * guardArmorFactor(defender, cfg), cfg);
    }
    private void delay(P p) {
        state(p).delay = Math.max(state(p).delay, host.settings().regenDelayTicks());
        host.resetActionTick(p);
    }
    /** EF owns guard animations. Only a proven STAMINA predicate failure or
     * an actual payment exhausting stamina is an EFPI break. A canceled event
     * or a different resource failing keeps the native result and stamina. */
    public boolean afterGuardPayment(P defender, float before, boolean paid, boolean staminaRejected) {
        if (!eligible(defender) || protectsWakeup(defender)) return paid;
        float after = host.stamina(defender);
        if ((!paid && staminaRejected) || (paid && after < before && after <= 0)) {
            host.setStamina(defender, 0);
            delay(defender);
            State s = state(defender);
            s.pending = false;
            s.awaitingNativeBreak = true;
            s.breakTicks = s.recoveryTicks = 0;
            s.executionSeen = false;
            return false;
        }
        if (paid && after < before) delay(defender);
        return paid;
    }
    private void drain(P p, float damage) {
        if (!Float.isFinite(damage) || damage <= 0 || !accepts(p)) return;
        host.setStamina(p, Math.max(0, host.stamina(p) - damage));
        delay(p);
        if (host.stamina(p) <= 0) state(p).pending = true;
    }
    public boolean blocksRegeneration(P p) {
        if (!eligible(p)) return false;
        State s = states.get(p);
        return s != null && (s.delay > 0 || s.pending || s.awaitingNativeBreak
                || (s.ownsBreak && (host.isGuardBreakActive(p) || host.isBeingExecuted(p))));
    }
    public void tick(P p) {
        if (!eligible(p)) { forget(p); return; }
        State s = states.get(p);
        if (s == null) return;
        if (s.pending) {
            s.pending = false;
            if (host.isBeingExecuted(p)) {
                s.ownsBreak = false;
            } else if (host.isGuardBreakActive(p) || host.applyNeutralize(p)) {
                // A native break may already have started on the hit that
                // exhausted posture. Adopt it without replaying the animation.
                s.ownsBreak = true;
                s.breakTicks = 0;
                s.executionSeen = false;
            } else {
                // No executable animation: release EFPI's lock, leave stamina
                // unchanged and let native regeneration recover normally.
                states.remove(p);
                return;
            }
        }
        if (s.awaitingNativeBreak) {
            s.awaitingNativeBreak = false;
            s.ownsBreak = host.isGuardBreakActive(p);
            s.breakTicks = 0;
            s.executionSeen = false;
            if (!s.ownsBreak && !host.isBeingExecuted(p)) {
                states.remove(p);
                return;
            }
        }
        if (s.recoveryTicks > 0) s.recoveryTicks--;
        if (s.ownsBreak) {
            if (host.isBeingExecuted(p)) {
                s.executionSeen = true;
            } else if (!host.isGuardBreakActive(p) || ++s.breakTicks >= MAX_OWNED_BREAK_TICKS) {
                s.ownsBreak = false;
                s.breakTicks = 0;
                s.delay = 0;
                if (!s.executionSeen) {
                    // One-time minimum at wakeup, not a full refill. Hits
                    // still damage HP and native stun/skill rules are untouched.
                    // Never erase a greater stamina value provided by another mod.
                    float floor = host.maxStamina(p) * WAKEUP_STAMINA_FRACTION;
                    if (host.stamina(p) < floor) host.setStamina(p, floor);
                    s.recoveryTicks = WAKEUP_PROTECTION_TICKS;
                }
                s.executionSeen = false;
            }
        }
        if (s.delay > 0) s.delay--;
        if (s.delay <= 0 && s.recoveryTicks <= 0 && !s.pending && !s.awaitingNativeBreak && !s.ownsBreak) states.remove(p);
    }
    public void forget(P p) { states.remove(p); }
}
