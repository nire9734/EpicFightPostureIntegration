package dev.nire9734.epicfightposture;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.HashSet;

/** Exact, audited attack particle IDs. No guessing by particle name or owning mod. */
final class ExecutionAttackParticles {
    private static final String DATA = "/efpi/attack_particles.txt";
    private static final Set<String> IDS = read();

    static boolean matches(String id) { return IDS.contains(id); }

    private static Set<String> read() {
        try (var stream = ExecutionAttackParticles.class.getResourceAsStream(DATA)) {
            if (stream == null) return Set.of();
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                Set<String> ids = new HashSet<>();
                for (String line; (line = reader.readLine()) != null;) {
                    line = line.strip();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) ids.add(line);
                }
                return Set.copyOf(ids);
            }
        } catch (java.io.IOException | RuntimeException failure) {
            HookGuard.report("execution attack particle rules", failure);
            return Set.of();
        }
    }

    private ExecutionAttackParticles() {}
}
