package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** One feature set per unique skeleton, NOT per entity or clip. Recreate on snapshot revision. */
public final class SkeletonMatchIndex {
    public record Search(long inventoryGeneration, int indexedSkeletons, int structurallyFiltered,
                         List<SkeletonMatcher.Match> assessments) {
        public Search { assessments=List.copyOf(assessments); }
        public List<SkeletonMatcher.Match> candidates() {
            return assessments.stream().filter(SkeletonMatcher.Match::fullSourceMapping).toList();
        }
    }
    private final long generation;
    private final NavigableMap<Integer,List<SkeletonFeatures>> byCount=new TreeMap<>();
    private final Map<String,SkeletonFeatures> byFingerprint=new HashMap<>();

    public SkeletonMatchIndex(AnimationAssetRegistry.Snapshot inventory) {
        generation=inventory.generation();
        // Include reference skeletons associated with registered animation assets only.
        // Observed target-only skeletons do not become source candidates.
        var ids=new TreeSet<String>();
        inventory.assets().values().forEach(asset->ids.add(asset.skeleton()));
        for(String id:ids) {
            var profile=inventory.skeletons().get(id);
            if(profile==null) continue;
            var f=SkeletonFeatures.of(profile);
            byFingerprint.put(id,f);
            byCount.computeIfAbsent(f.jointCount(),ignored->new ArrayList<>()).add(f);
        }
    }
    public Search search(SkeletonProfile target) {
        var t=byFingerprint.get(target.fingerprint());
        if(t==null)t=SkeletonFeatures.of(target);
        int count=t.jointCount(), examined=0;
        List<SkeletonMatcher.Match> results=new ArrayList<>();
        int low=(int)Math.ceil(.70*count-1e-9), high=(int)Math.floor(count/.70+1e-9);
        for(var bucket:byCount.subMap(low,true,high,true).values()) {
            for(var s:bucket) if(SkeletonMatcher.structurallyPlausible(s,t)) {
                examined++;
                results.add(SkeletonMatcher.compare(s,t));
            }
        }
        results.sort(Comparator.comparingInt((SkeletonMatcher.Match m)->m.status()==SkeletonMatcher.Status.EXACT_BIND?0:m.fullSourceMapping()?1:2)
                .thenComparing(Comparator.comparingDouble(SkeletonMatcher.Match::score).reversed())
                .thenComparing(SkeletonMatcher.Match::source));
        return new Search(generation,byFingerprint.size(),byFingerprint.size()-examined,results);
    }
}
