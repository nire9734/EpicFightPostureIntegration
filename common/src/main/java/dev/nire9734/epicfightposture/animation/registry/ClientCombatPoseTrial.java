package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Supplier;

/** One explicit local trial. Only actual, already-playing native victim clips are sampled.
 * No animation starts, eligibility changes, gameplay mutation or asset registration. */
public final class ClientCombatPoseTrial {
    private record Prepared(String id, StaticAnimation animation, AnimationClip nativeClip,
                            PreviewPoseClip converted, String sourceRig, String sourceDigest) {}
    private static final class Session {
        final WeakReference<LivingEntityPatch<?>> owner;
        final WeakReference<Armature> rig;
        final SkeletonProfile target;
        final String explicit;
        final Set<String> allowed;
        final boolean transform;
        final long start = System.nanoTime();
        final Map<String,Optional<Prepared>> prepared = new HashMap<>();
        final Map<String,DrawStats> drew = new HashMap<>();
        final TrialClipBudget budget=new TrialClipBudget();
        Session(LivingEntityPatch<?> owner, Armature rig, SkeletonProfile target, String explicit,
                Set<String> allowed, boolean transform) {
            this.owner = new WeakReference<>(owner); this.rig = new WeakReference<>(rig);
            this.target=target;this.explicit=explicit;this.allowed=Set.copyOf(allowed);this.transform=transform;
        }
    }
    private record Scope(Session session, Prepared clip) {}
    private static final class DrawStats {
        long frames; float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY;
        void add(float time){frames++;min=Math.min(min,time);max=Math.max(max,time);}
    }
    private static final ThreadLocal<Scope> SCOPE = new ThreadLocal<>();
    private static Session session;
    private ClientCombatPoseTrial() {}

    private static boolean privateWorld(Minecraft mc) {
        return mc.level != null && mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished();
    }
    public static int arm(String id) { return start(id,true); }
    public static int armAuto(boolean transform) { return start(null,transform); }

