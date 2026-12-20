package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Pure exact-source decision, shared by diagnostics and live effect gates. */
final class ExecutionEffectPolicy {
    enum Decision {
        WOULD_SUPPRESS, OUTSIDE_PROTECTED_TICK, UNPROVEN_OWNER, UNSUPPORTED_CHANNEL,
        UNCLASSIFIED_EFFECT, UNVERIFIED_VERSION, UNPROVEN_ORIGIN, UNCLASSIFIED_SITE
    }

    record Frame(String owner, String method, int bci, boolean hierarchy) {}
    record Site(String method, int bci) {}
    record Rule(String channel, String id, String actor, String fingerprint, String method, int bci, List<Site> callers) {
        Rule(String channel, String id, String actor, String fingerprint, String method, int bci) {
            this(channel, id, actor, fingerprint, method, bci, List.of());
        }
        Rule { callers = List.copyOf(callers); }
    }
    record Input(boolean protectedTick, String channel, String id, String relation,
                 String actor, String fingerprint, List<Frame> frames) {}

    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String LEVEL = "net.minecraft.world.level.Level";
    private static final String SERVER = "net.minecraft.server.level.ServerLevel";
    private static final String CLIENT = "net.minecraft.client.multiplayer.ClientLevel";
    private static final String PACKAGE = "dev.nire9734.epicfightposture.";
    private static final Set<String> CHANNELS = Set.of("ENTITY_SOUND", "PARTICLE", "ENTITY_SPAWN", "SELF_TELEPORT");

    static boolean needsFingerprint(List<Rule> rules, String channel, String id, String actor) {
        return rules.stream().anyMatch(r -> r.channel.equals(channel) && r.id.equals(id) && r.actor.equals(actor));
    }

    static Decision evaluate(List<Rule> rules, Input in) {
        if (!in.protectedTick) return Decision.OUTSIDE_PROTECTED_TICK;
        if (!CHANNELS.contains(in.channel)) return Decision.UNSUPPORTED_CHANNEL;
        // Coordinate-only sounds and unverified/ambiguous owners must not qualify.
        if (("ENTITY_SOUND".equals(in.channel) || "SELF_TELEPORT".equals(in.channel)) && !"SAME_ENTITY".equals(in.relation)
                || "ENTITY_SPAWN".equals(in.channel) && !"PROJECTILE_OWNER".equals(in.relation)
                        && !"AUDITED_CASTER".equals(in.relation)
                || "PARTICLE".equals(in.channel) && !"SCOPED_CANDIDATE".equals(in.relation))
            return Decision.UNPROVEN_OWNER;
        List<Rule> candidates = new ArrayList<>();
        for (Rule r : rules)
            if (r.channel.equals(in.channel) && r.id.equals(in.id) && r.actor.equals(in.actor)) candidates.add(r);
        if (candidates.isEmpty()) return Decision.UNCLASSIFIED_EFFECT;
        if (candidates.stream().noneMatch(r -> r.fingerprint.equals(in.fingerprint)))
            return Decision.UNVERIFIED_VERSION;
        List<Frame> path = directOrigin(in.frames, in.actor, "SELF_TELEPORT".equals(in.channel));
        if (path == null) return Decision.UNPROVEN_ORIGIN;
        Frame origin = path.get(0);
        for (Rule r : candidates)
            if (r.fingerprint.equals(in.fingerprint) && r.method.equals(origin.method) && r.bci == origin.bci
                    && matchesCallers(r, path))
                return Decision.WOULD_SUPPRESS;
        return Decision.UNCLASSIFIED_SITE;
    }

