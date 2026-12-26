package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import net.shelmarow.combat_evolution.gameassets.ExecutionSkillAnimations;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import java.util.*;
import java.util.function.Supplier;

/** Automatic normal-game visual correction for EFPI-owned humanoids only.
 * Guard and confirmed native CE victim clips share the render-scoped sampler.
 * The server animation, pairing, timing, placement and eligibility stay native. */
public final class ClientGuardBreakRetarget {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableGuardBreakVisualRetarget");
    private static final boolean PAIR_DISABLED=Boolean.getBoolean("efpi.disableExecutionVisualRetarget");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics")||Boolean.getBoolean("efpi.guardBreakVisualRetargetDiagnostics");
    private static final int MAX_MODELS=128,MAX_RIGS=1024,MAX_SOURCES=32;
    private static final Map<Armature,Optional<SkeletonProfile>> rigs=new WeakHashMap<>();
    private static final Map<PlanKey,GuardBreakVisualPlan.Assessment> models=new LinkedHashMap<>(16,.75f,true);
    private static final Set<GuardBreakVisualPlan> drew=Collections.newSetFromMap(new WeakHashMap<>());
    private enum Role { GUARD_BREAK, EXECUTION, ASSASSINATION, NATIVE_PAIR }
    private static final Set<String> rejectedProofs=new LinkedHashSet<>();
    // SourceState deliberately has identity equality; cache keys never hash clip contents.
    private static final class SourceState {
        final AnimationClip raw;
        final Armature rig;
        final SkeletonProfile profile;
        final PoseRetargeter.Clip channels;
        final String digest;
        SourceState(AnimationClip raw,Armature rig,SkeletonProfile profile,PoseRetargeter.Clip channels){
            this.raw=raw;this.rig=rig;this.profile=profile;this.channels=channels;this.digest=channels==null?null:AnimationEvidenceDigest.clip(channels);
        }
    }
    private static final Map<StaticAnimation,SourceState> sources=new IdentityHashMap<>();
    private record PlanKey(SourceState source,String target,Role role) {}
    private static volatile long generation;
    private static long workTick=Long.MIN_VALUE;
    private static int work;
    private record Scope(LivingEntityPatch<?> patch,StaticAnimation animation,AnimationClip clip,
                         GuardBreakVisualPlan plan,long generation,Role role,SourceState source,
                         SkeletonProfile target,Sample sample,ExecutionVisualBinding visual){}
    private static final class Sample {
        float time=Float.NaN;
        boolean seen,ambiguous;
        void note(float value){
            if(seen&&Float.compare(time,value)!=0)ambiguous=true;
            time=value;seen=true;
        }
    }
    private static final ThreadLocal<Scope> SCOPE=new ThreadLocal<>();
    private ClientGuardBreakRetarget(){}

