package dev.nire9734.epicfightposture.animation.registry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Server-visible bind skeleton, independent of entity names and humanoid subclasses. */
public record SkeletonProfile(String fingerprint, List<Bone> bones) {
    public record Bone(int id, String name, String parent, List<Float> bindLocal) {
        public Bone {
            if (id < 0 || name == null || name.isBlank()) throw new IllegalArgumentException("invalid joint");
            bindLocal = List.copyOf(bindLocal);
            if (bindLocal.size() != 16 || bindLocal.stream().anyMatch(v -> !Float.isFinite(v)))
                throw new IllegalArgumentException("invalid bind matrix");
        }
    }

    public SkeletonProfile {
        bones = bones.stream().sorted(Comparator.comparing(Bone::name)).toList();
        if (bones.isEmpty() || bones.size() > 512) throw new IllegalArgumentException("joint count");
        Map<String, Bone> byName = new HashMap<>();
        Set<Integer> ids = new HashSet<>();
        int roots = 0;
        for (Bone bone : bones) {
            if (byName.put(bone.name(), bone) != null || !ids.add(bone.id()) || bone.id() >= bones.size())
                throw new IllegalArgumentException("duplicate or invalid joint");
            if (bone.parent() == null) roots++;
        }
        if (roots != 1) throw new IllegalArgumentException("root count");
        for (Bone bone : bones) {
            Set<String> seen = new HashSet<>();
            for (Bone current = bone; current.parent() != null;) {
                if (!seen.add(current.name())) throw new IllegalArgumentException("cycle");
                current = byName.get(current.parent());
                if (current == null) throw new IllegalArgumentException("missing parent");
            }
        }
        if (!fingerprint.equals(hash(bones))) throw new IllegalArgumentException("fingerprint mismatch");
    }

    public static SkeletonProfile of(List<Bone> bones) {
        var ordered = bones.stream().sorted(Comparator.comparing(Bone::name)).toList();
        return new SkeletonProfile(hash(ordered), ordered);
    }

    private static String hash(List<Bone> ordered) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Bone bone : ordered) {
                put(digest, Integer.toString(bone.id()));
                put(digest, bone.name());
                put(digest, bone.parent() == null ? "" : bone.parent());
                for (float v : bone.bindLocal()) put(digest, Integer.toHexString(Float.floatToIntBits(v)));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void put(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(new byte[]{(byte)(bytes.length >>> 24), (byte)(bytes.length >>> 16),
                (byte)(bytes.length >>> 8), (byte)bytes.length});
        digest.update(bytes);
    }
}
