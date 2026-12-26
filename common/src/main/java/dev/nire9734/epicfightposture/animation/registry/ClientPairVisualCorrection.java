package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;

/** Only a render overlay for a proven, already-playing native pair.
 * No extra animator sampling, animation start, entity movement, or events. */
final class ClientPairVisualCorrection {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableRuntimePairCorrection");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics")||Boolean.getBoolean("efpi.runtimePairDiagnostics");
    private static final int MAX_ACTORS=128,MAX_DIGESTS=32,MAX_FITS_PER_TICK=96;
    // These are standard Biped semantic joints, not per-mob/weapon data. Restrict
    // adjustment to distal upper-body joint origins; never move Root or legs.
    private static final List<String> ANCHORS=List.of("Head","Hand_L","Hand_R","Elbow_L","Elbow_R");
    private record Digest(AnimationClip clip,Armature rig,String value){}
    private record Snapshot(LivingEntity entity,StaticAnimation animation,String clip,String digest,
                            float partial,float time,long tick,Vec3 worldAnchor,double weight){}
    private static final Map<StaticAnimation,Digest> digests=new IdentityHashMap<>();
    private static final Map<UUID,Snapshot> actors=new HashMap<>();
    private static final Set<String> reported=new HashSet<>();
    private static Object level;
    private static long tick=Long.MIN_VALUE;
    private static int fits;
    static synchronized void clear(){digests.clear();actors.clear();reported.clear();level=null;tick=Long.MIN_VALUE;fits=0;}
    static boolean enabled(){return !DISABLED;}
    private static boolean validActor(LivingEntity e){
        return e!=null&&e.level().isClientSide()&&e.isAlive()&&!e.isRemoved()&&!e.isPassenger()
                &&!e.isInWater()&&!e.isInLava();
    }
    private static void tick(LivingEntity entity){
        if(level!=entity.level()||tick!=entity.level().getGameTime()){
            actors.clear();level=entity.level();tick=entity.level().getGameTime();fits=0;
        }
    }
    private static float time(AnimationPlayer player,float partial){
        return player.getPrevElapsedTime()+(player.getElapsedTime()-player.getPrevElapsedTime())*partial;
    }
    private static String digest(StaticAnimation animation,Armature rig){
        var raw=animation.getAnimationClip();
        var known=digests.get(animation);
        if(known!=null&&known.clip()==raw&&known.rig()==rig)return known.value();
        long keys=0;String value=null;
        if(raw!=null&&raw.getJointTransforms().size()<=PoseRetargeter.MAX_TRACKS){
            boolean bounded=true;
            for(var sheet:raw.getJointTransforms().values()){
                if(sheet==null||sheet.getKeyframes()==null){bounded=false;break;}
                keys+=sheet.getKeyframes().length;
                if(keys>GuardBreakVisualPlan.MAX_KEYS){bounded=false;break;}
            }
            if(bounded){
                var inspected=EpicFightClipAdapter.inspect(EpicFightSkeletonReader.inspect(rig).fingerprint(),raw);
                if(inspected.available())value=AnimationEvidenceDigest.clip(inspected.clip());
            }
        }
        if(digests.size()>=MAX_DIGESTS)digests.clear();
        digests.put(animation,new Digest(raw,rig,value));
        return value;
    }
    /** Called only with the pose that the normal renderer has already sampled. */
    static synchronized void observe(LivingEntityPatch<?> patch,Armature rig,Animator animator,float partial,Pose pose){
        if(DISABLED||pose==null||!Float.isFinite(partial)||partial<0||partial>1)return;
        try{
            var entity=patch.getOriginal();
            if(!validActor(entity))return;
            tick(entity);
            actors.remove(entity.getUUID());
            if(Armatures.BIPED.isEmpty()||rig!=patch.getArmature())return;
            var player=animator.getPlayerFor(null);
            if(player==null||player.isEmpty()||player.isEnd()||player.isReversed())return;
            var current=player.getRealAnimation();
            if(current==null||current.isEmpty()||current!=player.getAnimation()||current.registryName()==null
                    ||AnimationManager.byKey(current.registryName().toString())!=current
                    ||current.get().getClass()!=ExecutionAttackAnimation.class)return;
            var animation=(ExecutionAttackAnimation)current.get();
            var accessor=animation.getArmature();
            if(accessor==null||accessor.isEmpty()||accessor.get()!=Armatures.BIPED.get())return;
            float time=time(player,partial);
            if(!Float.isFinite(time)||animation.phases==null||animation.phases.length>32)return;
            // Native phase interval and its single declared collider joint. Do not
            // infer a weapon tip, damage event, or grip from a weapon identifier.
            var phase=animation.getPhaseByTime(time);
            if(phase==null||phase.getColliders()==null||phase.getColliders().length!=1)return;
            var pair=phase.getColliders()[0];
            if(pair==null||pair.getFirst()==null)return;
            double weight=RuntimePairCorrection.phaseWeight(time,phase.preDelay,phase.contact);
            if(weight<=0)return;
            var joint=rig.searchJointByName(pair.getFirst().getName());
            if(joint==null)return;
            var digest=digest(animation,accessor.get());
            if(digest==null)return;
            var matrices=rig.getPoseAsTransformMatrix(pose,false);
            var matrix=patch.getModelMatrix(partial);
            if(!horizontalFrame(matrix))return;
            var anchor=toWorld(entity,matrix,partial,point(matrices,joint.getId()));
            if(!finite(anchor))return;
            if(actors.size()<MAX_ACTORS){
                actors.put(entity.getUUID(),new Snapshot(entity,animation,
                        current.registryName().toString(),digest,partial,time,tick,anchor,weight));
                if(DIAGNOSTICS&&reported.size()<128&&reported.add("actor|"+current.registryName()))
                    LogUtils.getLogger().info("[EFPI-RUNTIME-PAIR] executor draw sampled clip={} joint={} time={}",
                            current.registryName(),joint.getName(),time);
            }
        }catch(RuntimeException|LinkageError unavailable){/* No verified sample. */}
    }
    static synchronized Pose apply(LivingEntityPatch<?> patch,Armature source,AnimationClip clip,Armature target,
                      SkeletonProfile targetProfile,ExecutionVisualBinding binding,float time,float partial,Pose pose){
        if(DISABLED||binding==null||binding.executor()==null||pose==null||!Float.isFinite(partial))return pose;
        try{
            var victim=patch.getOriginal();
            if(!validActor(victim)||Armatures.BIPED.isEmpty()||source!=Armatures.BIPED.get())return pose;
            tick(victim);
            var proof=binding.executor();var s=actors.get(proof.uuid());
            if(s==null||s.entity()==victim||s.tick()!=tick||Float.compare(s.partial(),partial)!=0
                    ||!validActor(s.entity())||s.entity().level()!=victim.level()
                    ||!binding.matchesExecutor(s.entity().getId(),s.entity().getUUID(),s.clip(),s.digest()))return pose;
            // Confirm both participants are still in their exact native clips;
            // no nearest-player heuristic, guessed clock, or stale snapshots.
            var ap=EpicFightCapabilities.getEntityPatch(s.entity(),LivingEntityPatch.class);
            if(ap==null)return pose;
            var player=ap.getAnimator().getPlayerFor(null);
            if(player==null||player.isEmpty()||player.isEnd()||player.isReversed()
                    ||player.getRealAnimation()==null||player.getAnimation()!=player.getRealAnimation()
                    ||player.getRealAnimation().get()!=s.animation()
                    ||Math.abs(time(player,partial)-s.time())>1e-4)return pose;
            if(fits>=MAX_FITS_PER_TICK)return pose;
            fits++;
            double weight=s.weight()*GuardBreakVisualPlan.weight(time,clip.getClipTime());
            if(weight<=0)return pose;
            var model=patch.getModelMatrix(partial);
            if(!horizontalFrame(model))return pose;
            var inverse=OpenMatrix4f.invert(new OpenMatrix4f(model),null);
            if(inverse==null)return pose;
            var anchor=OpenMatrix4f.transform(inverse,flip(s.worldAnchor().subtract(origin(victim,partial))));
            if(!finite(anchor))return pose;
            var root=pose.getJointTransformData().get(target.rootJoint.getName());
            if(!EpicFightClipAdapter.plain(root)||!source.rootJoint.getName().equals(target.rootJoint.getName()))return pose;
            // Source clip in the live victim frame, preserving EF's actual post-
            // modifier root channel (including prior contact correction).
            var reference=new Pose();
            reference.getJointTransformData().putAll(clip.getPoseInTime(time).getJointTransformData());
            reference.getJointTransformData().put(source.rootJoint.getName(),root);
            var original=source.getPoseAsTransformMatrix(reference,false);
            var before=target.getPoseAsTransformMatrix(pose,false);
            List<RuntimePairCorrection.Anchor> contacts=new ArrayList<>();
            for(String name:ANCHORS){
                var a=source.searchJointByName(name);var b=target.searchJointByName(name);
                if(a==null||b==null)continue;
                contacts.add(new RuntimePairCorrection.Anchor(name,vec(point(original,a.getId()).subtract(anchor)),
                        vec(point(before,b.getId()).subtract(anchor))));
            }
            var chosen=RuntimePairCorrection.solve(contacts,weight);
            if(DIAGNOSTICS&&reported.size()<128&&reported.add("matched|"+binding.executorClip()+"|"+targetProfile.fingerprint()))
                LogUtils.getLogger().info("[EFPI-RUNTIME-PAIR] matched live pair executor={} victim={} candidate={}",
                        binding.executorClip(),binding.victimClip(),chosen.isPresent()?"BOUNDED_FIT":"NATIVE_POSE");
            if(chosen.isEmpty())return pose;
            var fit=chosen.get();var joint=target.searchJointByName(fit.joint());
            var bone=targetProfile.bones().stream().filter(b->b.name().equals(fit.joint())).findFirst().orElse(null);
            if(bone==null||bone.parent()==null)return pose;
            var parent=target.searchJointByName(bone.parent());
            if(parent==null)return pose;
            var old=pose.getJointTransformData().get(fit.joint());
            if(!EpicFightClipAdapter.plain(old))return pose;
            var basis=OpenMatrix4f.mul(before[parent.getId()],joint.getLocalTransform(),null);
            var inv=OpenMatrix4f.invert(new OpenMatrix4f(basis),null);
            if(inv==null)return pose;
            // Transform a direction (subtract transformed origin) rather than a point.
            var shift=new Vec3(fit.shift().x(),fit.shift().y(),fit.shift().z());
            var local=OpenMatrix4f.transform(inv,shift).subtract(OpenMatrix4f.transform(inv,Vec3.ZERO));
            if(!finite(local)||local.length()>.05)return pose;
            var p=old.translation();var q=old.rotation();var scale=old.scale();
            var out=new Pose();out.getJointTransformData().putAll(pose.getJointTransformData());
            out.getJointTransformData().put(fit.joint(),JointTransform.fromPrimitives(
                    (float)(p.x+local.x),(float)(p.y+local.y),(float)(p.z+local.z),
                    q.x(),q.y(),q.z(),q.w(),scale.x,scale.y,scale.z));
            var after=target.getPoseAsTransformMatrix(out,false);
            var observed=point(after,joint.getId()).subtract(point(before,joint.getId()));
            if(!finite(observed)||observed.subtract(shift).length()>.001)return pose;
            // Every tracked close source anchor must be no worse, including
            // other limbs affected through the selected joint's subtree.
            for(var c:contacts){
                var b=target.searchJointByName(c.joint());
                var gap=vec(point(after,b.getId()).subtract(anchor));
                if(!gap.bounded())return pose;
                if(c.referenceGap().length()<=.20&&gap.add(c.referenceGap().scale(-1)).length()
                        >c.targetGap().add(c.referenceGap().scale(-1)).length()+.001)return pose;
            }
            // No sampled joint may acquire a vertical displacement or large
            // lateral movement due to auxiliary transforms/unsupported axes.
            for(int i=0;i<before.length;i++){
                var d=point(after,i).subtract(point(before,i));
                if(!finite(d)||Math.abs(d.y)>.001||d.length()>.027)return pose;
            }
            if(DIAGNOSTICS&&reported.size()<128&&reported.add(binding.executorClip()+"|"+targetProfile.fingerprint()))
                LogUtils.getLogger().info("[EFPI-RUNTIME-PAIR] draw confirmed executor={} victim={} anchor={} offset={} attackTime={} victimTime={}",
                        binding.executorClip(),binding.victimClip(),fit.joint(),observed,s.time(),time);
            return out;
        }catch(RuntimeException|LinkageError unavailable){return pose;}
    }
    private static Vec3 point(OpenMatrix4f[] poses,int id){
        var m=poses[id];return new Vec3(m.m30,m.m31,m.m32);
    }
    private static Vec vec(Vec3 p){return new Vec(p.x,p.y,p.z);}
    private static Vec3 origin(LivingEntity e,float t){
        return new Vec3(e.xOld+(e.getX()-e.xOld)*t,e.yOld+(e.getY()-e.yOld)*t,e.zOld+(e.getZ()-e.zOld)*t);
    }
    private static Vec3 flip(Vec3 p){return new Vec3(-p.x,p.y,-p.z);}
    private static Vec3 toWorld(LivingEntity e,OpenMatrix4f matrix,float partial,Vec3 point){
        return origin(e,partial).add(flip(OpenMatrix4f.transform(matrix,point)));
    }
    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    private static boolean horizontalFrame(OpenMatrix4f m){
        if(m==null)return false;
        var x=new Vec(m.m00,m.m01,m.m02);var y=new Vec(m.m10,m.m11,m.m12);var z=new Vec(m.m20,m.m21,m.m22);
        return x.bounded()&&y.bounded()&&z.bounded()&&Math.abs(x.length()-1)<.01
                &&Math.abs(z.length()-1)<.01&&Math.abs(x.dot(z))<.01
                &&y.add(new Vec(0,-1,0)).length()<.01&&Math.abs(x.y())<.01&&Math.abs(z.y())<.01
                &&Math.abs(m.m03)<1e-5&&Math.abs(m.m13)<1e-5&&Math.abs(m.m23)<1e-5&&Math.abs(m.m33-1)<1e-5
                &&Float.isFinite(m.m30)&&Float.isFinite(m.m31)&&Float.isFinite(m.m32);
    }
    private ClientPairVisualCorrection(){}
}
