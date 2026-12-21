package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.*;

/** Read-only forward kinematics for plain clip previews. Root bind translation is INCLUDED. */
final class ContactPoseSampler {
    record Frame(Basis basis,Vec position) {
        Vec apply(Vec local){return position.add(basis.transform(local));}
        Vec inverse(Vec world){return basis.inverseTransform(world.add(position.scale(-1)));}
        Frame then(Frame local){return new Frame(basis.multiply(local.basis),apply(local.position));}
    }
    private static final Frame IDENTITY=new Frame(Basis.IDENTITY,new Vec(0,0,0));
    private final List<SkeletonProfile.Bone> order;
    private final Map<String,Frame> local=new HashMap<>();
    private final Map<String,Frame> binds;
    private final PoseRetargeter.Clip clip;
    ContactPoseSampler(SkeletonProfile skeleton,PoseRetargeter.Clip clip) {
        this.clip=Objects.requireNonNull(clip);
        if(!skeleton.fingerprint().equals(clip.skeleton()))throw new IllegalArgumentException("skeleton/clip mismatch");
        var features=SkeletonFeatures.of(skeleton);
        if(!features.geometryValid())throw new IllegalArgumentException("invalid bind geometry");
        order=skeleton.bones().stream().sorted(Comparator.comparingInt(b->features.node(b.name()).depth())).toList();
        for(var b:order) {
            var m=b.bindLocal();
            local.put(b.name(),new Frame(features.node(b.name()).localBasis(),new Vec(m.get(12),m.get(13),m.get(14))));
        }
        if(!local.keySet().containsAll(clip.tracks().keySet()))throw new IllegalArgumentException("unknown clip track");
        for(var keys:clip.tracks().values()) {
            // Avoid guessing EF's behavior for incomplete track ranges. Single constant
            // tracks are safe only as explicit preview constants, beginning at zero.
            if(keys.get(0).time()!=0 || (keys.size()>1 && Math.abs(keys.get(keys.size()-1).time()-clip.seconds())>1e-4))
                throw new IllegalArgumentException("track does not span clip");
            for(var k:keys) {
                var s=k.scale();
                if(s.x()<.125f||s.y()<.125f||s.z()<.125f||s.x()>8||s.y()>8||s.z()>8)
                    throw new IllegalArgumentException("unsupported scale");
            }
        }
        binds=frames(-1,new Vec(0,0,0),Map.of());
    }
    Map<String,Frame> binds(){return binds;}
    Map<String,Frame> sample(double time){
        if(!Double.isFinite(time)||time<0||time>clip.seconds())throw new IllegalArgumentException("time outside clip");
        return frames(time,new Vec(0,0,0),Map.of());
    }
    /** Detached overlay, in model space for root and local bind-axis for joints. */
    Map<String,Frame> sample(double time,Vec rootOffset,Map<String,SkeletonQuat> rotations){
        if(!Double.isFinite(time)||time<0||time>clip.seconds()||!rootOffset.bounded()
                ||!local.keySet().containsAll(rotations.keySet()))throw new IllegalArgumentException("invalid overlay");
        return frames(time,rootOffset,rotations);
    }
    private Map<String,Frame> frames(double time,Vec rootOffset,Map<String,SkeletonQuat> rotations) {
        Map<String,Frame> result=new HashMap<>();
        for(var b:order) {
            Frame parent=b.parent()==null?IDENTITY:result.get(b.parent());
            Frame joint=parent.then(local.get(b.name()));
            if(time>=0) {
                var track=clip.tracks().get(b.name());
                var adjustment=rotations.getOrDefault(b.name(),SkeletonQuat.IDENTITY);
                if(track!=null)joint=joint.then(delta(track,time,adjustment));
                else if(rotations.containsKey(b.name()))joint=joint.then(new Frame(rotationBasis(adjustment,new SkeletonVec3(1,1,1)),new Vec(0,0,0)));
                if(b.parent()==null)joint=new Frame(joint.basis(),joint.position().add(rootOffset));
            }
            if(!joint.basis.valid()||!joint.position.bounded())throw new IllegalArgumentException("invalid animated pose");
            result.put(b.name(),joint);
        }
        return Map.copyOf(result);
    }
    private static Frame delta(List<PoseRetargeter.Key> keys,double time,SkeletonQuat adjustment) {
        var a=keys.get(0);var b=a;
        if(time>=keys.get(keys.size()-1).time())a=b=keys.get(keys.size()-1);
        else if(time>a.time()) {
            int low=0,high=keys.size()-1;
            while(high-low>1){int middle=(low+high)/2;if(keys.get(middle).time()<=time)low=middle;else high=middle;}
            a=keys.get(low);b=keys.get(high);
        }
        float t=a==b?0:(float)((time-a.time())/(b.time()-a.time()));
        var p=SkeletonVec3.lerp(a.translation(),b.translation(),t);
        var s=SkeletonVec3.lerp(a.scale(),b.scale(),t);
        // EF OpenMatrix4f.fromQuaternion stores the transpose of the conventional
        // active rotation matrix in its column-major fields (both supported EF JARs).
        // Clip keys retain EF components; invert ONLY at the FK matrix boundary.
        var q=adjustment.multiply(nlerp(a.rotation(),b.rotation(),t).inverse());
        return new Frame(rotationBasis(q,s),vec(p));
    }
    private static Basis rotationBasis(SkeletonQuat q,SkeletonVec3 s) {
        return new Basis(vec(q.rotate(new SkeletonVec3(s.x(),0,0))),
                vec(q.rotate(new SkeletonVec3(0,s.y(),0))),vec(q.rotate(new SkeletonVec3(0,0,s.z()))));
    }
    // EF MathUtils.lerpQuaternion: shortest-sign normalized linear interpolation.
    private static SkeletonQuat nlerp(SkeletonQuat a,SkeletonQuat b,float t) {
        float dot=a.x()*b.x()+a.y()*b.y()+a.z()*b.z()+a.w()*b.w();
        float k=dot<0?-t:t,f=1-t;
        return new SkeletonQuat(f*a.x()+k*b.x(),f*a.y()+k*b.y(),f*a.z()+k*b.z(),f*a.w()+k*b.w());
    }
    static Vec vec(SkeletonVec3 v){return new Vec(v.x(),v.y(),v.z());}
    static SkeletonVec3 vector(Vec v){
        if(!v.bounded())throw new IllegalArgumentException("unbounded point");
        return new SkeletonVec3((float)v.x(),(float)v.y(),(float)v.z());
    }
}
