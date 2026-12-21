package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Inventory only. Evidence of a role is not proof of retargetability or safe playback. */
public final class AnimationAssetRegistry {
    public enum Action { GUARD_BREAK, EXECUTION, ASSASSINATION }
    public enum Evidence { EF_DECLARED, EFPI_DECLARED, CE_REGISTERED_PAIR, CE_OBSERVED_PAIR, PATCH_OBSERVED }
    public record Asset(String id, String skeleton, String animationClass) {}
    // Entity namespace, animation namespace and patch implementation are distinct provenance.
    // None of them alone establishes copyright ownership or a reuse permission.
    public record Source(String entityId, String patchClass, String skeleton) {}
    public record Role(String assetId, Action action, Evidence evidence, Source source) {}
    public record Pair(String typeId, Action action, String attackerId, String victimId,
                       double x, double y, double z, float yaw, int ticks) {
        public Pair {
            if (action == null || action == Action.GUARD_BREAK || typeId == null || typeId.isBlank()
                    || attackerId == null || attackerId.isBlank() || victimId == null || victimId.isBlank() || !Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(z) || !Float.isFinite(yaw) || ticks <= 0)
                throw new IllegalArgumentException("invalid pair");
        }
    }
    /** A resolved native choice, not a stable CE registry key or a reusable Type. */
    public record ObservedPair(Action action, String attackerId, String victimId,
                               double x, double y, double z, float yaw, int ticks,
                               Source attackerSource, Source victimSource) {
        public ObservedPair {
            if (action == null || action == Action.GUARD_BREAK || attackerId == null || attackerId.isBlank()
                    || victimId == null || victimId.isBlank() || !Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(z) || !Float.isFinite(yaw) || ticks <= 0
                    || attackerSource == null || victimSource == null)
                throw new IllegalArgumentException("invalid observed pair");
        }
    }
    public record Snapshot(long generation, Map<String, SkeletonProfile> skeletons,
                           Map<String, Asset> assets, List<Role> roles, List<Pair> pairs,
                           boolean inventoryComplete, int rejected, List<ObservedPair> observedPairs, long revision) {
        public Snapshot {
            skeletons = Map.copyOf(skeletons); assets = Map.copyOf(assets);
            roles = List.copyOf(roles); pairs = List.copyOf(pairs); observedPairs = List.copyOf(observedPairs);
        }
        public Snapshot(long generation, Map<String, SkeletonProfile> skeletons, Map<String, Asset> assets,
                        List<Role> roles, List<Pair> pairs, boolean inventoryComplete, int rejected) {
            this(generation, skeletons, assets, roles, pairs, inventoryComplete, rejected, List.of(), 0);
        }
        public List<Role> candidates(Action action, String sourceSkeleton) {
            return roles.stream().filter(r -> r.action() == action)
                    .filter(r -> assets.get(r.assetId()).skeleton().equals(sourceSkeleton)).toList();
        }
    }

    private final long generation;
    private final Map<String, SkeletonProfile> skeletons = new TreeMap<>();
    private final Map<String, Asset> assets = new TreeMap<>();
    private final Set<Role> roles = new HashSet<>();
    private record PairKey(Action action, String id) {}
    private final Map<PairKey,Pair> pairs = new HashMap<>();
    private final Set<ObservedPair> observedPairs = new HashSet<>();
    private static final int OBSERVATION_LIMIT = 4096;
    private long revision;
    private boolean inventoryComplete;
    private int rejected;

    public AnimationAssetRegistry(long generation) { this.generation = generation; }

    public synchronized void addSkeleton(SkeletonProfile skeleton) {
        if (skeletons.putIfAbsent(skeleton.fingerprint(), skeleton) == null) revision++;
    }

    public synchronized boolean addAsset(Asset asset, SkeletonProfile skeleton) {
        if (!asset.skeleton().equals(skeleton.fingerprint())) return false;
        Asset previous = assets.get(asset.id());
        if (previous != null && !previous.equals(asset)) return false;
        addSkeleton(skeleton);
        if (assets.putIfAbsent(asset.id(), asset) == null) revision++;
        return true;
    }

    public synchronized boolean addGuardBreak(String id, Evidence evidence, Source source) {
        Asset asset = assets.get(id);
        if (asset == null || evidence == null || evidence == Evidence.CE_REGISTERED_PAIR || evidence == Evidence.CE_OBSERVED_PAIR) return false;
        if (evidence == Evidence.PATCH_OBSERVED && (source == null
                || !skeletons.containsKey(source.skeleton())
                || !asset.skeleton().equals(source.skeleton()))) return false;
        if (roles.add(new Role(id, Action.GUARD_BREAK, evidence, source))) revision++;
        return true;
    }

    public synchronized boolean addPair(Pair pair) {
        if (!assets.containsKey(pair.attackerId()) || !assets.containsKey(pair.victimId())) return false;
        var key = new PairKey(pair.action(), pair.typeId());
        var previous = pairs.putIfAbsent(key, pair);
        if (previous != null && !previous.equals(pair)) return false;
        if (previous == null) revision++;
        if (roles.add(new Role(pair.victimId(), pair.action(), Evidence.CE_REGISTERED_PAIR, null))) revision++;
        return true;
    }

    public synchronized boolean addObservedPair(ObservedPair pair) {
        Asset attacker = assets.get(pair.attackerId()), victim = assets.get(pair.victimId());
        if (attacker == null || victim == null
                || !attacker.skeleton().equals(pair.attackerSource().skeleton())
                || !victim.skeleton().equals(pair.victimSource().skeleton())) return false;
        if (observedPairs.contains(pair)) return true;
        if (observedPairs.size() >= OBSERVATION_LIMIT) return false;
        observedPairs.add(pair);
        revision++;
        if (roles.add(new Role(pair.victimId(), pair.action(), Evidence.CE_OBSERVED_PAIR, pair.victimSource()))) revision++;
        return true;
    }

    public synchronized void finishInventory(boolean complete) {
        if (inventoryComplete != complete) revision++;
        inventoryComplete = complete;
    }
    public synchronized void reject() { rejected++; }
    public synchronized long revision() { return revision; }
    public synchronized boolean observationCapacity() { return observedPairs.size() < OBSERVATION_LIMIT; }

    public synchronized Snapshot snapshot() {
        return new Snapshot(generation, Map.copyOf(skeletons), Map.copyOf(assets),
                roles.stream().sorted(Comparator.comparing(Role::toString)).toList(),
                pairs.values().stream().sorted(Comparator.comparing(Pair::toString)).toList(), inventoryComplete, rejected,
                observedPairs.stream().sorted(Comparator.comparing(ObservedPair::toString)).toList(), revision);
    }
}
