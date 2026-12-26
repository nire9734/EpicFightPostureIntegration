package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import net.minecraft.core.Direction;
import org.joml.Vector4f;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Client render-only support correction; never changes entity position or registered clips. */
final class ClientRuntimeContact {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableRuntimeContact");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics")||Boolean.getBoolean("efpi.runtimeContactDiagnostics");
    private static final int MAX_TARGETS=128,MAX_SOURCES=32,MAX_VERTICES=4096,MAX_FRAME_WORK=65536;
    private static final Map<AnimationClip,Optional<Source>> sources=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Geometry> meshes=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Armature> rejected=new IdentityHashMap<>();
    private static final Set<Geometry> drew=Collections.newSetFromMap(new IdentityHashMap<>());
    private static long tick=Long.MIN_VALUE;
    private static int work,builds;
    private record Source(List<RuntimeSupportCorrection.Candidate> candidates){}
    private record Geometry(Armature rig,Surface surface,String[] regions,double floor,
                            SkeletonFeatures.Basis rootBasis){}
    private record Heights(Map<String,Double> regions,double minimum){}
    static synchronized void clear(){sources.clear();meshes.clear();rejected.clear();drew.clear();tick=Long.MIN_VALUE;work=builds=0;}
    static boolean enabled(){return !DISABLED;}
    /** Require ordinary supported ground. Slopes, ledges, fluids and airborne states
     * are deliberately left native until the world-space path stage is validated. */
    private static boolean ground(LivingEntityPatch<?> patch){
        var e=patch.getOriginal();
        if(!e.onGround()||e.isPassenger()||e.isInWater()||e.isInLava()||e.isNoGravity()
                ||Math.abs(e.getDeltaMovement().y)>.10)return false;
        if(Math.abs(e.getY()-Math.rint(e.getY()))>.04)return false;
        var below=e.blockPosition().below();
        return e.level().getBlockState(below).isFaceSturdy(e.level(),below,Direction.UP);
    }
    private static Geometry geometry(SkinnedMesh mesh,Armature rig,SkeletonProfile profile){
        var xyz=mesh.positions();var counts=mesh.affectingJointCounts();
        var joints=mesh.affectingJointIndices();var indices=mesh.affectingWeightIndices();var weights=mesh.weights();
        if(xyz.length%3!=0||counts.length!=xyz.length/3||counts.length==0||counts.length>MAX_VERTICES
                ||joints.length!=counts.length||indices.length!=counts.length)throw new IllegalArgumentException("mesh budget");
        var points=new ArrayList<Point>();String[] regions=new String[counts.length];
        double floor=Double.POSITIVE_INFINITY,top=Double.NEGATIVE_INFINITY;
        for(int i=0;i<counts.length;i++){
            if(counts[i]<1||counts[i]>8||joints[i].length<counts[i]||indices[i].length<counts[i])
                throw new IllegalArgumentException("invalid influences");
            Map<String,Double> ws=new TreeMap<>();
            for(int k=0;k<counts[i];k++){
                var joint=rig.searchJointById(joints[i][k]);double w=weights[indices[i][k]];
                if(joint==null||!Double.isFinite(w)||w<0)throw new IllegalArgumentException("invalid influence");
                if(w>0)ws.merge(joint.getName(),w,Double::sum);
            }
            var p=new SkeletonVec3(xyz[3*i],xyz[3*i+1],xyz[3*i+2]);
            if(!Float.isFinite(p.x())||!Float.isFinite(p.y())||!Float.isFinite(p.z()))throw new IllegalArgumentException("invalid point");
            var point=new Point("v"+i,p,ws);points.add(point);
            regions[i]=point.weights().entrySet().stream().sorted(Comparator
                    .<Map.Entry<String,Double>>comparingDouble(x->-x.getValue()).thenComparing(Map.Entry::getKey))
                    .findFirst().orElseThrow().getKey();
            floor=Math.min(floor,p.y());top=Math.max(top,p.y());
        }
        // EF's runtime mesh loader converts Blender Z-up to Minecraft Y-up.
        // Reject nonstandard bind origins rather than guessing a floor from a moving joint.
        if(Math.abs(floor)>.15||top-floor<.25||top-floor>12)throw new IllegalArgumentException("unverified bind floor");
        var features=SkeletonFeatures.of(profile);
        var root=features.node(rig.rootJoint.getName());
        if(!features.geometryValid()||root==null||root.parent()!=null||!RetargetPlan.properUniform(root.localBasis()))
            throw new IllegalArgumentException("unsupported root basis");
        return new Geometry(rig,Surface.byDominantJoint(profile.fingerprint(),points),regions,floor,root.localBasis());
    }
    private static Heights heights(SkinnedMesh mesh,Geometry g,Pose pose){
        var matrices=g.rig().getPoseAsTransformMatrix(pose,true);
        var result=new HashMap<String,Double>();double min=Double.POSITIVE_INFINITY;
        var v=new Vector4f();
        for(int i=0;i<g.regions().length;i++){
            mesh.getVertexPosition(i,v,matrices);
            if(!Float.isFinite(v.x)||!Float.isFinite(v.y)||!Float.isFinite(v.z))throw new IllegalArgumentException("invalid posed vertex");
            double h=v.y-g.floor();min=Math.min(min,h);result.merge(g.regions()[i],h,Math::min);
        }
        return new Heights(result,min);
    }
    static synchronized Pose apply(LivingEntityPatch<?> patch,Armature sourceRig,SkeletonProfile sourceProfile,
                                   PoseRetargeter.Clip channels,AnimationClip clip,Armature targetRig,
                                   SkeletonProfile targetProfile,SkinnedMesh mesh,float time,boolean paired,Pose pose){
        if(DISABLED||pose==null||mesh==null||!Float.isFinite(time)||!ground(patch)
                ||channels.seconds()>20||Armatures.BIPED.isEmpty()||sourceRig!=Armatures.BIPED.get()||Meshes.BIPED.isEmpty())return pose;
        double clipWeight=GuardBreakVisualPlan.weight(time,clip.getClipTime());
        if(clipWeight==0)return pose;
        long now=patch.getOriginal().level().getGameTime();
        if(now!=tick){tick=now;work=builds=0;}
        var source=sources.get(clip);
        if(source==null){
            if(builds>=1)return pose;
            builds++;
            try{
                var g=geometry(Meshes.BIPED.get(),sourceRig,sourceProfile);
                var options=new Options(new Plane(new SkeletonVec3(0,1,0),g.floor()),20,.035,.12,.20,.10,List.of());
                var result=SupportContactAnalyzer.analyze(sourceProfile,channels,g.surface(),options);
                var candidates=RuntimeSupportCorrection.candidates(result);
                source=candidates.isEmpty()?Optional.empty():Optional.of(new Source(candidates));
            }catch(RuntimeException|LinkageError failure){source=Optional.empty();}
            if(sources.size()>=MAX_SOURCES)sources.clear();
            sources.put(clip,source);
            if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] source={} candidates={}",
                    sourceProfile.fingerprint(),source.map(s->s.candidates().size()).orElse(0));
        }
        if(source.isEmpty())return pose;
        var active=source.get().candidates().stream().filter(c->c.weight(time)>0).toList();
        if(active.isEmpty())return pose;
        var g=meshes.get(mesh);
        if(g==null||g.rig()!=targetRig){
            if(rejected.get(mesh)==targetRig)return pose;
            if(builds>=1)return pose;
            builds++;
            try{g=geometry(mesh,targetRig,targetProfile);}
            catch(RuntimeException|LinkageError failure){
                if(rejected.size()>=MAX_TARGETS)rejected.clear();
                rejected.put(mesh,targetRig);
                if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] target={} result=NATIVE reason={}",
                        targetProfile.fingerprint(),failure.getMessage());
                return pose;
            }
            rejected.remove(mesh);
            if(meshes.size()>=MAX_TARGETS){meshes.clear();drew.clear();}
            meshes.put(mesh,g);
        }
        int cost=g.regions().length*2;
        if(work+cost>MAX_FRAME_WORK)return pose;
        work+=cost;
        var root=pose.getJointTransformData().get(targetRig.rootJoint.getName());
        if(!EpicFightClipAdapter.plain(root))return pose;
        var before=heights(mesh,g,pose);
        double offset=RuntimeSupportCorrection.offset(active,time,before.regions(),before.minimum(),paired,clipWeight);
        if(Math.abs(offset)<1e-5)return pose;
        var local=g.rootBasis().inverseTransform(new SkeletonFeatures.Vec(0,offset,0));
        var p=root.translation();var q=root.rotation();var s=root.scale();
        var out=new Pose();out.getJointTransformData().putAll(pose.getJointTransformData());
        out.getJointTransformData().put(targetRig.rootJoint.getName(),JointTransform.fromPrimitives(
                (float)(p.x+local.x()),(float)(p.y+local.y()),(float)(p.z+local.z()),
                q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z));
        // Native FK and native skinning must agree with the intended scalar shift.
        var after=heights(mesh,g,out);
        if(Math.abs(after.minimum()-before.minimum()-offset)>.002)return pose;
        for(var entry:before.regions().entrySet()){
            var h=after.regions().get(entry.getKey());
            if(h==null||Math.abs(h-entry.getValue()-offset)>.002)return pose;
        }
        if(DIAGNOSTICS&&drew.add(g))LogUtils.getLogger().info(
                "[EFPI-RUNTIME-CONTACT] draw confirmed entity={} entityId={} paired={} time={} offset={} support={}",
                patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,offset,active.stream().map(RuntimeSupportCorrection.Candidate::region).toList());
        return out;
    }
    private ClientRuntimeContact(){}
}
