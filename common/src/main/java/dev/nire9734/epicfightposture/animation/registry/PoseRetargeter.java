package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;

/** Immutable bind-relative TRS conversion; no animation instance or event timeline is replaced. */
public final class PoseRetargeter {
    private static final double BASIS_TOLERANCE=.01, SCALE_SHEAR_TOLERANCE=.002;
    private static final double MIN_SCALE=.125, MAX_SCALE=8;
    public static final int MAX_TRACKS=512, MAX_KEYS=200_000;
    public enum Status { PREVIEW_READY, INVALID_CLIP, UNMAPPED_TRACK, UNSUPPORTED_BASIS,
        UNSUPPORTED_TRANSLATION, UNSUPPORTED_SCALE, UNSUPPORTED_TRANSFORM, STALE_CANDIDATE }
    public enum Review { ROOT_MOTION, SEMANTIC_CORRESPONDENCE, BIND_AXIS_DIFFERENCE,
        APPROXIMATE_SCALE, JOINT_LIMITS, CONTACT_AND_PAIR, PLAYBACK_AND_EVENTS }
    public record Key(float time,SkeletonVec3 translation,SkeletonQuat rotation,SkeletonVec3 scale) {
        public Key {
            Objects.requireNonNull(translation); Objects.requireNonNull(rotation); Objects.requireNonNull(scale);
            if(!Float.isFinite(time))throw new IllegalArgumentException("nonfinite key time");
            checkedRotation(rotation.x(),rotation.y(),rotation.z(),rotation.w());
        }
    }
    public record Clip(String skeleton,float seconds,Map<String,List<Key>> tracks) {
        public Clip {
            Objects.requireNonNull(skeleton);
            if(!Float.isFinite(seconds)||seconds<=0||tracks.isEmpty()||tracks.size()>MAX_TRACKS)
                throw new IllegalArgumentException("invalid clip duration or track count");
            Map<String,List<Key>> copy=new TreeMap<>();
            long count=0;
            for(var entry:tracks.entrySet()) {
                String name=entry.getKey(); var keys=entry.getValue();
                if(name==null||name.isBlank()||keys==null||keys.isEmpty())
                    throw new IllegalArgumentException("invalid track");
                count+=keys.size();
                if(count>MAX_KEYS)throw new IllegalArgumentException("key budget exceeded");
                float previous=-Float.MAX_VALUE;
                for(var k:keys) {
                    if(k==null||k.time()<=previous||k.time()<0||k.time()>seconds+1e-4f)
                        throw new IllegalArgumentException("invalid key times");
                    previous=k.time();
                }
                copy.put(name,List.copyOf(keys));
            }
            tracks=Collections.unmodifiableMap(copy);
        }
    }
    public record Result(Status status,Clip clip,Set<Review> reviews,String reason) {
        public Result { reviews=Set.copyOf(reviews); }
        public boolean previewReady(){return status==Status.PREVIEW_READY&&clip!=null;}
    }
    private record Scale(SkeletonVec3 value,boolean approximate) {}
    private PoseRetargeter(){}

    /** Validate raw quaternion before using the existing normalized skeleton quaternion. */
    public static SkeletonQuat checkedRotation(float x,float y,float z,float w) {
        double norm=Math.sqrt((double)x*x+(double)y*y+(double)z*z+(double)w*w);
        // EF channels are quaternions; small serialization drift is normalized, corrupt channels rejected.
        if(!Double.isFinite(norm)||Math.abs(norm-1)>.01)
            throw new IllegalArgumentException("invalid quaternion");
        return new SkeletonQuat((float)(x/norm),(float)(y/norm),(float)(z/norm),(float)(w/norm));
    }

    public static Result convert(RetargetPlan plan,Clip source) {
        if(plan==null||source==null||!plan.sourceFingerprint().equals(source.skeleton()))
            return failure(Status.INVALID_CLIP,"source fingerprint does not match dimension plan");
        var coverage=plan.checkTracks(source.tracks().keySet());
        if(!coverage.complete())return failure(Status.UNMAPPED_TRACK,"unmapped source tracks: "+coverage.missing());
        EnumSet<Review> reviews=EnumSet.of(Review.JOINT_LIMITS,Review.CONTACT_AND_PAIR,Review.PLAYBACK_AND_EVENTS);
        // Root motion can live outside the clip as well; always require review.
        reviews.add(Review.ROOT_MOTION);
        Map<String,List<Key>> output=new TreeMap<>();
        for(var entry:source.tracks().entrySet()) {
            String name=entry.getKey();
            var binding=plan.bindings().get(name);
            if(binding.semanticReviewRequired())reviews.add(Review.SEMANTIC_CORRESPONDENCE);
            var bases=plan.conversion(name);
            SkeletonQuat change;
            try {
                var from=basisRotation(bases.source());var to=basisRotation(bases.target());
                change=to.inverse().multiply(from);
            } catch(IllegalArgumentException failure) {
                return failure(Status.UNSUPPORTED_BASIS,"non-rigid accumulated basis at "+name);
            }
            if(Math.abs(change.w())<.999999f)reviews.add(Review.BIND_AXIS_DIFFERENCE);
            List<Key> keys=new ArrayList<>(entry.getValue().size());
            SkeletonQuat previous=null;
            for(var key:entry.getValue()) {
                var translation=plan.previewTranslation(name,key.translation());
                if(!translation.applied())return failure(Status.UNSUPPORTED_TRANSLATION,name+": "+translation.reason());
                // Q maps source local bind axes to target local bind axes.
                // Conjugation preserves the physical rotation angle in the shared model frame.
                var q=change.multiply(key.rotation()).multiply(change.inverse());
                if(previous==null ? q.w()<0 : dot(previous,q)<0)q=negate(q);
                previous=q;
                var scale=scale(change,key.scale());
                if(scale==null)return failure(Status.UNSUPPORTED_SCALE,"non-positive/extreme scale or shear at "+name);
                if(scale.approximate())reviews.add(Review.APPROXIMATE_SCALE);
                keys.add(new Key(key.time(),translation.delta(),q,scale.value()));
            }
            if(output.put(binding.targetJoint(),List.copyOf(keys))!=null)
                return failure(Status.UNMAPPED_TRACK,"duplicate target track");
        }
        return new Result(Status.PREVIEW_READY,new Clip(plan.targetFingerprint(),source.seconds(),output),
                reviews,"all TRS tracks converted for preview; no safe-playback certificate");
    }
    static Result failure(Status status,String reason){return new Result(status,null,Set.of(),reason);}

