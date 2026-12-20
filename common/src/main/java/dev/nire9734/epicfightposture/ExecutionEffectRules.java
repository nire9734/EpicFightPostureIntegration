package dev.nire9734.epicfightposture;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;

/** Bundled, exact audited attack rules. Reject malformed or oversized rule sets. */
final class ExecutionEffectRules {
    private static final String RESOURCE = "/efpi/attack_effect_candidates.txt";
    private static final int MAX_BYTES = 512 * 1024;
    private static final List<ExecutionEffectPolicy.Rule> RULES = load();

    private static final ClassValue<String> FINGERPRINT = new ClassValue<>() {
        @Override protected String computeValue(Class<?> type) {
            try (InputStream stream = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
                if (stream == null) return "";
                byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) return "";
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            } catch (Exception | LinkageError failure) {
                return "";
            }
        }
    };

    static List<ExecutionEffectPolicy.Rule> rules() { return RULES; }

    static String fingerprint(String channel, String id, Class<?> actor) {
        return ExecutionEffectPolicy.needsFingerprint(RULES, channel, id, actor.getName())
                ? FINGERPRINT.get(actor) : "";
    }

    static String rawFingerprint(Class<?> type) { return FINGERPRINT.get(type); }

    private static List<ExecutionEffectPolicy.Rule> load() {
        try (InputStream stream = ExecutionEffectRules.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) return List.of();
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) return List.of();
            return parse(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException | LinkageError failure) {
            return List.of();
        }
    }

    static List<ExecutionEffectPolicy.Rule> parse(Reader input) throws IOException {
        List<ExecutionEffectPolicy.Rule> rows = new ArrayList<>();
        var seen = new HashSet<ExecutionEffectPolicy.Rule>();
        BufferedReader reader = new BufferedReader(input);
        for (String line; (line = reader.readLine()) != null;) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            if ((p.length != 6 && p.length != 7) || rows.size() >= 1024
                    || !p[0].matches("ENTITY_SOUND|PARTICLE|ENTITY_SPAWN|SELF_TELEPORT")
                    || !p[1].matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                    || !p[2].matches("[a-zA-Z_$][a-zA-Z0-9_$.]+")
                    || !p[3].matches("[0-9a-f]{64}")
                    || !p[4].matches("[a-zA-Z_$][a-zA-Z0-9_$]*")
                    || !p[5].matches("[0-9]{1,5}")) return List.of();
            int bci = Integer.parseInt(p[5]);
            if (bci > 65535) return List.of();
            var callers = new ArrayList<ExecutionEffectPolicy.Site>();
            if (p.length == 7) {
                String[] sites = p[6].split(",", -1);
                if (sites.length > 4) return List.of();
                for (String site : sites) {
                    String[] fields = site.split(":", -1);
                    if (fields.length != 2 || !fields[0].matches("[a-zA-Z_$][a-zA-Z0-9_$]*")
                            || !fields[1].matches("[0-9]{1,5}")) return List.of();
                    int offset = Integer.parseInt(fields[1]);
                    if (offset > 65535) return List.of();
                    callers.add(new ExecutionEffectPolicy.Site(fields[0], offset));
                }
            }
            var rule = new ExecutionEffectPolicy.Rule(p[0], p[1], p[2], p[3], p[4], bci, callers);
            if (!seen.add(rule)) return List.of();
            rows.add(rule);
        }
        return List.copyOf(rows);
    }

    private ExecutionEffectRules() {}
}

