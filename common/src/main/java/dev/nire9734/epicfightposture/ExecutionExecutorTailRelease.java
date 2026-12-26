package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/** The executor's own ON_EXECUTION effect can end before the victim/task.
 * Exact, adopted CE task; exact native forward completion; native effect sync.
 * No alteration of the victim, task lifetime, damage, playback or arbitrary EF state.
 */
public final class ExecutionExecutorTailRelease {
    private static final Logger LOGGER=LoggerFactory.getLogger("EFPI Executor Tail");
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableExecutorTailRelease");
    private static final Map<LivingEntity,Lease> LEASES=new WeakHashMap<>();
    private static final class Lease {
        final WeakReference<ExecutionTask> task;
        final WeakReference<MobEffectInstance> effect;
        final WeakReference<AnimationPlayer> playback;
        boolean directSeen;
        float lastElapsed;
        final AssetAccessor<? extends StaticAnimation> expected;
        final ExecutionExecutorTailPolicy policy;
        final WeakReference<ServerLevel> level;
        Lease(ExecutionTask task,MobEffectInstance effect,AssetAccessor<? extends StaticAnimation> expected,ServerLevel level,AnimationPlayer playback){
            this.task=new WeakReference<>(task);this.effect=new WeakReference<>(effect);this.expected=expected;
            this.level=new WeakReference<>(level);this.playback=new WeakReference<>(playback);
            policy=new ExecutionExecutorTailPolicy(level.getGameTime(),effect.getDuration());
        }
    }
    private static boolean serverPlayer(LivingEntity entity){
        return entity instanceof ServerPlayer && entity.isAlive()&&!entity.isRemoved()
                &&entity.level() instanceof ServerLevel level&&level.getServer().isSameThread();
    }
    private static boolean owns(ExecutionTask task,LivingEntity executor){
        if(task==null||!serverPlayer(executor)||task.isFinished()
                ||!((Object)task instanceof ExecutionTaskState.TaskView view)
                ||!view.efpi$startConfirmed()||view.efpi$executor()!=executor)return false;
        var victim=view.efpi$target();
        // A killed victim may still have a native task until its scheduled finish.
        return victim!=null&&victim!=executor&&victim.level()==executor.level()
                &&ExecutionTaskState.nativeTaskFor(victim)==task;
    }
    public static boolean effectAbsent(LivingEntity actor,Supplier<MobEffectInstance> read){
        try{return !DISABLED&&serverPlayer(actor)&&read.get()==null;}
        catch(RuntimeException|LinkageError failure){HookGuard.report("executor tail effect ownership",failure);return false;}
    }
    public static void begin(ExecutionTask task,boolean effectWasAbsent,Supplier<MobEffectInstance> read){
        HookGuard.run("executor tail start",()->{
            if(!((Object)task instanceof ExecutionTaskState.TaskView view))return;
            var actor=view.efpi$executor();
            if(!owns(task,actor))return;
            LEASES.remove(actor); // a newly adopted task supersedes any previous proof
            if(DISABLED||!effectWasAbsent)return;
            var effect=read.get();
            var type=view.efpi$executionType();
            if(effect==null||effect.getAmplifier()!=1||effect.getDuration()<=0||type==null)return;
            var expected=type.executionAnimation();
            if(expected==null||expected.isEmpty()||expected.registryName()==null
                    ||AnimationManager.byKey(expected.registryName().toString())!=expected
                    ||expected.get().isInvalid()||expected.get().isRepeat())return;
            var patch=EpicFightCapabilities.getEntityPatch(actor,LivingEntityPatch.class);
            var player=patch==null?null:patch.getAnimator().getPlayerFor(null);
            if(player==null||player.getRealAnimation()!=expected||player.isEnd())return;
            var lease=new Lease(task,effect,expected,(ServerLevel)actor.level(),player);
            if(!observePlayback(lease,player))return;
            LEASES.put(actor,lease);
            if(ExecutionDiagnostics.enabled())LOGGER.info("[EFPI-EXECUTOR-RELEASE] stage=TRACKING executorId={} clip={} effectTicks={}",
                    actor.getId(),expected.registryName(),effect.getDuration());
        });
    }
    // The confirmed real clip must remain continuous until the forward end.
    // A native initial link is permitted; re-linking or rewinding after direct play is not.
    private static boolean observePlayback(Lease lease,AnimationPlayer player){
        if(player==null||lease.playback.get()!=player||player.getRealAnimation()!=lease.expected||player.isEnd())return false;
        if(player.getAnimation()!=lease.expected)return !lease.directSeen;
        float elapsed=player.getElapsedTime();
        if(!Float.isFinite(elapsed)||elapsed<0||(lease.directSeen&&elapsed+0.0001F<lease.lastElapsed))return false;
        lease.directSeen=true;lease.lastElapsed=elapsed;return true;
    }
    /** Called only immediately before the native forward terminal end call.
     * Return a short-lived token, committed only after the original callback returns normally.
     * This tolerates normal end callbacks switching to idle while still excluding links and forced ends.
     */
    public static Runnable prepareNaturalCompletion(LivingEntityPatch<?> patch,AnimationPlayer player,DynamicAnimation animation,boolean natural){
        try{
            if(!natural||patch==null||player==null||animation==null)return null;
            var actor=patch.getOriginal();
            if(!serverPlayer(actor))return null;
            var lease=LEASES.get(actor);
            if(lease==null||lease.policy.isReleased()||lease.policy.invalid()
                    ||!owns(lease.task.get(),actor)||lease.level.get()!=actor.level()
                    ||patch.getAnimator().getPlayerFor(null)!=player||lease.playback.get()!=player
                    ||player.getAnimation()!=lease.expected||player.getRealAnimation()!=lease.expected
                    ||animation!=lease.expected.get()||animation.isRepeat())return null;
            float total=animation.getTotalTime(),elapsed=player.getElapsedTime();
            if(!Float.isFinite(total)||total<=0||!Float.isFinite(elapsed)||elapsed<total
                    ||!observePlayback(lease,player))return null;
            return ()->HookGuard.run("executor tail animation end",()->{
                if(LEASES.get(actor)==lease&&owns(lease.task.get(),actor)&&lease.level.get()==actor.level()){
                    lease.policy.complete();
                    if(ExecutionDiagnostics.enabled())LOGGER.info("[EFPI-EXECUTOR-RELEASE] stage=NATURAL_END executorId={} clip={} elapsed={} total={}",
                            actor.getId(),lease.expected.registryName(),elapsed,total);
                }
            });
        }catch(RuntimeException|LinkageError failure){
            HookGuard.report("executor tail end observation",failure);return null;
        }
    }
    /** Revalidate the actual owned effect and task outside the animation callback. */
    public static void tick(ExecutionTask task,Supplier<MobEffectInstance> read,BooleanSupplier remove){
        HookGuard.run("executor tail tick",()->{
            if(!((Object)task instanceof ExecutionTaskState.TaskView view))return;
            var actor=view.efpi$executor();
            if(!serverPlayer(actor))return;
            var lease=LEASES.get(actor);
            if(lease==null||lease.task.get()!=task||lease.policy.isReleased())return;
            if(!owns(task,actor)||lease.level.get()!=actor.level()||ExecutionTaskState.hasActiveTask(actor)){LEASES.remove(actor);return;}
            if(!lease.policy.isCompleted()){
                var patch=EpicFightCapabilities.getEntityPatch(actor,LivingEntityPatch.class);
                var player=patch==null?null:patch.getAnimator().getPlayerFor(null);
                if(!observePlayback(lease,player)){
                    LEASES.remove(actor);
                    if(ExecutionDiagnostics.enabled())LOGGER.info("[EFPI-EXECUTOR-RELEASE] stage=NATIVE_FALLBACK executorId={} reason=PLAYBACK_INTERRUPTED",actor.getId());
                    return;
                }
            }
            var current=read.get();
            if(!lease.policy.observe(actor.level().getGameTime(),current==null?0:current.getDuration(),
                    current!=null&&current==lease.effect.get(),current!=null&&current.getAmplifier()==1)){
                if(lease.policy.invalid()){
                    LEASES.remove(actor);
                    if(ExecutionDiagnostics.enabled())LOGGER.info("[EFPI-EXECUTOR-RELEASE] stage=NATIVE_FALLBACK executorId={} reason=EFFECT_EXPIRED_OR_CHANGED",actor.getId());
                }
                return;
            }
            // Install the narrow duplicate-task guard BEFORE removal, including any reentrant hook.
            lease.policy.released();
            if(remove.getAsBoolean()){
                if(ExecutionDiagnostics.enabled())LOGGER.info("[EFPI-EXECUTOR-RELEASE] stage=RELEASED executorId={} victimId={} clip={} remainingEffectTicks={} nativeTaskActive=true",
                        actor.getId(),view.efpi$target().getId(),lease.expected.registryName(),current.getDuration());
            }
        });
    }
    /** Only a released executor in a still-current native task is temporarily ineligible for a NEW execution. */
    public static boolean blocksNewExecution(LivingEntity actor){
        if(!serverPlayer(actor))return false;
        try{
            var lease=LEASES.get(actor);
            if(lease==null||!lease.policy.isReleased())return false;
            if(lease.level.get()==actor.level()&&owns(lease.task.get(),actor))return true;
            LEASES.remove(actor);return false;
        }catch(RuntimeException|LinkageError failure){
            HookGuard.report("executor tail duplicate guard",failure);
            // Fail closed for a known released lease, not unrelated actors.
            var lease=LEASES.get(actor);
            return lease!=null&&lease.policy.isReleased();
        }
    }
    public static boolean blocksNewPair(LivingEntity actor,LivingEntity victim){
        return blocksNewExecution(actor)||blocksNewExecution(victim);
    }
    public static boolean blocksRegistration(Object candidate){
        return candidate instanceof ExecutionTaskState.TaskView view
                &&blocksNewPair(view.efpi$executor(),view.efpi$target());
    }
    public static void finish(ExecutionTask task){
        HookGuard.run("executor tail finish",()->{
            if(!((Object)task instanceof ExecutionTaskState.TaskView view))return;
            var actor=view.efpi$executor();
            if(actor==null||!(actor.level() instanceof ServerLevel level)||!level.getServer().isSameThread())return;
            var lease=LEASES.get(actor);
            if(lease!=null&&lease.task.get()==task)LEASES.remove(actor);
        });
    }
    private ExecutionExecutorTailRelease(){}
}
