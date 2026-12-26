package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.HookGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.animation.property.AnimationProperty.ActionAnimationProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;

/**
 * First native terrain integration. Only changes the CE-selected pre-start
 * transform, never animation clocks, actor positions, task or effects.
 * Root-coordinate projection is a preference hint, not reviewed world motion.
 */
public final class RuntimeTerrainPlacement {
    private static final Logger LOG=LoggerFactory.getLogger("EFPI Runtime Terrain");
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableRuntimeTerrain");
    private static final boolean TRACE=Boolean.getBoolean("efpi.runtimeDiagnostics")||Boolean.getBoolean("efpi.runtimeTerrainDiagnostics");
    private static final int ROOT_SAMPLES=8;
    private static final int[] ANGLES={15,-15,30,-30,45,-45,60,-60,90,-90,120,-120,180};
    private static final Limits LIMITS=new Limits(.18);
    private record Motion(List<Point> points,OpenMatrix4f root,float mirror){}
    private record Candidate(ExecutionHandler.ExecutionTransform transform,NativeTerrainChoice.Check check,String label){}
    private RuntimeTerrainPlacement(){}

    public static ExecutionHandler.ExecutionTransform choose(Level level,LivingEntity executor,LivingEntity victim,
            Vec3 offset,ExecutionTypeManager.Type type,ExecutionHandler.ExecutionTransform nativeResult,boolean generic){
        var baseline=nativeResult!=null&&(!generic||ExecutionRange.executionDestinationAllowed(executor,nativeResult.position()))
                ?nativeResult:null;
        try{
            if(DISABLED)return unchanged(executor,victim,type,baseline,"DISABLED");
            if(!(level instanceof ServerLevel server)||!server.getServer().isSameThread()
                    ||!(executor instanceof ServerPlayer)||victim instanceof Player
                    ||executor==victim||executor.level()!=level||victim.level()!=level
                    ||!executor.isAlive()||!victim.isAlive()||victim.isMultipartEntity()
                    ||!ExecutionRange.isBuiltInExecutionType(type)||offset==null
                    ||!grounded(executor)||!grounded(victim))
                return unchanged(executor,victim,type,baseline,"NATIVE_SCOPE");
            var a=EpicFightCapabilities.getEntityPatch(executor,LivingEntityPatch.class);
            var v=EpicFightCapabilities.getEntityPatch(victim,LivingEntityPatch.class);
            if(a==null||v==null||v instanceof CustomExecuteEntity)
                return unchanged(executor,victim,type,baseline,"CUSTOM_OR_UNKNOWN_ANCHOR");
            var attack=type.executionAnimation(); var hit=type.executedAnimation();
            if(attack==null||hit==null||attack.isEmpty()||hit.isEmpty()
                    ||attack.registryName()==null||hit.registryName()==null
                    ||AnimationManager.byKey(attack.registryName().toString())!=attack
                    ||AnimationManager.byKey(hit.registryName().toString())!=hit
                    ||attack.get().getClass()!=ExecutionAttackAnimation.class||hit.get().getClass()!=ExecutionHitAnimation.class)
                return unchanged(executor,victim,type,baseline,"UNKNOWN_PAIR");
            boolean rear=type==ExecutionTypeManager.ASSASSINATION_DAGGER_TYPE
                    ||type==ExecutionTypeManager.ASSASSINATION_COLOSSALSWORD_TYPE;
            Motion am=motion(attack.get(),a),vm=motion(hit.get(),v);
            var probe=new MinecraftTerrainProbe(server,executor,victim);
            Candidate original=baseline==null?null:inspect(baseline,executor,victim,type,rear,probe,am,vm,"NATIVE");
            if(original!=null&&original.check.placementSafe()
                    &&(original.check.preview()==null||original.check.preferred())){
                log(executor,victim,type,"NATIVE",original,List.of(),original,am,vm);
                return baseline;
            }
            List<Candidate> candidates=new ArrayList<>();
            float reference=nativeResult!=null?nativeResult.yaw():victim.getYRot();
            if(Float.isFinite(reference)&&finite(offset)&&offset.lengthSqr()<=36){
                for(int delta:ANGLES){
                    if(rear&&Math.abs(delta)>45)continue;
                    float yaw=reference+delta;
                    Vec3 requested=position(victim.position(),offset,yaw);
                    // No chunk loading for additional probes. Native standability
                    // retains its collision, view and vertical tolerance tests.
                    if(!loaded(server,executor,victim,requested))continue;
                    Vec3 p=ExecutionHandler.canStandHere(level,requested,executor,victim,.5f);
                    if(p==null||!finite(p)||!ExecutionRange.executionDestinationAllowed(executor,p))continue;
                    if(nativeResult!=null&&p.distanceToSqr(nativeResult.position())>9)continue;
                    if(rear&&!sameRearSector(executor,victim,p))continue;
                    var transform=new ExecutionHandler.ExecutionTransform(p,yaw);
                    // RUNTIME.6 only introduces new flat-ground placements.
                    if(!levelPlacement(executor,victim,p))continue;
                    var candidate=inspect(transform,executor,victim,type,rear,probe,am,vm,"yaw"+delta);
                    candidates.add(candidate);
                    if(candidate.check.preferred())break;
                }
            }
            var decision=NativeTerrainChoice.select(original==null?null:original.check,
                    candidates.stream().map(Candidate::check).toList());
            Candidate chosen=decision.index()==0?original:decision.index()>0?candidates.get(decision.index()-1):null;
            log(executor,victim,type,decision.outcome().name(),original,candidates,chosen,am,vm);
            return chosen==null?null:chosen.transform;
        }catch(RuntimeException|LinkageError failure){
            HookGuard.report("runtime terrain placement",failure);
            return unchanged(executor,victim,type,baseline,"ADAPTER_UNAVAILABLE");
        }
    }