    public static synchronized void clear(){
        generation++; ClientRuntimeContact.clear(); ClientPairVisualCorrection.clear(); rigs.clear(); models.clear(); drew.clear(); sources.clear();rejectedProofs.clear();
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
    private static String tag(Role role){
        return role==Role.GUARD_BREAK?"[EFPI-GUARD-RETARGET]":"[EFPI-PAIR-RETARGET]";
    }
    private static synchronized Scope prepare(LivingEntityPatch<?> patch,Armature target,
                                               StaticAnimation animation,long tick,Role role,ExecutionVisualBinding visual){
        if(tick!=workTick){workTick=tick;work=0;}
        var raw=animation.getAnimationClip();
        var armature=animation.getArmature();
        if(animation.isInvalid()||raw==null||armature==null||armature.isEmpty())return null;
        var source=armature.get();
        if(source==null||source==target)return null;
        var known=sources.get(animation);
        if(known==null||known.raw!=raw||known.rig!=source){
            if(work>=4)return null;
            work++;
            if(known!=null){
                var old=known;
                models.keySet().removeIf(k->k.source()==old);
                sources.remove(animation);
                generation++;
            }
            if(sources.size()>=MAX_SOURCES){
                var iterator=sources.values().iterator();var evicted=iterator.next();iterator.remove();
                models.keySet().removeIf(k->k.source()==evicted);generation++;
            }
            var shape=profile(source).orElse(null);
            PoseRetargeter.Clip channels=null;
            String reason="SOURCE_RIG_UNAVAILABLE";
            if(shape!=null){
                long keys=0;
                boolean bounded=raw.getJointTransforms().size()<=PoseRetargeter.MAX_TRACKS;
                if(bounded)for(var sheet:raw.getJointTransforms().values()){
                    if(sheet==null||sheet.getKeyframes()==null){bounded=false;break;}
                    keys+=sheet.getKeyframes().length;
                    if(keys>GuardBreakVisualPlan.MAX_KEYS){bounded=false;break;}
                }
                if(bounded){
                    var inspected=EpicFightClipAdapter.inspect(shape.fingerprint(),raw);
                    if(inspected.available())channels=inspected.clip();
                    else reason=inspected.reason();
                }else reason="SOURCE_KEY_BUDGET";
            }
            known=new SourceState(raw,source,shape,channels);
            sources.put(animation,known);
            if(DIAGNOSTICS&&channels==null)LogUtils.getLogger().info("{} result=NATIVE role={} clip={} reason={} entity={} entityId={}",
                    tag(role),role,animation.getRegistryName(),reason,patch.getOriginal().getType(),patch.getOriginal().getId());
        }
        if(known.channels==null)return null;
        if(role!=Role.GUARD_BREAK&&(visual==null||!visual.matchesVictim(animation.getRegistryName().toString(),known.digest))){
            if(DIAGNOSTICS&&visual!=null){
                String reason=visual.victimClip()+"|"+visual.victimDigest()+"|"+known.digest;
                if(rejectedProofs.size()<128&&rejectedProofs.add(reason))LogUtils.getLogger().info("{} result=NATIVE role={} clip={} reason=SERVER_ASSET_MISMATCH",tag(role),role,animation.getRegistryName());
            }
            return null;
        }
        if(!rigs.containsKey(target)&&work>=4)return null;
        if(!rigs.containsKey(target))work++;
        var targetShape=profile(target);
        if(targetShape.isEmpty())return null;
        var key=new PlanKey(known,targetShape.get().fingerprint(),role);
        var assessment=models.get(key);
        if(assessment==null){
            if(work>=4)return null;
            work++;
            assessment=role==Role.GUARD_BREAK
                    ?GuardBreakVisualPlan.assess(known.profile,targetShape.get(),known.channels)
                    :GuardBreakVisualPlan.assessPaired(known.profile,targetShape.get(),known.channels);
            models.put(key,assessment);
            if(models.size()>MAX_MODELS)models.remove(models.keySet().iterator().next());
            if(DIAGNOSTICS)LogUtils.getLogger().info("{} source={} target={} result={} entity={} entityId={} role={} clip={} reason={} ratios={} nativeTracks={}",
                    tag(role),known.profile.fingerprint(),key.target(),assessment.plan().isPresent()?"AUTO_VISUAL":"NATIVE",
                    patch.getOriginal().getType(),patch.getOriginal().getId(),role,animation.getRegistryName(),assessment.reason(),
                    assessment.plan().map(GuardBreakVisualPlan::ratios).orElse(Map.of()),assessment.nativeTracks());
        }
        // Contact correction is independent of whether a moving local channel needed scaling.
        boolean contactOnly=(ClientRuntimeContact.enabled()||(role!=Role.GUARD_BREAK&&ClientPairVisualCorrection.enabled()))
                &&(assessment.reason().equals("NO_SAFE_MOVING_TRACK")
                ||assessment.reason().equals("IDENTICAL_BIND_RIG"));
        return assessment.plan().isPresent()||contactOnly?new Scope(patch,animation,raw,
                assessment.plan().orElse(null),generation,role,known,targetShape.get(),new Sample(),visual):null;
    }
    public static Pose render(boolean owned,LivingEntityPatch<?> patch,Armature rig,Animator animator,Supplier<Pose> nativeSample){
        return render(owned,patch,rig,animator,()->null,nativeSample);
    }
    public static Pose render(boolean owned,LivingEntityPatch<?> patch,Armature rig,Animator animator,
                              Supplier<SkinnedMesh> mesh,Supplier<Pose> nativeSample){
        return render(owned,patch,rig,animator,Float.NaN,mesh,nativeSample);
    }
    public static Pose render(boolean owned,LivingEntityPatch<?> patch,Armature rig,Animator animator,float partial,
                              Supplier<SkinnedMesh> mesh,Supplier<Pose> nativeSample){
        Scope prior=SCOPE.get();SCOPE.remove();
        try{
            if(owned&&(!DISABLED||!PAIR_DISABLED)&&!ClientAnimationPreview.comparisonActive()){
                try{
                    var entity=patch.getOriginal();
                    if(entity!=null&&entity.level().isClientSide()&&entity.isAlive()&&!entity.isRemoved()
                            &&rig==patch.getArmature()){
                        var player=animator.getPlayerFor(null);
                        if(player!=null&&!player.isEmpty()&&!player.isEnd()){
                            var current=player.getAnimation();
                            if(current!=null&&!current.isEmpty()&&current==player.getRealAnimation()
                                    &&current.registryName()!=null
                                    &&AnimationManager.byKey(current.registryName().toString())==current){
                                Role role=null;
                                ExecutionVisualBinding visual=null;
                                AnimationManager.AnimationAccessor<? extends StaticAnimation> guard=Animations.BIPED_COMMON_NEUTRALIZED;
                                if(!DISABLED&&current==guard&&patch.getHitAnimation(StunType.NEUTRALIZE)==guard){
                                    var state=ClientPostureStore.get(entity.getId(),entity.getUUID());
                                    if(state!=null&&state.broken&&PostureExecutionEligibility.isGuardBreakPlaying(patch))
                                        role=Role.GUARD_BREAK;
                                }else if(!PAIR_DISABLED&&!entity.isPassenger()){
                                    visual=ClientExecutionProtection.visualBinding(entity.getId(),entity.getUUID());
                                    if(visual!=null&&visual.victimClip().equals(current.registryName().toString())
                                            &&current.get().getClass()==ExecutionHitAnimation.class){
                                        if(current==ExecutionSkillAnimations.EXECUTED_FULL
                                                ||current==ExecutionSkillAnimations.EXECUTED_FULL2)role=Role.EXECUTION;
                                        else if(current==ExecutionSkillAnimations.ASSASSINATION)role=Role.ASSASSINATION;
                                        else role=Role.NATIVE_PAIR;
                                    }
                                }
                                if(role!=null&&patch.overrideRender()){
                                    var scope=prepare(patch,rig,player.getRealAnimation().get(),entity.level().getGameTime(),role,visual);
                                    if(scope!=null)SCOPE.set(scope);
                                }
                            }
                        }
                    }
                }catch(RuntimeException|LinkageError failure){SCOPE.remove();}
            }
            Pose pose=nativeSample.get();
            boolean comparison=ClientAnimationPreview.comparisonActive()||ClientCombatPoseTrial.comparisonActive();
            if(!comparison)ClientPairVisualCorrection.observe(patch,rig,animator,partial,pose);
            var scope=SCOPE.get();
            if(scope!=null&&scope.generation()==generation&&scope.sample().seen&&!scope.sample().ambiguous&&!comparison){
                try{
                    if(scope.animation().getAnimationClip()==scope.clip()){
                        if(ClientRuntimeContact.enabled())pose=ClientRuntimeContact.apply(patch,scope.source().rig,scope.source().profile,
                                scope.source().channels,scope.clip(),rig,scope.target(),mesh.get(),
                                scope.sample().time,scope.role()!=Role.GUARD_BREAK,pose);
                        if(scope.role()!=Role.GUARD_BREAK)pose=ClientPairVisualCorrection.apply(patch,scope.source().rig,
                                scope.clip(),rig,scope.target(),scope.visual(),scope.sample().time,partial,pose);
                    }
                }catch(RuntimeException|LinkageError failure){/* Last valid pose is safe fallback. */}
            }
            return pose;
        }finally{if(prior==null)SCOPE.remove();else SCOPE.set(prior);}
    }
    private static synchronized void noteDraw(Scope scope,float time){
        if(drew.add(scope.plan()))LogUtils.getLogger().info("{} draw confirmed time={} tracks={} entity={} entityId={} role={} clip={}",
                tag(scope.role()),time,scope.plan().ratios().keySet(),scope.patch().getOriginal().getType(),
                scope.patch().getOriginal().getId(),scope.role(),scope.animation().getRegistryName());
    }
    public static Pose raw(DynamicAnimation animation,LivingEntityPatch<?> patch,float time,Pose nativePose){
        var scope=SCOPE.get();
        if(scope==null||scope.generation()!=generation||scope.patch()!=patch||scope.animation()!=animation||nativePose==null)return nativePose;
        try{
            if(scope.animation().getAnimationClip()!=scope.clip())return nativePose;
            scope.sample().note(time);
            if(scope.plan()==null)return nativePose;
            double weight=GuardBreakVisualPlan.weight(time,scope.clip().getClipTime());
            if(weight==0)return nativePose;
            var result=apply(scope.plan(),weight,nativePose);
            if(DIAGNOSTICS&&result!=nativePose)noteDraw(scope,time);
            return result;
        }catch(RuntimeException|LinkageError failure){return nativePose;}
    }
    static Pose apply(GuardBreakVisualPlan plan,double weight,Pose nativePose){
        if(!Double.isFinite(weight)||weight<=0||weight>1)return nativePose;
        var original=nativePose.getJointTransformData();
        Map<String,JointTransform> replacements=new HashMap<>();
        double totalDelta=0;
        for(var entry:plan.ratios().entrySet()){
            var old=original.get(entry.getKey());
            if(!EpicFightClipAdapter.plain(old))return nativePose;
            var p=old.translation();var q=old.rotation();var s=old.scale();
            double ratio=entry.getValue();
            if(!GuardBreakVisualPlan.allowedDelta(p.x,p.y,p.z,ratio))return nativePose;
            totalDelta+=Math.hypot(Math.hypot(p.x,p.y),p.z)*Math.abs(ratio-1);
            if(!plan.allowedTotal(totalDelta))return nativePose;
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
