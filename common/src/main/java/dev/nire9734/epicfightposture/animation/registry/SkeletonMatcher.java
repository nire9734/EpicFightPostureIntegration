package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Directional reference -> target structural assessment; never certifies playback. */
public final class SkeletonMatcher {
    public enum Status {
        EXACT_BIND, FULL_TOPOLOGY, EXTRA_TARGET_JOINTS, MISSING_SOURCE_JOINTS,
        AMBIGUOUS_MAPPING, STRUCTURE_MISMATCH, INVALID_GEOMETRY, INSUFFICIENT_DIMENSIONS
    }
    public record Match(String source, String target, Status status, double topologyScore,
                        double proportionScore, double axisScore, double directionScore, double layoutScore,
                        double scaleEstimate, double maxRelativeSegmentStretch,
                        boolean handednessMismatch, int zeroLengthMismatches, Map<String,String> correspondence,
                        int unmatchedSource, int unmatchedTarget, String reason) {
        public Match { correspondence=Map.copyOf(correspondence); }
        /** For subsequent clip-specific checks only. Not an eligibility verdict. */
        public boolean fullSourceMapping() {
            return status==Status.EXACT_BIND || status==Status.FULL_TOPOLOGY || status==Status.EXTRA_TARGET_JOINTS;
        }
        public boolean geometryReviewRequired() {
            return !fullSourceMapping() || handednessMismatch || zeroLengthMismatches > 0;
        }
        public double score() {
            if (!fullSourceMapping()) return 0;
            return .30*topologyScore+.35*proportionScore+.15*layoutScore+.10*directionScore+.10*axisScore;
        }
    }

    private SkeletonMatcher() {}

    /** Necessary, not sufficient, bounds for a parent-preserving full embedding in either direction. */
    static boolean structurallyPlausible(SkeletonFeatures a, SkeletonFeatures b) {
        SkeletonFeatures smaller=a.jointCount()<=b.jointCount()?a:b;
        SkeletonFeatures larger=smaller==a?b:a;
        // Deliberately conservative: distant/partially incompatible structures are deferred.
        return smaller.jointCount()/(double)larger.jointCount()>=.70
                && smaller.maxDepth()<=larger.maxDepth()
                && smaller.leaves()<=larger.leaves()
                && smaller.maxBranching()<=larger.maxBranching();
    }

    public static Match compare(SkeletonFeatures source,SkeletonFeatures target) {
        Objects.requireNonNull(source); Objects.requireNonNull(target);
        if (!source.geometryValid() || !target.geometryValid())
            return failure(source,target,Status.INVALID_GEOMETRY,"non-affine, singular or unbounded bind transform");
        if (!structurallyPlausible(source,target))
            return failure(source,target,Status.STRUCTURE_MISMATCH,"joint/depth/branch/leaf bounds");
        boolean reverse=source.jointCount()>target.jointCount();
        SkeletonFeatures a=reverse?target:source, b=reverse?source:target;
        boolean sameTree=a.topology().equals(b.topology());
        Map<String,String> map=new TreeMap<>();
        boolean success=mapTree(a,b,a.root(),b.root(),sameTree,map);
        if (!success) return failure(source,target,sameTree?Status.AMBIGUOUS_MAPPING:Status.STRUCTURE_MISMATCH,
                sameTree?"symmetric or conflicting unnamed branches":"no unambiguous parent-preserving named embedding");
        if(reverse) {
            Map<String,String> flipped=new TreeMap<>();
            map.forEach((k,v)->flipped.put(v,k)); map=flipped;
        }
        return geometry(source,target,map,reverse);
    }

