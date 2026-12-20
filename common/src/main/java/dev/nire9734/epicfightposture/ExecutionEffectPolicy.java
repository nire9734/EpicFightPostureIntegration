package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Pure shadow decision; never grants cancellation authority. */
final class ExecutionEffectPolicy {
    enum Decision {
        WOULD_SUPPRESS, OUTSIDE_PROTECTED_TICK, UNPROVEN_OWNER, UNSUPPORTED_CHANNEL,
        UNCLASSIFIED_EFFECT, UNVERIFIED_VERSION, UNPROVEN_ORIGIN, UNCLASSIFIED_SITE
    }

    record Frame(String owner, String method, int bci, boolean hierarchy) {}
    record Rule(String channel, String id, String actor, String fingerprint, String method, int bci) {}
    record Input(boolean protectedTick, String channel, String id, String relation,
                 String actor, String fingerprint, List<Frame> frames) {}

    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String LEVEL = "net.minecraft.world.level.Level";
    private static final String SERVER = "net.minecraft.server.level.ServerLevel";
    private static final String CLIENT = "net.minecraft.client.multiplayer.ClientLevel";
    private static final String PACKAGE = "dev.nire9734.epicfightposture.";
    private static final Set<String> CHANNELS = Set.of("ENTITY_SOUND", "PARTICLE", "ENTITY_SPAWN");

    static boolean needsFingerprint(List<Rule> rules, String channel, String id, String actor) {
        return rules.stream().anyMatch(r -> r.channel.equals(channel) && r.id.equals(id) && r.actor.equals(actor));
    }

    static Decision evaluate(List<Rule> rules, Input in) {
        if (!in.protectedTick) return Decision.OUTSIDE_PROTECTED_TICK;
        if (!CHANNELS.contains(in.channel)) return Decision.UNSUPPORTED_CHANNEL;
        // Coordinate-only sounds, nonstandard casters and ambiguous subjects must not qualify.
        if ("ENTITY_SOUND".equals(in.channel) && !"SAME_ENTITY".equals(in.relation)
                || "ENTITY_SPAWN".equals(in.channel) && !"PROJECTILE_OWNER".equals(in.relation))
            return Decision.UNPROVEN_OWNER;
        List<Rule> candidates = new ArrayList<>();
        for (Rule r : rules)
            if (r.channel.equals(in.channel) && r.id.equals(in.id) && r.actor.equals(in.actor)) candidates.add(r);
        if (candidates.isEmpty()) return Decision.UNCLASSIFIED_EFFECT;
        if (candidates.stream().noneMatch(r -> r.fingerprint.equals(in.fingerprint)))
            return Decision.UNVERIFIED_VERSION;
        Frame origin = directOrigin(in.frames, in.actor);
        if (origin == null) return Decision.UNPROVEN_ORIGIN;
        for (Rule r : candidates)
            if (r.fingerprint.equals(in.fingerprint) && r.method.equals(origin.method) && r.bci == origin.bci)
                return Decision.WOULD_SUPPRESS;
        return Decision.UNCLASSIFIED_SITE;
    }

    /** Independent of the existing movement/particle/projectile suppression predicate. */
    private static Frame directOrigin(List<Frame> frames, String actor) {
        Frame origin = null;
        for (Frame f : frames) {
            if (origin == null) {
                if (effectHook(f)) continue;
                if (!f.hierarchy || !f.owner.equals(actor)) return null;
                origin = f;
            } else {
                if (dispatch(f)) return origin;
                if (!f.hierarchy || f.method.contains("handler$") || f.method.contains("wrapOperation$")
                        || f.method.contains("redirect$") || f.method.contains("mixinextras$")) return null;
            }
        }
        return null;
    }

    private static boolean effectHook(Frame f) {
        String owner = f.owner, method = f.method;
        if (owner.equals(PACKAGE + "ExecutionEffectDiagnostics")) return true;
        if (owner.equals(PACKAGE + "HookGuard"))
            return method.equals("run");
        if (owner.equals(ENTITY)) {
            return method.contains("efpi$observeSound") || method.equals("playSound") || method.equals("m_5496_");
        }
        if (owner.equals(LEVEL) || owner.equals(SERVER) || owner.equals(CLIENT)) {
            return method.contains("efpi$independentParticle") || method.contains("efpi$independentProjectile")
                    || method.equals("addParticle") || method.equals("m_7106_") || method.equals("m_7107_")
                    || method.equals("addAlwaysVisibleParticle") || method.equals("m_6493_") || method.equals("m_6485_")
                    || method.equals("sendParticles") || method.equals("m_8767_") || method.equals("m_8624_")
                    || method.equals("addFreshEntity") || method.equals("m_7967_");
        }
        return false;
    }

    private static boolean dispatch(Frame f) {
        return (f.owner.equals(SERVER) || f.owner.equals(CLIENT))
                && Set.of("tickNonPassenger", "m_8647_", "m_104639_").contains(f.method);
    }

    private ExecutionEffectPolicy() {}
}
