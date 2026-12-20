package dev.nire9734.epicfightposture.client;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class ClientPostureStore {
    private static final ConcurrentMap<Integer, Entry> STATES = new ConcurrentHashMap<>();

    /**
     * Stores a server snapshot. Malformed values (missing UUID, non-finite
     * numbers or a non-positive maximum) are dropped without touching the
     * existing entry; both loaders route their sync packets through here.
     */
    public static void update(int entityId, UUID uuid, float current, float max, boolean broken) {
        if (!isValid(uuid, current, max)) {
            return;
        }
        Entry prior = STATES.put(entityId, new Entry(uuid, current, max, broken));
        boolean wasBroken = prior != null && uuid.equals(prior.uuid) && prior.broken;
        if (broken != wasBroken) ClientSpecialPlaybackDiagnostics.sync(entityId, uuid, broken, true);
    }

    static boolean isValid(UUID uuid, float current, float max) {
        return uuid != null && Float.isFinite(current) && Float.isFinite(max) && max > 0.0F;
    }

    public static void remove(int entityId, UUID uuid) {
        Entry entry = STATES.get(entityId);
        if (entry != null && (uuid == null || uuid.equals(entry.uuid))) {
            if (STATES.remove(entityId, entry) && entry.broken)
                ClientSpecialPlaybackDiagnostics.sync(entityId, entry.uuid, false, false);
        }
    }

    public static Entry get(int entityId, UUID uuid) {
        Entry entry = STATES.get(entityId);
        return entry != null && uuid != null && uuid.equals(entry.uuid) ? entry : null;
    }

    public static void clear() {
        STATES.clear();
    }

    private ClientPostureStore() {}

    public static final class Entry {
        public final UUID uuid;
        public final float current;
        public final float max;
        public final boolean broken;

        Entry(UUID uuid, float current, float max, boolean broken) {
            this.uuid = uuid;
            this.current = current;
            this.max = max;
            this.broken = broken;
        }

        public float percent() {
            if (max <= 0.0F) return 0.0F;
            return Math.max(0.0F, Math.min(1.0F, current / max));
        }
    }
}

