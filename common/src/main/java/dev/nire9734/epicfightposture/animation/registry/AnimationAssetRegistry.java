package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Inventory only. Evidence of a role is not proof of retargetability or safe playback. */
public final class AnimationAssetRegistry {
    public enum Action { GUARD_BREAK, EXECUTION, ASSASSINATION }
    public enum Evidence { EF_DECLARED, EFPI_DECLARED, CE_REGISTERED_PAIR, PATCH_OBSERVED }
    public record Asset(String id, String skeleton, String animationClass) {}
    // Entity namespace, animation namespace and patch implementation are distinct provenance.
    // None of them alone establishes copyright ownership or a reuse permission.
    public record Source(String entityId, String patchClass, String skeleton) {}
    public record Role(String assetId, Action action, Evidence evidence, Source source) {}
    public record Pair(String typeId, Action action, String attackerId, String victimId,
                       double x, double y, double z, float yaw, int ticks) {
        public Pair {
            if (action == Action.GUARD_BREAK || !Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(z) || !Float.isFinite(yaw) || ticks <= 0)
                throw new IllegalArgumentException("invalid pair");
        }
    }
    public record Snapshot(long generation, Map<String, SkeletonProfile> skeletons,
                           Map<String, Asset> assets, List<Role> roles, List<Pair> pairs,
                           boolean inventoryComplete, int rejected) {
        public List<Role> candidates(Action action, String sourceSkeleton) {
            return roles.stream().filter(r -> r.action() == action)
                    .filter(r -> assets.get(r.assetId()).skeleton().equals(sourceSkeleton)).toList();
        }
    }

    private final long generation;
    private final Map<String, SkeletonProfile> skeletons = new TreeMap<>();
    private final Map<String, Asset> assets = new TreeMap<>();
    private final Set<Role> roles = new HashSet<>();
    private final Set<Pair> pairs = new HashSet<>();
    private boolean inventoryComplete;
    private int rejected;

    public AnimationAssetRegistry(long generation) { this.generation = generation; }

    public synchronized void addSkeleton(SkeletonProfile skeleton) {
        skeletons.putIfAbsent(skeleton.fingerprint(), skeleton);
    }

    public synchronized boolean addAsset(Asset asset, SkeletonProfile skeleton) {
        if (!asset.skeleton().equals(skeleton.fingerprint())) return false;
        Asset previous = assets.get(asset.id());
        if (previous != null && !previous.equals(asset)) return false;
        addSkeleton(skeleton);
        assets.putIfAbsent(asset.id(), asset);
        return true;
    }

    public synchronized boolean addGuardBreak(String id, Evidence evidence, Source source) {
        Asset asset = assets.get(id);
        if (asset == null || evidence == Evidence.CE_REGISTERED_PAIR) return false;
        if (evidence == Evidence.PATCH_OBSERVED && (source == null
                || !skeletons.containsKey(source.skeleton())
                || !asset.skeleton().equals(source.skeleton()))) return false;
        roles.add(new Role(id, Action.GUARD_BREAK, evidence, source));
        return true;
    }

    public synchronized boolean addPair(Pair pair) {
        if (!assets.containsKey(pair.attackerId()) || !assets.containsKey(pair.victimId())) return false;
        pairs.add(pair);
        roles.add(new Role(pair.victimId(), pair.action(), Evidence.CE_REGISTERED_PAIR, null));
        return true;
    }

    public synchronized void finishInventory(boolean complete) { inventoryComplete = complete; }
    public synchronized void reject() { rejected++; }

    public synchronized Snapshot snapshot() {
        return new Snapshot(generation, Map.copyOf(skeletons), Map.copyOf(assets),
                roles.stream().sorted(Comparator.comparing(Role::toString)).toList(),
                pairs.stream().sorted(Comparator.comparing(Pair::toString)).toList(), inventoryComplete, rejected);
    }
}
