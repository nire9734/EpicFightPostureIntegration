package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.WeakHashMap;

/** Independent server-authoritative PvP posture; never modifies Epic Fight stamina. */
public final class PvpPostureEngine<P> {
    public record Settings(float max, int regenDelayTicks, float regenFractionPerSecond,
                           float hitCoefficient, float guardAttacker, float guardDefender,
                           float impactAttacker, float impactDefender, float parryAttacker,
                           float armorDivisor, float projectileMultiplier) {}
    public interface Host<P> {
        boolean isEnabled();
        boolean isAlive(P player);
        float stunArmor(P player);
        Settings settings();
        boolean applyNeutralize(P player);
        boolean isNeutralizeActive(P player);
        boolean isBeingExecuted(P player);
    }
    private enum Phase { NORMAL, PENDING, BROKEN, RECOVERING }
    private static final class State {
        float current, max;
        int delay;
        Phase phase = Phase.NORMAL;
        State(float max) { this.current = this.max = max; }
    }
    private final Host<P> host;
    private final Map<P, State> states = new WeakHashMap<>();
    public PvpPostureEngine(Host<P> host) { this.host = host; }
    private boolean eligible(P p) { return p != null && host.isEnabled() && host.isAlive(p); }
    private State state(P p) {
        float max = host.settings().max();
        State s = states.computeIfAbsent(p, k -> new State(max));
        if (s.max != max) {
            s.current = s.current / s.max * max;
            s.max = max;
        }
        return s;
    }
    public boolean accepts(P p) {
        return eligible(p) && state(p).phase == Phase.NORMAL && !host.isBeingExecuted(p);
    }
    public PostureEngine.SyncState snapshot(P p) {
        if (!eligible(p)) return null;
        State s = state(p);
        return new PostureEngine.SyncState(s.current, s.max, s.phase == Phase.BROKEN);
    }
    public boolean isBroken(P p) { return eligible(p) && state(p).phase == Phase.BROKEN; }
    private float mitigate(P p, float damage, Settings cfg) {
        float armor = host.stunArmor(p);
        if (!Float.isFinite(armor)) armor = 0;
        return damage / (1 + Math.max(0, armor) / cfg.armorDivisor());
    }
    public void onHit(P defender, float healthBefore, float maxHealth, float actualLoss, float impact) {
        if (!accepts(defender)) return;
        Settings cfg = host.settings();
        float damage = PostureBalance.attackPostureDamage(state(defender).max, maxHealth,
                healthBefore, actualLoss, impact, cfg.hitCoefficient());
        drain(defender, mitigate(defender, damage, cfg));
    }
    public void onParried(P attacker, float impact, boolean projectile) {
        Settings cfg = host.settings();
        drain(attacker, impact * cfg.parryAttacker() * (projectile ? cfg.projectileMultiplier() : 1));
    }
    public void onGuarded(P attacker, P defender, float impact, boolean projectile, boolean impactGuard) {
        if (!eligible(attacker) || !eligible(defender) || attacker == defender) return;
        Settings cfg = host.settings();
        float scale = projectile ? cfg.projectileMultiplier() : 1;
        drain(attacker, impact * (impactGuard ? cfg.impactAttacker() : cfg.guardAttacker()) * scale);
        drain(defender, mitigate(defender, impact * (impactGuard ? cfg.impactDefender() : cfg.guardDefender()) * scale, cfg));
    }
    private void drain(P p, float damage) {
        if (!Float.isFinite(damage) || damage <= 0 || !accepts(p)) return;
        State s = state(p);
        s.current = Math.max(0, s.current - damage);
        s.delay = host.settings().regenDelayTicks();
        // Guard hooks precede the native guard animation; defer neutralize.
        if (s.current <= 0) s.phase = Phase.PENDING;
    }
    public void tick(P p) {
        if (!eligible(p)) { forget(p); return; }
        State s = state(p);
        if (s.phase == Phase.PENDING) {
            s.phase = host.applyNeutralize(p) ? Phase.BROKEN : Phase.RECOVERING;
            s.delay = PostureTuning.BREAK_RECOVERY_TICKS;
            return;
        }
        if (s.phase == Phase.BROKEN) {
            if (host.isNeutralizeActive(p) || host.isBeingExecuted(p)) return;
            s.phase = Phase.RECOVERING;
            s.delay = PostureTuning.BREAK_RECOVERY_TICKS;
            return;
        }
        if (host.isBeingExecuted(p)) return;
        if (s.phase == Phase.RECOVERING) {
            if (--s.delay <= 0) {
                s.current = s.max;
                s.phase = Phase.NORMAL;
                s.delay = 0;
            }
            return;
        }
        if (s.delay > 0) { s.delay--; return; }
        s.current = Math.min(s.max, s.current + s.max * host.settings().regenFractionPerSecond() / 20F);
    }
    public void forget(P p) { states.remove(p); }
}
