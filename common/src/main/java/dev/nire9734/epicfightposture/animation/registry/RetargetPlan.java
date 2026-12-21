package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;

/**
 * Immutable directional binding and dimension-compensation plan. The source
 * and target bind poses stay intact. No clip, animation accessor or entity
 * is mutated. Rotation/scale channels, root motion and gameplay are separate.
 */
public final class RetargetPlan {
    // Conservative initial limits, NOT anatomical or playback certification.
    private static final double MIN_RATIO=0.125, MAX_RATIO=8.0, MAX_RELATIVE=4.0;
    private static final double BASIS_TOLERANCE=0.002;
    private static final double MAX_DELTA=1e6;
    public enum BuildStatus { READY, STRUCTURE_UNSUPPORTED, GEOMETRY_UNSUPPORTED, DIMENSIONS_UNSUPPORTED }
    public enum SegmentKind { ROOT, MEASURED, COLOCATED_HELPER }
    public enum TranslationStatus { APPLIED, ROOT_DEFERRED, HELPER_DEFERRED, UNKNOWN_JOINT, INVALID_DELTA }

    public record JointBinding(String sourceJoint, String targetJoint, int sourceId, int targetId,
                               String sourceParent, String targetParent, SegmentKind kind,
                               double sourceLength, double targetLength, double lengthRatio) {
        /** Structural/normalized aliases are not certified semantic names. */
        public boolean semanticReviewRequired(){return !sourceJoint.equals(targetJoint);}
    }
    public record Build(BuildStatus status, RetargetPlan plan, String reason) {
        public boolean ready() { return status==BuildStatus.READY && plan!=null; }
    }
    public record Translation(TranslationStatus status, String targetJoint, SkeletonVec3 delta, String reason) {
        public boolean applied() { return status==TranslationStatus.APPLIED; }
    }
    public record TrackCoverage(boolean complete, Set<String> missing, Set<String> deferredRoot,
                                Set<String> deferredHelpers) {
        public TrackCoverage {
            missing=Set.copyOf(missing); deferredRoot=Set.copyOf(deferredRoot); deferredHelpers=Set.copyOf(deferredHelpers);
        }
    }
    public record TranslationKey(float time, SkeletonVec3 delta) {}
    public record TranslationTrack(TranslationStatus status, String targetJoint, List<TranslationKey> keys, String reason) {
        public TranslationTrack { keys=List.copyOf(keys); }
        public boolean applied(){return status==TranslationStatus.APPLIED;}
    }
    record Conversion(SkeletonFeatures.Basis source, SkeletonFeatures.Basis target) {}
    Conversion conversion(String sourceJoint){return conversions.get(sourceJoint);}

    private final String sourceFingerprint,targetFingerprint;
    private final Map<String,JointBinding> bindings;
    private final Map<String,Conversion> conversions;
    private final Set<String> extraTargetJoints;
    private final double rootScaleHint;

    private RetargetPlan(String sourceFingerprint,String targetFingerprint,Map<String,JointBinding> bindings,
                         Map<String,Conversion> conversions,Set<String> extras,double rootScaleHint) {
        this.sourceFingerprint=sourceFingerprint; this.targetFingerprint=targetFingerprint;
        this.bindings=Map.copyOf(bindings); this.conversions=Map.copyOf(conversions);
        this.extraTargetJoints=Set.copyOf(extras); this.rootScaleHint=rootScaleHint;
    }
    public String sourceFingerprint(){return sourceFingerprint;}
    public String targetFingerprint(){return targetFingerprint;}
    public Map<String,JointBinding> bindings(){return bindings;}
    public Set<String> extraTargetJoints(){return extraTargetJoints;}
    /** Median measured segment ratio; never applied to root motion by this plan. */
    public double rootScaleHint(){return rootScaleHint;}

