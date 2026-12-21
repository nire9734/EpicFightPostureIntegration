package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.animation.registry.MinecraftTerrainProbe;
import dev.nire9734.epicfightposture.animation.registry.PairExecutionSession;
import dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.Point;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.Optional;

/** Read-only bridge for future managed runtime. Reuses exact native task
 * observation; does not register, finish, remove or replace CE tasks. */
public final class ExecutionSessionObservation {
    public static Optional<PairExecutionSession.Frame> capture(ServerLevel level,ExecutionTask task,
            PairExecutionSession.Identity id,long currentGeneration,double verifiedElapsed,boolean nativeFinishCallback){
        try {
            if(level==null||task==null||id==null||!level.getServer().isSameThread()
                    ||!((Object)task instanceof ExecutionTaskState.TaskView view))return Optional.empty();
            LivingEntity a=view.efpi$executor(),v=view.efpi$target();
            if(a==null||v==null)return Optional.empty();
            boolean valid=valid(level,a)&&valid(level,v)&&a.getUUID().equals(id.attacker())
                    &&v.getUUID().equals(id.victim())&&level.dimension().location().toString().equals(id.world())
                    &&currentGeneration==id.generation();
            boolean finished=nativeFinishCallback&&task.isFinished();
            boolean exact=view.efpi$startConfirmed()&&ExecutionTaskState.nativeTaskFor(v)==task
                    &&(!task.isFinished()||finished);
            var type=view.efpi$executionType();
            boolean clips=type!=null&&id.attackerClip().equals(type.executionAnimation().registryName().toString())
                    &&id.victimClip().equals(type.executedAnimation().registryName().toString())
                    &&matches(a,id.attackerClip(),finished)&&matches(v,id.victimClip(),finished);
            return Optional.of(new PairExecutionSession.Frame(id,level.getGameTime(),verifiedElapsed,exact,clips,valid,finished,
                    point(a),point(v),MinecraftTerrainProbe.body(a),MinecraftTerrainProbe.body(v),yaw(a),yaw(v)));
        }catch(RuntimeException|LinkageError failure){
            HookGuard.report("managed execution session observation",failure);return Optional.empty();
        }
    }
    public static Optional<PairExecutionSession.PreStart> preStart(ServerLevel level,LivingEntity a,LivingEntity v){
        try {
            if(level==null||!level.getServer().isSameThread()||!valid(level,a)||!valid(level,v)||a==v)return Optional.empty();
            return Optional.of(new PairExecutionSession.PreStart(point(a),point(v),MinecraftTerrainProbe.body(a),MinecraftTerrainProbe.body(v)));
        }catch(RuntimeException|LinkageError failure){return Optional.empty();}
    }
    private static boolean valid(ServerLevel level,LivingEntity e){
        return e!=null&&e.level()==level&&!e.isRemoved()&&e.isAlive()&&(!(e instanceof ServerPlayer p)
                ||level.getServer().getPlayerList().getPlayer(p.getUUID())==p);
    }
    private static Point point(LivingEntity e){return new Point(e.getX(),e.getY(),e.getZ());}
    private static double yaw(LivingEntity e){
        var patch=EpicFightCapabilities.getEntityPatch(e,LivingEntityPatch.class);
        return patch==null?Double.NaN:patch.getYRot();
    }
    private static boolean matches(LivingEntity e,String expected,boolean endedAllowed){
        if(!endedAllowed)return ExecutionTaskState.matchesPlayback(e,expected);
        var patch=EpicFightCapabilities.getEntityPatch(e,LivingEntityPatch.class);
        if(patch==null)return false;
        var player=patch.getAnimator().getPlayerFor(null);
        if(player==null)return false;
        var clip=player.getRealAnimation();
        return clip!=null&&!clip.isEmpty()&&expected.equals(clip.registryName().toString());
    }
    private ExecutionSessionObservation(){}
}
