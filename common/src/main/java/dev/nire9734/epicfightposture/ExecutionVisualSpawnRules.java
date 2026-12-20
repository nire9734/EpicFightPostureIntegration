package dev.nire9734.epicfightposture;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Exact source admission for newly constructed disposable visual entities.
 * Independent of projectile/caster ownership. No general ownerless spawn permission. */
final class ExecutionVisualSpawnRules {
    private static final String RESOURCE = "/efpi/attack_visual_spawns.txt";
    private static final int MAX_BYTES = 128 * 1024;
    record Rule(String id, String entity, String entityHash, String actor, String actorHash,
                String helper, String terminalMethod, int terminalBci, String callerMethod, int callerBci) {}
    private static final List<Rule> RULES = load(RESOURCE);
    private static final List<Rule> LATE_OWNER = load("/efpi/attack_late_owner_spawns.txt");
    private static final List<Rule> HELPER_PARTICLES = load("/efpi/attack_helper_particles.txt");

    // Same strict two-frame format, separate capability lists. A visual rule
    // is never authorization to suppress a damaging, unowned projectile.
    static List<Rule> lateOwnerRules() { return LATE_OWNER; }
    static List<Rule> helperParticleRules() { return HELPER_PARTICLES; }

    static List<Rule> rules() { return RULES; }

    static List<Rule> candidates(String id, Class<?> entity, Class<?> actor) {
        return candidates(RULES, id, entity, actor);
    }

    static List<Rule> candidates(List<Rule> rules, String id, Class<?> subject, Class<?> actor) {
        if (rules.stream().noneMatch(r -> r.id.equals(id) && r.entity.equals(subject.getName())
                && r.actor.equals(actor.getName()))) return List.of();
        return select(rules, id, subject.getName(), ExecutionEffectRules.rawFingerprint(subject),
                actor.getName(), ExecutionEffectRules.rawFingerprint(actor));
    }

    static List<Rule> select(List<Rule> rules, String id, String entity, String entityHash,
                             String actor, String actorHash) {
        return rules.stream().filter(r -> r.id.equals(id) && r.entity.equals(entity)
                && r.actor.equals(actor) && r.entityHash.equals(entityHash)
                && r.actorHash.equals(actorHash)).toList();
    }

    static boolean matches(List<Rule> candidates, boolean protectedTick, List<ExecutionEffectPolicy.Frame> frames) {
        return protectedTick && candidates.stream().anyMatch(r -> ExecutionEffectPolicy.visualOrigin(frames,
                r.actor, r.helper, r.terminalMethod, r.terminalBci, r.callerMethod, r.callerBci));
    }

    static List<Rule> parse(Reader input) throws IOException {
        var result = new ArrayList<Rule>();
        var seen = new HashSet<Rule>();
        BufferedReader reader = new BufferedReader(input);
        for (String line; (line = reader.readLine()) != null;) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            if (p.length != 10 || result.size() >= 512
                    || !p[0].matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                    || !className(p[1]) || !className(p[3])
                    || !p[2].matches("[0-9a-f]{64}") || !p[4].matches("[0-9a-f]{64}")
                    || !(p[5].equals(p[1]) || p[5].equals(p[3]))
                    || !method(p[6]) || !method(p[8])
                    || !p[7].matches("[0-9]{1,5}") || !p[9].matches("[0-9]{1,5}")) return List.of();
            int terminal = Integer.parseInt(p[7]), caller = Integer.parseInt(p[9]);
            if (terminal > 65535 || caller > 65535) return List.of();
            var row = new Rule(p[0], p[1], p[2], p[3], p[4], p[5], p[6], terminal, p[8], caller);
            if (!seen.add(row)) return List.of();
            result.add(row);
        }
        return List.copyOf(result);
    }

    private static boolean className(String input) { return input.matches("[a-zA-Z_$][a-zA-Z0-9_$.]+"); }
    private static boolean method(String input) { return input.matches("[a-zA-Z_$][a-zA-Z0-9_$]*"); }

    private static List<Rule> load(String resource) {
        try (InputStream stream = ExecutionVisualSpawnRules.class.getResourceAsStream(resource)) {
            if (stream == null) return List.of();
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) return List.of();
            return parse(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException | LinkageError failure) {
            return List.of();
        }
    }

    private ExecutionVisualSpawnRules() {}
}