    public static Build prepare(SkeletonProfile source,SkeletonProfile target) {
        Objects.requireNonNull(source); Objects.requireNonNull(target);
        var a=SkeletonFeatures.of(source); var b=SkeletonFeatures.of(target);
        var match=SkeletonMatcher.compare(a,b);
        if (match.status()==SkeletonMatcher.Status.INVALID_GEOMETRY)
            return rejected(BuildStatus.GEOMETRY_UNSUPPORTED,match.reason());
        if (match.fullSourceMapping() && match.geometryReviewRequired())
            return rejected(BuildStatus.GEOMETRY_UNSUPPORTED,"handedness mismatch or collapsed corresponding segment");
        if (match.status()==SkeletonMatcher.Status.INSUFFICIENT_DIMENSIONS)
            return rejected(BuildStatus.DIMENSIONS_UNSUPPORTED,match.reason());
        if (!match.fullSourceMapping()) return rejected(BuildStatus.STRUCTURE_UNSUPPORTED,match.reason());

        Map<String,SkeletonProfile.Bone> from=byName(source), to=byName(target);
        var correspondence=match.correspondence();
        // Revalidate every edge and target uniqueness rather than trusting just the numerical score.
        if (correspondence.size()!=from.size() || new HashSet<>(correspondence.values()).size()!=from.size()
                || !Objects.equals(correspondence.get(a.root()),b.root()))
            return rejected(BuildStatus.STRUCTURE_UNSUPPORTED,"incomplete or non-injective rooted correspondence");

        Map<String,JointBinding> bindings=new TreeMap<>();
        Map<String,Conversion> conversions=new TreeMap<>();
        Set<String> extra=new TreeSet<>(to.keySet());
        extra.removeAll(correspondence.values());
        double median=match.scaleEstimate();
        if (!inRange(median)) return rejected(BuildStatus.DIMENSIONS_UNSUPPORTED,"global scale hint outside initial bounds");
        double sourceEps=Math.max(1e-9,a.extent()*1e-7), targetEps=Math.max(1e-9,b.extent()*1e-7);

        for(var entry:correspondence.entrySet()) {
            var x=from.get(entry.getKey()); var y=to.get(entry.getValue());
            if (x==null || y==null || (x.parent()==null ? y.parent()!=null :
                    !Objects.equals(correspondence.get(x.parent()),y.parent())))
                return rejected(BuildStatus.STRUCTURE_UNSUPPORTED,"parent correspondence mismatch");
            var s=a.node(x.name());var t=b.node(y.name());
            // Quaternion conversion in later stages assumes proper, approximately uniform bind
            // bases. Reflection, shear and nonuniform bind scale require an explicit adapter.
            if (!properUniform(s.localBasis()) || !properUniform(t.localBasis())
                    || !s.worldBasis().valid() || !t.worldBasis().valid())
                return rejected(BuildStatus.GEOMETRY_UNSUPPORTED,"unsupported bind basis at "+x.name());
            double l=s.edge().length(),r=t.edge().length(),ratio=1;
            SegmentKind kind;
            if(x.parent()==null) kind=SegmentKind.ROOT;
            else if(l<=sourceEps && r<=targetEps) kind=SegmentKind.COLOCATED_HELPER;
            else {
                if(l<=sourceEps || r<=targetEps)
                    return rejected(BuildStatus.GEOMETRY_UNSUPPORTED,"collapsed corresponding segment "+x.name());
                ratio=r/l;
                if(!inRange(ratio) || !Double.isFinite(ratio/median) || ratio/median>MAX_RELATIVE
                        || ratio/median<1/MAX_RELATIVE)
                    return rejected(BuildStatus.DIMENSIONS_UNSUPPORTED,"segment stretch outside initial bounds at "+x.name());
                kind=SegmentKind.MEASURED;
            }
            bindings.put(x.name(),new JointBinding(x.name(),y.name(),x.id(),y.id(),x.parent(),y.parent(),kind,l,r,ratio));
            conversions.put(x.name(),new Conversion(s.worldBasis(),t.worldBasis()));
        }
        return new Build(BuildStatus.READY,new RetargetPlan(source.fingerprint(),target.fingerprint(),
                bindings,conversions,extra,median),"dimension plan only; rotation, root motion and playback not validated");
    }

    private static boolean properUniform(SkeletonFeatures.Basis basis) {
        if (!basis.valid() || basis.normalizedDeterminant()<=0) return false;
        double x=basis.x().length(),y=basis.y().length(),z=basis.z().length();
        if (Math.max(x,Math.max(y,z))/Math.min(x,Math.min(y,z))-1>BASIS_TOLERANCE) return false;
        var a=basis.x().unit();var b=basis.y().unit();var c=basis.z().unit();
        return Math.max(Math.abs(a.dot(b)),Math.max(Math.abs(b.dot(c)),Math.abs(c.dot(a))))<=BASIS_TOLERANCE;
    }
    private static boolean inRange(double ratio) {
        return Double.isFinite(ratio) && ratio>=MIN_RATIO && ratio<=MAX_RATIO;
    }
    private static Map<String,SkeletonProfile.Bone> byName(SkeletonProfile profile) {
        Map<String,SkeletonProfile.Bone> result=new HashMap<>();
        for(var bone:profile.bones())result.put(bone.name(),bone);
        return result;
    }
    private static Build rejected(BuildStatus status,String reason){return new Build(status,null,reason);}

    /** Track coverage only; root/helper tracks remain explicitly deferred for motion analysis. */
    public TrackCoverage checkTracks(Set<String> trackNames) {
        Objects.requireNonNull(trackNames);
        Set<String> missing=new TreeSet<>(),roots=new TreeSet<>(),helpers=new TreeSet<>();
        for(String joint:trackNames) {
            var binding=bindings.get(joint);
            if(binding==null)missing.add(joint);
            else if(binding.kind()==SegmentKind.ROOT)roots.add(joint);
            else if(binding.kind()==SegmentKind.COLOCATED_HELPER)helpers.add(joint);
        }
        return new TrackCoverage(!trackNames.isEmpty()&&missing.isEmpty(),missing,roots,helpers);
    }