    private static boolean mapTree(SkeletonFeatures a,SkeletonFeatures b,String from,String to,
                                   boolean sameTree,Map<String,String> result) {
        var x=a.node(from); var y=b.node(to);
        if(x.children().size()>y.children().size()) return false;
        if(sameTree && !x.shape().equals(y.shape())) return false;
        result.put(from,to);
        Map<String,String> matched=new TreeMap<>();
        Set<String> used=new HashSet<>();
        // Literal sibling identity precedes normalized aliases; never use ID/iteration ordering.
        for(String left:x.children()) if(y.children().contains(left)) {
            if(sameTree && !a.node(left).shape().equals(b.node(left).shape())) return false;
            matched.put(left,left); used.add(left);
        }
        Map<String,List<String>> sourceNames=aliases(x.children()), targetNames=aliases(y.children());
        for(String left:x.children()) {
            if(matched.containsKey(left)) continue;
            String key=normalize(left);
            var sourceAliases=sourceNames.getOrDefault(key,List.of());
            var targetAliases=targetNames.getOrDefault(key,List.of());
            if(!key.isEmpty() && sourceAliases.size()==1 && targetAliases.size()==1) {
                String right=targetAliases.get(0);
                if(used.contains(right) || (sameTree && !a.node(left).shape().equals(b.node(right).shape()))) return false;
                matched.put(left,right); used.add(right);
            }
        }
        for(String left:x.children()) {
            if(matched.containsKey(left)) continue;
            // Different names: only uniquely shaped remaining sibling branches in identical trees.
            if(!sameTree) return false;
            String signature=a.node(left).shape();
            var available=y.children().stream().filter(n->!used.contains(n) && b.node(n).shape().equals(signature)).toList();
            long remaining=x.children().stream().filter(n->!matched.containsKey(n) && a.node(n).shape().equals(signature)).count();
            if(remaining!=1 || available.size()!=1) return false;
            String right=available.get(0); matched.put(left,right); used.add(right);
        }
        for(var entry:matched.entrySet()) if(!mapTree(a,b,entry.getKey(),entry.getValue(),sameTree,result)) return false;
        return true;
    }
    private static Map<String,List<String>> aliases(List<String> names) {
        Map<String,List<String>> groups=new HashMap<>();
        for(String name:names)groups.computeIfAbsent(normalize(name),ignored->new ArrayList<>()).add(name);
        return groups;
    }
    private static String normalize(String name) {
        StringBuilder key=new StringBuilder();
        name.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(key::appendCodePoint);
        return key.toString();
    }
    private static Match geometry(SkeletonFeatures s,SkeletonFeatures t,Map<String,String> map,boolean reverse) {
        List<Double> logs=new ArrayList<>();
        double axis=0,direction=0;
        int directions=0, zeroMismatch=0;
        boolean handedness=false;
        double sourceEps=Math.max(1e-9,s.extent()*1e-7), targetEps=Math.max(1e-9,t.extent()*1e-7);
        for(var entry:map.entrySet()) {
            var a=s.node(entry.getKey()); var b=t.node(entry.getValue());
            var x=a.localBasis(); var y=b.localBasis();
            handedness |= Math.signum(x.normalizedDeterminant())!=Math.signum(y.normalizedDeterminant());
            axis+=(similarDirection(x.x(),y.x())+similarDirection(x.y(),y.y())+similarDirection(x.z(),y.z()))/3;
            if(a.parent()==null) continue;
            double l=a.edge().length(), r=b.edge().length();
            if(l<=sourceEps && r<=targetEps) continue; // colocated helper joints
            if(l<=sourceEps || r<=targetEps) {zeroMismatch++;continue;}
            logs.add(Math.log(r/l));
            direction+=similarDirection(a.edge(),b.edge()); directions++;
        }
        if(logs.isEmpty()) return failure(s,t,Status.INSUFFICIENT_DIMENSIONS,"no measurable corresponding segments");
        Collections.sort(logs);
        int middle=logs.size()/2;
        double median=logs.size()%2==1?logs.get(middle):(logs.get(middle-1)+logs.get(middle))/2;
        double totalError=0,maxError=0;
        for(double log:logs){double e=Math.abs(log-median);totalError+=e;maxError=Math.max(maxError,e);}
        int segments=logs.size()+zeroMismatch;
        // Relative scale, not absolute height, is the primary proportion metric; worst error stays visible.
        double proportions=Math.exp(-totalError/logs.size())*logs.size()/segments;
        double topology=map.size()/(double)Math.max(s.jointCount(),t.jointCount());
        Status status=reverse?Status.MISSING_SOURCE_JOINTS
                :s.fingerprint().equals(t.fingerprint())?Status.EXACT_BIND
                :s.jointCount()==t.jointCount()?Status.FULL_TOPOLOGY:Status.EXTRA_TARGET_JOINTS;
        double scale=Math.exp(median), layoutError=0;
        double extent=0;
        for(var entry:map.entrySet()) extent=Math.max(extent,s.node(entry.getKey()).position().length());
        for(var entry:map.entrySet()) {
            var original=s.node(entry.getKey()).position();
            var adapted=t.node(entry.getValue()).position().scale(1/scale);
            layoutError+=original.add(adapted.scale(-1)).length()/Math.max(sourceEps,extent);
        }
        double layout=Math.exp(-layoutError/map.size());
        return new Match(s.fingerprint(),t.fingerprint(),status,topology,proportions,
                axis/map.size(),direction/(directions+zeroMismatch),layout,scale,
                Math.exp(maxError),handedness,zeroMismatch,map,
                s.jointCount()-map.size(),t.jointCount()-map.size(),
                reverse?"source joints missing: requires clip-specific validation":"structural correspondence only; playback unverified");
    }
    private static double similarDirection(SkeletonFeatures.Vec a,SkeletonFeatures.Vec b) {
        return (1+Math.max(-1,Math.min(1,a.unit().dot(b.unit()))))/2;
    }
    private static Match failure(SkeletonFeatures s,SkeletonFeatures t,Status status,String reason) {
        return new Match(s.fingerprint(),t.fingerprint(),status,s.topology().equals(t.topology())?1:0,0,0,0,0,0,0,false,0,Map.of(),
                s.jointCount(),t.jointCount(),reason);
    }
}