    private static int start(String id, boolean transform) {
        ClientAnimationPreview.clear();
        try {
            var mc = Minecraft.getInstance();
            if (!privateWorld(mc)) return message("Live trial requires private singleplayer.", false);
            if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Mob mob)
                    || !mob.isAlive() || mob.isRemoved()) return message("Look at a living Mob.", false);
            var patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || patch.getEntityState().inaction())
                return message("Target must have a ready idle Epic Fight patch.", false);
            var allowed = new HashSet<>(ClientPreviewSelection.victimRoles());
            // Native distinct neutralize is an observed role for this patch alone.
            if (PostureExecutionEligibility.hasDistinctNeutralize(patch)) {
                var guard = patch.getHitAnimation(StunType.NEUTRALIZE);
                if (guard != null && guard.registryName()!=null) allowed.add(guard.registryName().toString());
            }
            if (id != null && (id.length()>256 || !allowed.contains(id)))
                return message("Use a registered guard or CE victim clip ID.",false);
            var rig=patch.getArmature();
            var target=EpicFightSkeletonReader.inspect(rig);
            var next=new Session(patch,rig,target,id,allowed,transform);
            if(id!=null && prepare(next,id)==null) return message("Explicit clip preparation failed; see latest.log.",false);
            session=next;
            LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] armed entity={} rig={} mode={} explicit={}",
                    BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()),target.fingerprint(),transform?"TRANSFORMED":"NATIVE",id);
            return message("Armed 60 s: "+(id==null?"actual registered victim clips":id)
                    +". Perform normal combat; "+(transform?"render comparison only.":"native baseline only."),true);
        } catch (RuntimeException | LinkageError e) {
            clear(); return message("Live trial unavailable: "+e.getMessage(),false);
        }
    }

    /** Prepare at most once per observed clip, including failures. No retry storms. */
    private static Prepared prepare(Session s,String id) {
        var known=s.prepared.get(id);
        if(known!=null)return known.orElse(null);
        if(!s.budget.beginClip())return null;
        s.prepared.put(id,Optional.empty());
        try {
            var key=AnimationManager.byKey(id);
            if(key==null||key.isEmpty()||!id.equals(key.registryName().toString()))return null;
            var animation=key.get();
            if(animation==null||animation.isInvalid()||animation.getArmature()==null||animation.getArmature().isEmpty())return null;
            var raw=animation.getAnimationClip();
            if(raw==null||raw.getJointTransforms().size()>PoseRetargeter.MAX_TRACKS)return null;
            for(var track:raw.getJointTransforms().values()){
                if(track==null||track.getKeyframes()==null)return null;
                if(!s.budget.consumeKeys(track.getKeyframes().length))return null;
            }
            var source=EpicFightSkeletonReader.inspect(animation.getArmature().get());
            var inspected=EpicFightClipAdapter.inspect(source.fingerprint(),raw);
            if(!inspected.available())return null;
            PreviewPoseClip converted=null;
            if(s.transform&&!source.fingerprint().equals(s.target.fingerprint())){
                try {
                    converted=PreviewPoseClip.prepare(source,s.target,raw,true);
                    if(!converted.sample(0).getJointTransformData().keySet().equals(raw.getJointTransforms().keySet()))
                        converted=null;
                }catch(RuntimeException|LinkageError failure){
                    LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] conversion unavailable id={} reason={}",id,failure.getMessage());
                }
            }
            var p=new Prepared(id,animation,raw,converted,source.fingerprint(),AnimationEvidenceDigest.clip(inspected.clip()));
            s.prepared.put(id,Optional.of(p));
            LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] prepared id={} sourceRig={} targetRig={} sourceClip={} result={}",
                    id,p.sourceRig(),s.target.fingerprint(),p.sourceDigest(),converted!=null?"RETARGET_PREVIEW":
                            source.fingerprint().equals(s.target.fingerprint())?"EXACT_NATIVE":s.transform?"FALLBACK_NATIVE":"BASELINE_NATIVE");
            return p;
        }catch(RuntimeException|LinkageError failure){
            LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] preparation failed id={} reason={}",id,failure.getClass().getSimpleName());
            return null;
        }
    }

    public static Pose render(LivingEntityPatch<?> patch, Armature rig, Animator animator, Supplier<Pose> nativeSample) {
        Session s=session;
        Scope previous=SCOPE.get();
        SCOPE.remove();
        try {
            if(s!=null){
                try{
                    var mc=Minecraft.getInstance();
                    var owner=s.owner.get();
                    if(!privateWorld(mc)||owner==null||s.rig.get()==null||owner.getOriginal().level()!=mc.level
                            ||owner.getOriginal().isRemoved()||!owner.getOriginal().isAlive()
                            ||System.nanoTime()-s.start>=60_000_000_000L) clear();
                    else if(owner==patch&&rig==s.rig.get()&&rig==owner.getArmature()){
                        var player=s.explicit==null?animator.getPlayerFor(null):animator.getPlayerFor(AnimationManager.byKey(s.explicit));
                        if(player!=null&&!player.isEmpty()&&!player.isEnd()){
                            var current=player.getAnimation();
                            if(current!=null&&!current.isEmpty()&&current.registryName()!=null){
                                String id=current.registryName().toString();
                                // Only the exact active registry accessor, not link/queued/real clip.
                                if(s.allowed.contains(id)&&(s.explicit==null||s.explicit.equals(id))
                                        &&AnimationManager.byKey(id)==current){
                                    var p=prepare(s,id);
                                    if(p!=null){
                                        if(current.get()!=p.animation()||p.animation().getAnimationClip()!=p.nativeClip())clear();
                                        else SCOPE.set(new Scope(s,p));
                                    }
                                }
                            }
                        }
                    }else if(owner==patch)clear();
                }catch(RuntimeException|LinkageError failure){clear();}
            }
            return nativeSample.get();
        }finally{
            if(previous==null)SCOPE.remove();else SCOPE.set(previous);
        }
    }

    public static Pose raw(DynamicAnimation animation, LivingEntityPatch<?> patch, float time, Pose nativePose) {
        var scope=SCOPE.get();
        if(scope==null||session!=scope.session())return nativePose;
        var s=scope.session();var p=scope.clip();
        if(animation!=p.animation()||patch!=s.owner.get()||!Float.isFinite(time)||time<0
                ||time>p.nativeClip().getClipTime())return nativePose;
        try{
            Pose result=nativePose;
            if(p.converted()!=null){
                result=p.converted().sample(time);
                if(!result.getJointTransformData().keySet().equals(nativePose.getJointTransformData().keySet()))
                    throw new IllegalArgumentException("native sampled tracks changed");
            }
            var stats=s.drew.computeIfAbsent(p.id(),ignored->new DrawStats());
            stats.add(time);
            if(stats.frames==1){
                String mode=p.converted()==null?"NATIVE":"RETARGET_PREVIEW";
                LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] draw id={} mode={} time={} tracks={}",
                        p.id(),mode,time,result.getJointTransformData().size());
                message("Live draw confirmed: "+p.id()+" ("+mode+", visual only).",true);
            }
            return result;
        }catch(RuntimeException|LinkageError failure){
            clear();message("Live trial stopped: "+failure.getClass().getSimpleName(),false);return nativePose;
        }
    }
    static boolean comparisonActive(){return session!=null;}

    public static void clear(){
        var s=session;session=null;SCOPE.remove();
        if(s!=null){
            for(var e:s.drew.entrySet())LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] summary id={} samples={} clipTimeMin={} clipTimeMax={}",
                    e.getKey(),e.getValue().frames,e.getValue().min,e.getValue().max);
            LogUtils.getLogger().info("[EFPI-ANIM-TRIAL] stopped prepared={} drawn={}",s.prepared.size(),s.drew.size());
        }
    }
    private static int message(String text,boolean ok){
        var player=Minecraft.getInstance().player;
        if(player!=null)player.displayClientMessage(Component.literal("[EFPI] "+text),false);
        return ok?1:0;
    }
}
