package dev.nire9734.epicfightposture;

import java.util.HashSet;
import java.util.Set;

/** Bounded, process-local deduplication for the diagnostic build. No entity references. */
public final class PatchAdmissionDiagnostics {
    private static final int LIMIT = 4096;
    private static final Set<String> SEEN = new HashSet<>();

    public static synchronized boolean first(String key) {
        if (SEEN.size() >= LIMIT) return false;
        return SEEN.add(key);
    }

    private PatchAdmissionDiagnostics() {}
}