    // Gram-Schmidt absorbs small bind export rounding. Reject substantial accumulated shear
    // or nonuniform scale rather than invent a rotation from that matrix.
    private static SkeletonQuat basisRotation(SkeletonFeatures.Basis basis) {
        if(basis==null||!basis.valid()||basis.normalizedDeterminant()<=0)
            throw new IllegalArgumentException("invalid basis");
        var a=basis.x().unit();var b=basis.y().unit();var c=basis.z().unit();
        double min=Math.min(basis.x().length(),Math.min(basis.y().length(),basis.z().length()));
        double max=Math.max(basis.x().length(),Math.max(basis.y().length(),basis.z().length()));
        if(max/min-1>BASIS_TOLERANCE||Math.abs(a.dot(b))>BASIS_TOLERANCE
                ||Math.abs(a.dot(c))>BASIS_TOLERANCE||Math.abs(b.dot(c))>BASIS_TOLERANCE)
            throw new IllegalArgumentException("non-rigid basis");
        b=b.add(a.scale(-a.dot(b))).unit();c=a.cross(b).unit();
        double m00=a.x(),m01=b.x(),m02=c.x(),m10=a.y(),m11=b.y(),m12=c.y(),m20=a.z(),m21=b.z(),m22=c.z();
        double x,y,z,w,trace=m00+m11+m22;
        if(trace>0) {
            double s=Math.sqrt(trace+1)*2;w=.25*s;x=(m21-m12)/s;y=(m02-m20)/s;z=(m10-m01)/s;
        } else if(m00>m11&&m00>m22) {
            double s=Math.sqrt(1+m00-m11-m22)*2;w=(m21-m12)/s;x=.25*s;y=(m01+m10)/s;z=(m02+m20)/s;
        } else if(m11>m22) {
            double s=Math.sqrt(1+m11-m00-m22)*2;w=(m02-m20)/s;x=(m01+m10)/s;y=.25*s;z=(m12+m21)/s;
        } else {
            double s=Math.sqrt(1+m22-m00-m11)*2;w=(m10-m01)/s;x=(m02+m20)/s;y=(m12+m21)/s;z=.25*s;
        }
        return checkedRotation((float)x,(float)y,(float)z,(float)w);
    }
    private static double dot(SkeletonQuat a,SkeletonQuat b) {
        return (double)a.x()*b.x()+(double)a.y()*b.y()+(double)a.z()*b.z()+(double)a.w()*b.w();
    }
    private static SkeletonQuat negate(SkeletonQuat q){return new SkeletonQuat(-q.x(),-q.y(),-q.z(),-q.w());}
    private static Scale scale(SkeletonQuat change,SkeletonVec3 input) {
        double[] s={input.x(),input.y(),input.z()};
        double maximum=0;
        for(double v:s) {
            if(!Double.isFinite(v)||v<MIN_SCALE||v>MAX_SCALE)return null;
            maximum=Math.max(maximum,v);
        }
        if(s[0]==s[1]&&s[1]==s[2])return new Scale(input,false);
        var x=change.rotate(new SkeletonVec3(1,0,0));
        var y=change.rotate(new SkeletonVec3(0,1,0));
        var z=change.rotate(new SkeletonVec3(0,0,1));
        double[][] c={{x.x(),y.x(),z.x()},{x.y(),y.y(),z.y()},{x.z(),y.z(),z.z()}};
        double[] diagonal=new double[3];double shear=0;
        for(int i=0;i<3;i++)for(int j=i;j<3;j++) {
            double v=0;
            for(int k=0;k<3;k++)v+=c[i][k]*s[k]*c[j][k];
            if(i==j)diagonal[i]=v;else shear=Math.max(shear,Math.abs(v));
        }
        if(shear>SCALE_SHEAR_TOLERANCE*maximum)return null;
        // Tiny non-diagonal terms from exported rounding may be projected to diagonal
        // for preview; expose whether any material approximation occurred.
        return new Scale(new SkeletonVec3((float)diagonal[0],(float)diagonal[1],(float)diagonal[2]),
                shear>1e-6*maximum);
    }
}