    /**
     * A registered Goal is a separate origin from the Mob class hierarchy. Only an
     * audited terminal call in its actual tick is eligible; the next frame must
     * be the vanilla WrappedGoal tick dispatch. No arbitrary helper or callback.
     */
    static Decision evaluateGoal(List<Rule> rules, Input in) {
        if (!in.protectedTick) return Decision.OUTSIDE_PROTECTED_TICK;
        if ("SELF_TELEPORT".equals(in.channel) || !CHANNELS.contains(in.channel)) return Decision.UNSUPPORTED_CHANNEL;
        if ("ENTITY_SPAWN".equals(in.channel) && !"PROJECTILE_OWNER".equals(in.relation)
                        && !"AUDITED_CASTER".equals(in.relation)
                || "ENTITY_SOUND".equals(in.channel) && !"SAME_ENTITY".equals(in.relation)
                || "PARTICLE".equals(in.channel) && !"SCOPED_CANDIDATE".equals(in.relation))
            return Decision.UNPROVEN_OWNER;
        var candidates = rules.stream().filter(r -> r.channel.equals(in.channel)
                && r.id.equals(in.id) && r.actor.equals(in.actor) && r.callers.isEmpty()).toList();
        if (candidates.isEmpty()) return Decision.UNCLASSIFIED_EFFECT;
        if (candidates.stream().noneMatch(r -> r.fingerprint.equals(in.fingerprint)))
            return Decision.UNVERIFIED_VERSION;
        int i = 0;
        while (i < in.frames.size() && effectHook(in.frames.get(i))) i++;
        if (i + 1 >= in.frames.size()) return Decision.UNPROVEN_ORIGIN;
        Frame origin = in.frames.get(i), dispatch = in.frames.get(i + 1);
        if (!origin.owner.equals(in.actor) || !Set.of("tick", "m_8037_").contains(origin.method)
                || !goalDispatch(dispatch)) return Decision.UNPROVEN_ORIGIN;
        return candidates.stream().anyMatch(r -> r.fingerprint.equals(in.fingerprint)
                && r.method.equals(origin.method) && r.bci == origin.bci)
                ? Decision.WOULD_SUPPRESS : Decision.UNCLASSIFIED_SITE;
    }

    /** A transient, explicitly audited visual spawn has no owner field. The
     * actual spawn class and native actor must both be exact, with contiguous
     * terminal and caller frames and the original protected tick dispatch.
     * The terminal frame is either the spawn class's static helper or the
     * actor's own helper. The runtime marks only exact helper/actor classes
     * as hierarchy for these frames. No general SCOPED_CANDIDATE permission. */
    static boolean visualOrigin(List<Frame> frames, String actor, String helper,
                                String terminalMethod, int terminalBci, String callerMethod, int callerBci) {
        int i = 0;
        while (i < frames.size() && effectHook(frames.get(i))) i++;
        if (i + 1 >= frames.size()) return false;
        Frame terminal = frames.get(i), caller = frames.get(i + 1);
        if (!terminal.hierarchy || !caller.hierarchy || !terminal.owner.equals(helper)
                || !terminal.method.equals(terminalMethod) || terminal.bci != terminalBci
                || !caller.owner.equals(actor) || !caller.method.equals(callerMethod) || caller.bci != callerBci)
            return false;
        return directOrigin(frames.subList(i + 1, frames.size()), actor, false) != null;
    }

    private static boolean goalDispatch(Frame frame) {
        return frame.owner.equals("net.minecraft.world.entity.ai.goal.WrappedGoal")
                && (Set.of("tick", "m_8037_").contains(frame.method)
                || frame.method.startsWith("tick$mixinextras$wrapped$")
                || frame.method.startsWith("m_8037_$mixinextras$wrapped$"));
    }

    /** Independent of the existing movement/particle/projectile suppression predicate. */
    private static boolean matchesCallers(Rule rule, List<Frame> path) {
        if (path.size() <= rule.callers.size()) return false;
        for (int i = 0; i < rule.callers.size(); i++) {
            Site site = rule.callers.get(i);
            Frame actual = path.get(i + 1);
            if (!actual.owner.equals(rule.actor) || !actual.method.equals(site.method)
                    || actual.bci != site.bci) return false;
        }
        return true;
    }

    private static List<Frame> directOrigin(List<Frame> frames, String actor, boolean teleport) {
        List<Frame> path = new ArrayList<>();
        for (Frame f : frames) {
            if (path.isEmpty()) {
                if (effectHook(f) || teleport && teleportHook(f)) continue;
                if (!f.hierarchy || !f.owner.equals(actor)) return null;
                path.add(f);
            } else {
                if (dispatch(f)) return path;
                if (!f.hierarchy || f.method.contains("handler$") || f.method.contains("wrapOperation$")
                        || f.method.contains("redirect$") || f.method.contains("mixinextras$")) return null;
                path.add(f);
            }
        }
        return null;
    }

    private static boolean teleportHook(Frame f) {
        return f.owner.equals(ENTITY) && (f.method.contains("efpi$independentTeleport")
                || f.method.equals("teleportTo") || f.method.equals("m_6021_"));
    }

    private static boolean effectHook(Frame f) {
        String owner = f.owner, method = f.method;
        if (owner.equals(PACKAGE + "ExecutionEffectDiagnostics")
                || owner.equals(PACKAGE + "ExecutionIndependentActions")) return true;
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

