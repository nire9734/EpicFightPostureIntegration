package dev.nire9734.epicfightposture;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/** Ordinal semantics are valid only for audited original class bytes. No gameplay authority. */
public final class CataclysmDamageProbeVersion {
    private static final String SCYLLA = "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Scylla.Scylla_Entity";
    private static final Map<String, String> VERSIONS = Map.of(
            "b3f6ab7f051a8f8a8772177d59678e956d9098fd747e2091172f02bf115bd72b", "CAT_SCYLLA_331_HURT",
            "19586f14c26adf078b0312a05133c2999cdbccd82f449521e36d7bace89f0b48", "CAT_SCYLLA_333_HURT");
    private static final String UNKNOWN = "CAT_SCYLLA_UNVERIFIED_HURT";
    private static final ClassValue<String> VERSION = new ClassValue<>() {
        @Override protected String computeValue(Class<?> type) {
            if (!SCYLLA.equals(type.getName())) return UNKNOWN;
            try (InputStream stream = type.getResourceAsStream("/" + SCYLLA.replace('.', '/') + ".class")) {
                if (stream == null) return UNKNOWN;
                byte[] bytes = stream.readNBytes(512 * 1024 + 1);
                if (bytes.length > 512 * 1024) return UNKNOWN;
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                return VERSIONS.getOrDefault(hash, UNKNOWN);
            } catch (Exception | LinkageError failure) {
                return UNKNOWN;
            }
        }
    };
    public static String boundary(Class<?> type) { return VERSION.get(type); }
    public static boolean auditedScylla(Class<?> type) { return !UNKNOWN.equals(boundary(type)); }
    private CataclysmDamageProbeVersion() {}
}

