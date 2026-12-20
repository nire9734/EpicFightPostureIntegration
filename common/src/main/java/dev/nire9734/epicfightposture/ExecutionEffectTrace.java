package dev.nire9734.epicfightposture;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Diagnostic-only, bounded per execution/grant. No entity references. */
public final class ExecutionEffectTrace {
    static final int MAX_SAMPLES = 256, MAX_LINES = 48;
    private final String task;
    private final Map<String, Long> lastSample = new HashMap<>();
    private final Set<String> reported = new HashSet<>();
    private int samples;
    private boolean limitReported;

    public ExecutionEffectTrace(String task) { this.task = task; }
    String task() { return task; }

    // Sample at most once per effect/channel/context per tick, before walking the stack.
    synchronized boolean sample(String key, long tick) {
        if (samples >= MAX_SAMPLES || reported.size() >= MAX_LINES) return false;
        Long previous = lastSample.put(key, tick);
        if (previous != null && previous == tick) return false;
        samples++;
        return true;
    }

    synchronized boolean report(String signature) {
        return reported.size() < MAX_LINES && reported.add(signature);
    }

    synchronized boolean limitNotice() {
        if (limitReported || (samples < MAX_SAMPLES && reported.size() < MAX_LINES)) return false;
        limitReported = true;
        return true;
    }
}