    /**
     * Convert a BIND-RELATIVE joint-local translation delta, not an absolute
     * pivot or entity position. World-basis mapping preserves bind-space vector
     * direction while scaling the incoming segment length. Rotation and scale of the animated pose are handled in PoseRetargeter.
     * No source mutation.
     */
    public Translation compensateTranslation(String sourceJoint,SkeletonVec3 delta) {
        var binding=sourceJoint==null?null:bindings.get(sourceJoint);
        if (binding==null)return new Translation(TranslationStatus.UNKNOWN_JOINT,null,null,"unmapped joint");
        if(delta==null || !bounded(delta.x(),delta.y(),delta.z()))
            return new Translation(TranslationStatus.INVALID_DELTA,binding.targetJoint(),null,"invalid input delta");
        if(binding.kind()==SegmentKind.ROOT)
            return new Translation(TranslationStatus.ROOT_DEFERRED,binding.targetJoint(),null,"root motion needs contact/pair analysis");
        if(binding.kind()==SegmentKind.COLOCATED_HELPER) {
            if(delta.x()==0 && delta.y()==0 && delta.z()==0)
                return new Translation(TranslationStatus.APPLIED,binding.targetJoint(),SkeletonVec3.ZERO,"zero helper translation");
            return new Translation(TranslationStatus.HELPER_DEFERRED,binding.targetJoint(),null,"no measurable segment for helper translation");
        }
        return convertDelta(binding,delta,binding.lengthRatio());
    }
    /** Preview only: root model-space displacement is preserved unscaled, and
     * the caller must mark root motion as unverified. */
    Translation previewTranslation(String sourceJoint,SkeletonVec3 delta) {
        var binding=sourceJoint==null?null:bindings.get(sourceJoint);
        if(binding==null || binding.kind()!=SegmentKind.ROOT) return compensateTranslation(sourceJoint,delta);
        if(delta==null || !bounded(delta.x(),delta.y(),delta.z()))
            return new Translation(TranslationStatus.INVALID_DELTA,binding.targetJoint(),null,"invalid root delta");
        return convertDelta(binding,delta,1);
    }
    private Translation convertDelta(JointBinding binding,SkeletonVec3 delta,double ratio) {
        var frame=conversions.get(binding.sourceJoint());
        try {
            var world=frame.source().transform(new SkeletonFeatures.Vec(delta.x(),delta.y(),delta.z()));
            var local=frame.target().inverseTransform(world.scale(ratio));
            if(!bounded(local.x(),local.y(),local.z()))
                return new Translation(TranslationStatus.INVALID_DELTA,binding.targetJoint(),null,"unbounded converted delta");
            return new Translation(TranslationStatus.APPLIED,binding.targetJoint(),
                    new SkeletonVec3((float)local.x(),(float)local.y(),(float)local.z()),"bind-relative dimension compensation");
        } catch(IllegalArgumentException failure) {
            return new Translation(TranslationStatus.INVALID_DELTA,binding.targetJoint(),null,"invalid basis conversion");
        }
    }
    /** All-or-nothing translation-track preview. Retains original key times;
     * never returns a truncated usable track on root/helper/invalid deferral. */
    public TranslationTrack compensateTrack(String sourceJoint,List<TranslationKey> keys) {
        if(keys==null || keys.isEmpty() || keys.size()>200_000)
            return new TranslationTrack(TranslationStatus.INVALID_DELTA,null,List.of(),"invalid track size");
        List<TranslationKey> converted=new ArrayList<>(keys.size());
        float previous=-Float.MAX_VALUE;
        String target=null;
        for(var key:keys) {
            if(key==null || !Float.isFinite(key.time()) || key.time()<previous)
                return new TranslationTrack(TranslationStatus.INVALID_DELTA,target,List.of(),"invalid keyframe times");
            var next=compensateTranslation(sourceJoint,key.delta());
            target=next.targetJoint();
            if(!next.applied())return new TranslationTrack(next.status(),target,List.of(),next.reason());
            converted.add(new TranslationKey(key.time(),next.delta()));
            previous=key.time();
        }
        return new TranslationTrack(TranslationStatus.APPLIED,target,converted,"translation preview only");
    }
    private static boolean bounded(double x,double y,double z) {
        return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)
                &&Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))<=MAX_DELTA;
    }

    @Override public boolean equals(Object other) {
        return this==other || other instanceof RetargetPlan p && sourceFingerprint.equals(p.sourceFingerprint)
                && targetFingerprint.equals(p.targetFingerprint) && bindings.equals(p.bindings)
                && extraTargetJoints.equals(p.extraTargetJoints) && Double.compare(rootScaleHint,p.rootScaleHint)==0;
    }
    @Override public int hashCode(){return Objects.hash(sourceFingerprint,targetFingerprint,bindings,extraTargetJoints,rootScaleHint);}
}
