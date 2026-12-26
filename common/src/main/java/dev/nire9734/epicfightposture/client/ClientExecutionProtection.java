package dev.nire9734.epicfightposture.client;

import java.util.UUID;
import dev.nire9734.epicfightposture.animation.registry.ExecutionVisualBinding;
import dev.nire9734.epicfightposture.ExecutionEffectTrace;
import java.util.concurrent.ConcurrentHashMap;

/** Server-confirmed visual/motion grant, independent of HUD broken state.
 * Ordered channel updates; short wall-clock expiry is a fail-open visual safety net.
 */
public final class ClientExecutionProtection {
    static final long TTL_NANOS = 2_000_000_000L;
    private static final int MAX_ENTRIES = 1024;
    private static final ConcurrentHashMap<Integer, Entry> ACTIVE = new ConcurrentHashMap<>();
    private record Entry(UUID uuid, long received, int reported, ExecutionEffectTrace trace, ExecutionVisualBinding visualBinding) {}

    public static void receive(int id, UUID uuid, boolean active) {
        receive(id, uuid, active, null, System.nanoTime());
    }

    public static void receive(int id,UUID uuid,boolean active,ExecutionVisualBinding binding){
        receive(id,uuid,active,binding,System.nanoTime());
    }

    static void receive(int id, UUID uuid, boolean active, long now) {
        receive(id,uuid,active,null,now);
    }

    static void receive(int id,UUID uuid,boolean active,ExecutionVisualBinding binding,long now){
        if (id < 0 || uuid == null) return;
        if (!active) { remove(id, uuid); return; }
        if (ACTIVE.size() >= MAX_ENTRIES) {
            ACTIVE.entrySet().removeIf(entry -> elapsed(entry.getValue(), now));
            if (ACTIVE.size() >= MAX_ENTRIES && !ACTIVE.containsKey(id)) return;
        }
        Entry old = ACTIVE.get(id);
        boolean retained = old != null && old.uuid().equals(uuid) && !elapsed(old, now);
        int reported = retained ? old.reported() : 0;
        ACTIVE.put(id, new Entry(uuid, now, reported, retained ? old.trace() : new ExecutionEffectTrace("client-unlinked"),binding));
    }

    public static boolean active(int id, UUID uuid) {
        return active(id, uuid, System.nanoTime());
    }

    static boolean active(int id, UUID uuid, long now) {
        Entry entry = ACTIVE.get(id);
        if (entry == null) return false;
        if (elapsed(entry, now)) {
            ACTIVE.remove(id, entry);
            return false;
        }
        return entry.uuid().equals(uuid);
    }

    private static boolean elapsed(Entry entry, long now) {
        long age = now - entry.received();
        return age < 0 || age >= TTL_NANOS;
    }

    public static boolean markReported(int id, UUID uuid, int flag) {
        Entry entry = ACTIVE.get(id);
        return entry != null && entry.uuid().equals(uuid) && (entry.reported() & flag) == 0
                && ACTIVE.replace(id, entry, new Entry(uuid, entry.received(), entry.reported() | flag, entry.trace(),entry.visualBinding()));
    }

    public static ExecutionEffectTrace effectTrace(int id, UUID uuid) {
        Entry entry = ACTIVE.get(id);
        return entry != null && entry.uuid().equals(uuid) && !elapsed(entry, System.nanoTime()) ? entry.trace() : null;
    }

    public static ExecutionVisualBinding visualBinding(int id,UUID uuid){
        return visualBinding(id,uuid,System.nanoTime());
    }
    static ExecutionVisualBinding visualBinding(int id,UUID uuid,long now){
        Entry entry=ACTIVE.get(id);
        return entry!=null&&entry.uuid().equals(uuid)&&!elapsed(entry,now)?entry.visualBinding():null;
    }

    public static boolean hasAny() { return !ACTIVE.isEmpty(); }

    public static void remove(int id, UUID uuid) {
        Entry entry = ACTIVE.get(id);
        if (entry != null && entry.uuid().equals(uuid)) ACTIVE.remove(id, entry);
    }

    public static void clear() { ACTIVE.clear(); }
    private ClientExecutionProtection() {}
}
