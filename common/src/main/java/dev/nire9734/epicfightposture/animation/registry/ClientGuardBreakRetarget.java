package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import java.util.*;
import java.util.function.Supplier;

/** Automatic normal-game guard-break render correction for EFPI-owned humanoid
 * patches only. Server animation, timing, placement and eligibility stay native. */
public final class ClientGuardBreakRetarget {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableGuardBreakVisualRetarget");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.guardBreakVisualRetargetDiagnostics");
    private static final int MAX_MODELS=128,MAX_RIGS=1024;
    private static final Map<Armature,Optional<SkeletonProfile>> rigs=new WeakHashMap<>();
    private static final Map<String,GuardBreakVisualPlan.Assessment> models=new LinkedHashMap<>(16,.75f,true);
    private static final Set<GuardBreakVisualPlan> drew=Collections.newSetFromMap(new WeakHashMap<>());
    private static AnimationClip sourceClip;
    private static Armature sourceRig;
    private static PoseRetargeter.Clip sourceChannels;
    private static volatile long generation;
    private static long workTick=Long.MIN_VALUE;
    private static int work;
    private record Scope(LivingEntityPatch<?> patch,StaticAnimation animation,AnimationClip clip,
                         GuardBreakVisualPlan plan,long generation){}
    private static final ThreadLocal<Scope> SCOPE=new ThreadLocal<>();
    private ClientGuardBreakRetarget(){}

    public static synchronized void clear(){
        generation++; rigs.clear(); models.clear(); drew.clear(); sourceClip=null; sourceRig=null;sourceChannels=null;
        workTick=Long.MIN_VALUE;work=0;SCOPE.remove();
    }
    private static Optional<SkeletonProfile> profile(Armature rig){
        var known=rigs.get(rig);
        if(known!=null)return known;
        Optional<SkeletonProfile> result;
        try{result=Optional.of(EpicFightSkeletonReader.inspect(rig));}
        catch(RuntimeException|LinkageError failure){result=Optional.empty();}
        if(rigs.size()>=MAX_RIGS)rigs.clear();
        rigs.put(rig,result);
        return result;
    }
    private static synchronized Scope prepare(LivingEntityPatch<?> patch,Armature target,StaticAnimation animation,long tick){
        if(tick!=workTick){workTick=tick;work=0;}
        var raw=animation.getAnimationClip();
        var armature=animation.getArmature();
        if(raw==null||armature==null||armature.isEmpty())return null;
        var source=armature.get();
        if(source==null||source==target)return null;
        if(raw!=sourceClip||source!=sourceRig){
            clear();workTick=tick;sourceClip=raw;sourceRig=source;
            var shape=profile(source);
            if(shape.isEmpty())return null;
            long keys=0;
            if(raw.getJointTransforms().size()>PoseRetargeter.MAX_TRACKS)return null;
            for(var sheet:raw.getJointTransforms().values()){
                if(sheet==null||sheet.getKeyframes()==null)return null;
                keys+=sheet.getKeyframes().length;
                if(keys>GuardBreakVisualPlan.MAX_KEYS)return null;
            }
            var inspected=EpicFightClipAdapter.inspect(shape.get().fingerprint(),raw);
            if(inspected.available())sourceChannels=inspected.clip();
        }
        if(sourceChannels==null)return null;
        if(!rigs.containsKey(target)&&work>=4)return null;
        if(!rigs.containsKey(target))work++;
        var sourceShape=profile(source);var targetShape=profile(target);
        if(sourceShape.isEmpty()||targetShape.isEmpty())return null;
        String key=targetShape.get().fingerprint();
        var assessment=models.get(key);
        if(assessment==null){
            if(work>=4)return null;
            work++;
            assessment=GuardBreakVisualPlan.assess(sourceShape.get(),targetShape.get(),sourceChannels);
            models.put(key,assessment);
            if(models.size()>MAX_MODELS)models.remove(models.keySet().iterator().next());
            if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-GUARD-RETARGET] source={} target={} result={} entity={} entityId={} reason={} ratios={} nativeTracks={}",
                    sourceShape.get().fingerprint(),key,assessment.plan().isPresent()?"AUTO_VISUAL":"NATIVE",
                    patch.getOriginal().getType(),patch.getOriginal().getId(),assessment.reason(),
                    assessment.plan().map(GuardBreakVisualPlan::ratios).orElse(Map.of()),assessment.nativeTracks());
        }
        return assessment.plan().isPresent()?new Scope(patch,animation,raw,assessment.plan().get(),generation):null;
    }
    public static Pose render(boolean owned,LivingEntityPatch<?> patch,Armature rig,Animator animator,Supplier<Pose> nativeSample){
        Scope prior=SCOPE.get();SCOPE.remove();
        try{
            if(!DISABLED&&owned&&!ClientAnimationPreview.comparisonActive()){
                try{
                    var entity=patch.getOriginal();
                    if(entity!=null&&entity.level().isClientSide()&&entity.isAlive()&&!entity.isRemoved()
                            &&rig==patch.getArmature()){
                        var state=ClientPostureStore.get(entity.getId(),entity.getUUID());
                        var player=animator.getPlayerFor(null);
                        // Widen the generic view only; retain exact accessor identity below.
                        AnimationManager.AnimationAccessor<? extends StaticAnimation> guard=Animations.BIPED_COMMON_NEUTRALIZED;
                        if(state!=null&&state.broken&&player!=null&&!player.isEmpty()&&!player.isEnd()
                                &&guard!=null&&!guard.isEmpty()&&player.getAnimation()==guard
                                &&player.getRealAnimation()==guard&&patch.getHitAnimation(StunType.NEUTRALIZE)==guard
                                &&AnimationManager.byKey(guard.registryName().toString())==guard
                                &&patch.overrideRender()&&PostureExecutionEligibility.isGuardBreakPlaying(patch)){
                            var scope=prepare(patch,rig,guard.get(),entity.level().getGameTime());
                            if(scope!=null)SCOPE.set(scope);
                        }
                    }
                }catch(RuntimeException|LinkageError failure){SCOPE.remove();}
            }
            return nativeSample.get();
        }finally{if(prior==null)SCOPE.remove();else SCOPE.set(prior);}
    }
    private static synchronized void noteDraw(GuardBreakVisualPlan plan,float time,LivingEntityPatch<?> patch){
        if(drew.add(plan))LogUtils.getLogger().info("[EFPI-GUARD-RETARGET] draw confirmed time={} tracks={} entity={} entityId={}",time,plan.ratios().keySet(),
                patch.getOriginal().getType(),patch.getOriginal().getId());
    }
    public static Pose raw(DynamicAnimation animation,LivingEntityPatch<?> patch,float time,Pose nativePose){
        var scope=SCOPE.get();
        if(scope==null||scope.generation()!=generation||scope.patch()!=patch||scope.animation()!=animation||nativePose==null)return nativePose;
        try{
            if(scope.animation().getAnimationClip()!=scope.clip())return nativePose;
            double weight=GuardBreakVisualPlan.weight(time,scope.clip().getClipTime());
            if(weight==0)return nativePose;
            var result=apply(scope.plan(),weight,nativePose);
            if(DIAGNOSTICS&&result!=nativePose)noteDraw(scope.plan(),time,patch);
            return result;
        }catch(RuntimeException|LinkageError failure){return nativePose;}
    }
    static Pose apply(GuardBreakVisualPlan plan,double weight,Pose nativePose){
        if(!Double.isFinite(weight)||weight<=0||weight>1)return nativePose;
        var original=nativePose.getJointTransformData();
        Map<String,JointTransform> replacements=new HashMap<>();
        for(var entry:plan.ratios().entrySet()){
            var old=original.get(entry.getKey());
            if(!EpicFightClipAdapter.plain(old))return nativePose;
            var p=old.translation();var q=old.rotation();var s=old.scale();
            double ratio=entry.getValue();
            if(!GuardBreakVisualPlan.allowedDelta(p.x,p.y,p.z,ratio))return nativePose;
            if(!Float.isFinite(q.x())||!Float.isFinite(q.y())||!Float.isFinite(q.z())||!Float.isFinite(q.w())
                    ||!Float.isFinite(s.x)||!Float.isFinite(s.y)||!Float.isFinite(s.z))return nativePose;
            double factor=1+(ratio-1)*weight;
            replacements.put(entry.getKey(),JointTransform.fromPrimitives((float)(p.x*factor),
                    (float)(p.y*factor),(float)(p.z*factor),q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z));
        }
        var result=new Pose();
        result.getJointTransformData().putAll(original);
        result.getJointTransformData().putAll(replacements);
        return result;
    }
}
