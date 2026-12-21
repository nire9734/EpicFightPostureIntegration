package dev.nire9734.epicfightposture;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

/** One server-tick batch; identity, not position or entity type, proves ownership. */
final class GuardBreakSoundBatch<T> {
    private final Map<T, Boolean> confirmed = new IdentityHashMap<>();
    private final Set<T> nativeSounds = Collections.newSetFromMap(new IdentityHashMap<>());

    void confirm(T entity, boolean boss) {
        confirmed.putIfAbsent(entity, boss);
    }

    void observeNative(T entity) {
        nativeSounds.add(entity);
    }

    Map<T, Boolean> drain() {
        Map<T, Boolean> result = new IdentityHashMap<>(confirmed);
        result.keySet().removeIf(nativeSounds::contains);
        confirmed.clear();
        nativeSounds.clear();
        return result;
    }

    static boolean isBoss(boolean forgeTag, boolean commonTag, boolean bossPatch) {
        return forgeTag || commonTag || bossPatch;
    }
}