    private static boolean grounded(LivingEntity e){
        return e.onGround()&&!e.isPassenger()&&!e.isVehicle()&&!e.isInWater()&&!e.isInLava()
                &&!e.isNoGravity()&&Math.abs(e.getDeltaMovement().y)<.15;
    }
    private static boolean levelPlacement(LivingEntity a,LivingEntity v,Vec3 p){
        return Math.abs(a.getY()-p.y)<=.1&&Math.abs(v.getY()-p.y)<=.1;
    }
    private static boolean finite(Vec3 p){
        return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);
    }
    private static boolean loaded(ServerLevel level,LivingEntity a,LivingEntity v,Vec3 p){
        if(!finite(p)||p.y<level.getMinBuildHeight()+2||p.y>level.getMaxBuildHeight()-4
                ||Math.abs(p.x)>30_000_000||Math.abs(p.z)>30_000_000)return false;
        double margin=Math.max(2, a.getBbWidth()/2.0+1);
        if(!Double.isFinite(margin)||margin>5)return false;
        int x0=((int)Math.floor(Math.min(p.x,Math.min(a.getX(),v.getX()))-margin))>>4;
        int x1=((int)Math.floor(Math.max(p.x,Math.max(a.getX(),v.getX()))+margin))>>4;
        int z0=((int)Math.floor(Math.min(p.z,Math.min(a.getZ(),v.getZ()))-margin))>>4;
        int z1=((int)Math.floor(Math.max(p.z,Math.max(a.getZ(),v.getZ()))+margin))>>4;
        if(x1-x0>3||z1-z0>3)return false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if(!level.hasChunkAt(new BlockPos(x<<4,(int)p.y,z<<4)))return false;
        return true;
    }
    private static Vec3 position(Vec3 anchor,Vec3 offset,float yaw){
        double r=Math.toRadians(yaw);
        return anchor.add(-Math.sin(r)*offset.x+Math.cos(r)*offset.z,offset.y,
                Math.cos(r)*offset.x+Math.sin(r)*offset.z);
    }
    private static boolean sameRearSector(LivingEntity executor,LivingEntity victim,Vec3 position){
        Vec3 start=executor.position().subtract(victim.position()),end=position.subtract(victim.position());
        double len=Math.hypot(start.x,start.z)*Math.hypot(end.x,end.z);
        return len>1e-6&&(start.x*end.x+start.z*end.z)/len>=Math.cos(Math.PI/4);
    }

    private static Candidate inspect(ExecutionHandler.ExecutionTransform transform,LivingEntity a,LivingEntity v,
            ExecutionTypeManager.Type type,boolean rear,MinecraftTerrainProbe probe,Motion am,Motion vm,String label){
        if(!finite(transform.position())||!Float.isFinite(transform.yaw()))
            return new Candidate(transform,new NativeTerrainChoice.Check(Status.INVALID_INPUT,null),label);
        if(!levelPlacement(a,v,transform.position()))
            return new Candidate(transform,new NativeTerrainChoice.Check(Status.UNKNOWN_TRAJECTORY,null),label);
        Point ap=point(a.position()),vp=point(v.position()),dest=point(transform.position());
        var ab=MinecraftTerrainProbe.body(a);var vb=MinecraftTerrainProbe.body(v);
        var placement=probe.validateCurrent(trace(ab,List.of(ap,dest),"native placement corridor"),
                trace(vb,List.of(vp,vp),"victim stationary placement"),LIMITS);
        if(!placement.safeSnapshot()||am==null||vm==null)
            return new Candidate(transform,new NativeTerrainChoice.Check(placement.status(),null),label);
        double facing=Math.toDegrees(Math.atan2(v.getZ()-dest.z(),v.getX()-dest.x()))-90;
        float ayaw=(float)facing+type.rotationOffset();
        float vyaw=rear?(float)facing:transform.yaw();
        var actor=project(am,dest,ayaw);
        var victim=project(vm,vp,vyaw);
        // Forecast from authored root channel only; EF may dynamically modify it.
        var predicted=TerrainPathValidator.validate(trace(ab,actor,"raw root projection (advisory)"),
                trace(vb,victim,"raw victim projection (advisory)"),LIMITS,probe);
        return new Candidate(transform,new NativeTerrainChoice.Check(placement.status(),predicted.status()),label);
    }

    private static Point point(Vec3 p){return new Point(p.x,p.y,p.z);}
    private static Trace trace(Box body,List<Point> points,String evidence){
        List<Knot> knots=new ArrayList<>();List<Span> spans=new ArrayList<>();
        for(int i=0;i<points.size();i++){
            knots.add(new Knot(i,points.get(i)));
            if(i>0)spans.add(new Span(Phase.GROUNDED,0));
        }
        return new Trace(evidence,body,knots,spans);
    }

    private static Motion motion(StaticAnimation animation,LivingEntityPatch<?> patch){
        try{
            // Explicit vertical/carried or custom coordinate behavior is not
            // inferred from a visual joint track. Default EF distance tracing
            // is allowed only as an advisory raw projection.
            if(animation.isInvalid()||animation.isRepeat()
                    ||animation.getProperty(ActionAnimationProperty.MOVE_VERTICAL).orElse(false)
                    ||animation.getProperty(ActionAnimationProperty.NO_GRAVITY_TIME).isPresent()
                    ||animation.getProperty(ActionAnimationProperty.COORD).isPresent()
                    ||animation.getProperty(ActionAnimationProperty.AFFECT_SPEED).orElse(false)
                    ||animation.getProperty(ActionAnimationProperty.COORD_GET).orElse(MoveCoordFunctions.MODEL_COORD)
                            !=MoveCoordFunctions.MODEL_COORD)return null;
            var begin=animation.getProperty(ActionAnimationProperty.COORD_SET_BEGIN).orElse(MoveCoordFunctions.RAW_COORD);
            var tick=animation.getProperty(ActionAnimationProperty.COORD_SET_TICK).orElse(MoveCoordFunctions.RAW_COORD);
            if((begin!=MoveCoordFunctions.RAW_COORD&&begin!=MoveCoordFunctions.TRACE_TARGET_DISTANCE)
                    ||(tick!=MoveCoordFunctions.RAW_COORD&&tick!=MoveCoordFunctions.TRACE_TARGET_DISTANCE))return null;
            float duration=animation.getTotalTime();
            var sheet=animation.getCoord();
            if(!Float.isFinite(duration)||duration<=0||duration>20||sheet==null
                    ||sheet.getKeyframes()==null||sheet.getKeyframes().length==0||sheet.getKeyframes().length>8192)return null;
            var joint=patch.getArmature().searchJointByName("Root");
            if(joint==null)return null;
            var root=new OpenMatrix4f(joint.getLocalTransform()).removeTranslation();
            float mirror=1;
            // Forge's MODEL_COORD mirrors X; NeoForge 21.18 does not expose this method.
            try{
                var sign=LivingEntityPatch.class.getMethod("getMirrorSign").invoke(patch);
                if(!(sign instanceof Number n)||Math.abs(n.floatValue())!=1)return null;
                mirror=n.floatValue();
            }catch(NoSuchMethodException absent){/* NeoForge */}
            List<Point> points=new ArrayList<>();
            for(int i=0;i<=ROOT_SAMPLES;i++){
                var p=sheet.getInterpolatedTranslation(duration*i/ROOT_SAMPLES);
                if(p==null||!Float.isFinite(p.x)||!Float.isFinite(p.y)||!Float.isFinite(p.z)
                        ||Math.abs(p.x)>8||Math.abs(p.y)>8||Math.abs(p.z)>8)return null;
                points.add(new Point(p.x,p.y,p.z));
            }
            return new Motion(List.copyOf(points),root,mirror);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return null;}
    }
    private static List<Point> project(Motion m,Point origin,float yaw){
        var basis=MathUtils.getModelMatrixIntegral(0,0,0,0,0,0,0,0,yaw,yaw,1,1,1,1)
                .removeTranslation().removeScale().mulBack(m.root);
        List<Point> result=new ArrayList<>();Point first=m.points.get(0);
        for(Point p:m.points){
            double x=(p.x()-first.x())*m.mirror,y=p.y()-first.y(),z=p.z()-first.z();
            // EF MODEL_COORD returns the negative world X/Z delta of the channel.
            result.add(new Point(origin.x()-(basis.m00*x+basis.m10*y+basis.m20*z),origin.y(),
                    origin.z()-(basis.m02*x+basis.m12*y+basis.m22*z)));
        }
        return result;
    }

    private static ExecutionHandler.ExecutionTransform unchanged(LivingEntity a,LivingEntity v,ExecutionTypeManager.Type type,
            ExecutionHandler.ExecutionTransform baseline,String reason){
        if(TRACE)LOG.info("[EFPI-RUNTIME-TERRAIN] result=NATIVE_SCOPE reason={} executor={} target={} type={}",
                reason,a==null?"?":a.getId(),v==null?"?":v.getId(),type==null?"?":type.executionAnimation());
        return baseline;
    }
    private static String summary(Candidate c){
        return c==null?"none":c.label+" pos="+c.transform.position()+" yaw="+c.transform.yaw()
                +" placement="+c.check.placement()+" rootPreview="+(c.check.preview()==null?"UNAVAILABLE":c.check.preview());
    }
    private static void log(LivingEntity a,LivingEntity v,ExecutionTypeManager.Type type,String outcome,
                            Candidate original,List<Candidate> attempts,Candidate chosen,Motion am,Motion vm){
        if(!TRACE&&!("ALTERNATIVE".equals(outcome)||"REJECTED".equals(outcome)))return;
        LOG.info("[EFPI-RUNTIME-TERRAIN] result={} gameTime={} executor={} target={} weaponClip={} victimClip={} original={} chosen={} candidates={} rootHint={} (not physical proof)",
                outcome,v.level().getGameTime(),a.getId(),v.getId(),type.executionAnimation().registryName(),type.executedAnimation().registryName(),
                summary(original),summary(chosen),attempts.size(),am!=null&&vm!=null);
        if(TRACE&&!attempts.isEmpty())LOG.info("[EFPI-RUNTIME-TERRAIN] alternatives={}",attempts.stream().map(RuntimeTerrainPlacement::summary).toList());
    }
}
