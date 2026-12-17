package dev.nire9734.epicfightposture;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** The existing settings wire format, measured before publishing a candidate. */
public final class ServerSettingsBudget {
    public static final int MAX_BLACKLIST_IDS = 8192;
    public static final int MAX_MOD_IDS = 2048;
    public static final int MAX_MOD_ID_LENGTH = 128;
    public static final int MAX_ID_LENGTH = 32767;
    // Forge ClientboundCustomPayloadPacket data limit, with room for SimpleChannel discriminator.
    public static final int FORGE_LIMIT = 1_048_576 - 16;
    // EFPI application cap for NeoForge's split payload path. Not a vanilla 1 MiB limit.
    // Below the 2 MiB compressed-packet limit, including generous framing headroom.
    public static final int NEOFORGE_LIMIT = 2_000_000;
    public static int varIntSize(int value) {
        int bytes = 1;
        while ((value & ~0x7f) != 0) { value >>>= 7; bytes++; }
        return bytes;
    }
    public static int utfSize(String text, int maxChars) {
        if (text == null || text.length() > maxChars) throw new IllegalArgumentException("string length exceeds " + maxChars);
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > 3L * maxChars) throw new IllegalArgumentException("UTF-8 length exceeds " + maxChars);
        return varIntSize(bytes) + bytes;
    }
    public static void count(String field, Collection<?> values, int maximum) {
        if (values.size() > maximum) throw new IllegalArgumentException(field + " count exceeds " + maximum);
    }
    public static IllegalArgumentException invalid(String field, String raw) {
        String value = raw == null ? "<null>" : raw.substring(0, Math.min(100, raw.length()));
        return new IllegalArgumentException(field + ": invalid entry " + value);
    }
    public static Set<String> namespaces(List<? extends String> raw, String field) {
        count(field, raw, MAX_MOD_IDS);
        java.util.HashSet<String> parsed = new java.util.HashSet<>();
        for (String entry : raw) {
            String value = entry == null ? "" : entry.trim();
            if (!value.matches("[a-z0-9_.-]+") || value.length() > MAX_MOD_ID_LENGTH) throw invalid(field, entry);
            parsed.add(value);
        }
        return Set.copyOf(parsed);
    }
    /** Canonical entity identifier; reject empty paths and overlong server-only override IDs too. */
    public static void entityId(Object id, String field) {
        String value = id.toString();
        if (!value.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw invalid(field, value);
        utfSize(value, MAX_ID_LENGTH);
    }
    public static void finite(String field, double value, double low, double high) {
        if (!Double.isFinite(value) || value < low || value > high) throw invalid(field, Double.toString(value));
    }
    public static long validate(Collection<?> blacklist, Set<String> allow, Set<String> deny,
                                double range, int limit) {
        if (range != 0D) finite("execution_range_multiplier", range, .5D, 2D);
        count("entity_blacklist", blacklist, MAX_BLACKLIST_IDS);
        count("mod_allowlist", allow, MAX_MOD_IDS);
        count("mod_denylist", deny, MAX_MOD_IDS);
        long size = 13L + varIntSize(blacklist.size()) + varIntSize(allow.size()) + varIntSize(deny.size());
        for (Object id : blacklist) {
            entityId(id, "entity_blacklist");
            size += utfSize(id.toString(), MAX_ID_LENGTH);
        }
        for (Set<String> ids : List.of(allow, deny)) {
            for (String id : ids) {
                if (!id.matches("[a-z0-9_.-]+")) throw invalid("mod namespace", id);
                size += utfSize(id, MAX_MOD_ID_LENGTH);
            }
        }
        if (size > limit) throw new IllegalArgumentException("settings payload " + size + " exceeds " + limit + " bytes");
        return size;
    }
    private ServerSettingsBudget() {}
}
