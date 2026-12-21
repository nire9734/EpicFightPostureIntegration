package dev.nire9734.epicfightposture.animation.registry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;

/** Common server-only adapter. Reads actual collision shapes without moving either actor.
 * Not wired to CE attempts until verified motion provenance and placement integration exist. */
public final class MinecraftTerrainProbe implements WorldProbe {
    private static final int MAX_CELLS=4096,MAX_SHAPES=256;
    private int remainingCells=65_536; // one probe per candidate evaluation
    private final ServerLevel level;
    private final LivingEntity attacker,victim;
    public MinecraftTerrainProbe(ServerLevel level,LivingEntity attacker,LivingEntity victim){
        if(level==null||attacker==null||victim==null||attacker==victim)
            throw new IllegalArgumentException("invalid actors");
        this.level=level;this.attacker=attacker;this.victim=victim;
    }
    /** Actual current AABB relative to entity origin, not visual root or model height. */
    public static Box body(LivingEntity entity){
        AABB a=entity.getBoundingBox();
        return new Box(a.minX-entity.getX(),a.minY-entity.getY(),a.minZ-entity.getZ(),
                a.maxX-entity.getX(),a.maxY-entity.getY(),a.maxZ-entity.getZ());
    }
    /** Entry point for future CE adapter: reject plans that omit either actor's
     * actual pre-placement position or understate the current collision box. */
    public Result validateCurrent(Trace attackerTrace,Trace victimTrace,Limits limits){
        try {
            if(!level.getServer().isSameThread()||attacker.level()!=level||victim.level()!=level)
                return new Result(Status.UNAVAILABLE_WORLD,null,0,0,"not on actor server thread",0);
            if(!matchesCurrent(attackerTrace,attacker))
                return new Result(Status.UNKNOWN_TRAJECTORY,Actor.ATTACKER,0,0,"attacker start/body mismatch",0);
            if(!matchesCurrent(victimTrace,victim))
                return new Result(Status.UNKNOWN_TRAJECTORY,Actor.VICTIM,0,0,"victim start/body mismatch",0);
            return TerrainPathValidator.validate(attackerTrace,victimTrace,limits,this);
        }catch(RuntimeException|LinkageError failure){
            return new Result(Status.UNAVAILABLE_WORLD,null,0,0,"current actor geometry unavailable",0);
        }
    }
    private static boolean matchesCurrent(Trace trace,LivingEntity actor){
        if(trace==null)return false;
        var p=trace.knots().get(0).origin();
        var b=trace.relativeBody();var actual=body(actor);double eps=1e-7;
        return Math.abs(p.x()-actor.getX())<=eps&&Math.abs(p.y()-actor.getY())<=eps
                &&Math.abs(p.z()-actor.getZ())<=eps
                &&b.minX()<=actual.minX()+eps&&b.minY()<=actual.minY()+eps&&b.minZ()<=actual.minZ()+eps
                &&b.maxX()>=actual.maxX()-eps&&b.maxY()>=actual.maxY()-eps&&b.maxZ()>=actual.maxZ()-eps;
    }
    /** Detached search entry point. Reviewer must verify provider motion and
     * contact/placement policy; this adapter only adds live actor geometry. */
    public static PairTerrainSearch.Result searchCurrent(ServerLevel level,LivingEntity attacker,LivingEntity victim,
            PairTerrainSearch.Plan original,java.util.List<PairTerrainSearch.Plan> alternatives,
            PairTerrainSearch.Policy policy,Limits limits,PairTerrainSearch.Reviewer reviewer){
        if(level==null||attacker==null||victim==null||attacker==victim||reviewer==null
                ||!level.getServer().isSameThread()||attacker.level()!=level||victim.level()!=level)
            return new PairTerrainSearch.Result(PairTerrainSearch.Outcome.INVALID_INPUT,null,java.util.List.of(),0,"invalid live actors");
        var start=new PairTerrainSearch.Start(new Point(attacker.getX(),attacker.getY(),attacker.getZ()),
                new Point(victim.getX(),victim.getY(),victim.getZ()));
        return PairTerrainSearch.search(original,alternatives,start,policy,limits,
                ()->new MinecraftTerrainProbe(level,attacker,victim),candidate->{
                    if(!matchesCurrent(candidate.attackerTerrain(),attacker)||!matchesCurrent(candidate.victimTerrain(),victim))
                        return new PairTerrainSearch.Review(false,"live origin or body changed");
                    return reviewer.review(candidate);
                });
    }
    @Override public Region inspect(Actor role,Box region){
        try {
            if(role==null||!level.getServer().isSameThread()||attacker.level()!=level||victim.level()!=level
                    ||!attacker.isAlive()||!victim.isAlive())return Region.unavailable(Availability.UNKNOWN);
            AABB query=new AABB(region.minX(),region.minY(),region.minZ(),region.maxX(),region.maxY(),region.maxZ());
            if(query.minY<level.getMinBuildHeight()||query.maxY>level.getMaxBuildHeight()
                    ||query.minX<level.getWorldBorder().getMinX()||query.maxX>level.getWorldBorder().getMaxX()
                    ||query.minZ<level.getWorldBorder().getMinZ()||query.maxZ>level.getWorldBorder().getMaxZ())return Region.unavailable(Availability.OUTSIDE);
            int x0=(int)Math.floor(query.minX),x1=(int)Math.ceil(query.maxX)-1;
            int y0=(int)Math.floor(query.minY),y1=(int)Math.ceil(query.maxY)-1;
            int z0=(int)Math.floor(query.minZ),z1=(int)Math.ceil(query.maxZ)-1;
            long cells=(long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
            if(cells<=0||cells>MAX_CELLS||cells>remainingCells)return Region.unavailable(Availability.BUDGET);
            remainingCells-=(int)cells;
            // Vanilla block collision iteration also inspects neighboring cells
            // for shapes extending outside their original block. Check halo chunks
            // before asking for shapes. No explicit chunk acquisition/loading.
            for(int x=(x0-1)>>4;x<=((x1+1)>>4);x++)
                for(int z=(z0-1)>>4;z<=((z1+1)>>4);z++)
                    if(!level.hasChunkAt(new BlockPos(x<<4,y0,z<<4)))
                        return Region.unavailable(Availability.UNLOADED);
            var blocks=new ArrayList<Box>();var fluids=new ArrayList<Box>();var obstacles=new ArrayList<Box>();
            LivingEntity actor=role==Actor.ATTACKER?attacker:victim;
            for(var shape:level.getBlockCollisions(actor,query)){
                for(AABB a:shape.toAabbs()){
                    blocks.add(box(a));
                    if(blocks.size()>MAX_SHAPES)return Region.unavailable(Availability.BUDGET);
                }
            }
            // Deliberately reject full cells containing any fluid, including
            // waterlogged blocks. No swimming/underwater animation policy yet.
            for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
                if(!level.getFluidState(new BlockPos(x,y,z)).isEmpty()){
                    fluids.add(new Box(x,y,z,x+1,y+1,z+1));
                    if(blocks.size()+fluids.size()>MAX_SHAPES)return Region.unavailable(Availability.BUDGET);
                }
            }
            // The two actors intentionally interact/overlap; all other
            // nonspectator entities are conservatively considered obstacles.
            for(var e:level.getEntities(actor,query,e->e!=attacker&&e!=victim&&!e.isSpectator())){
                obstacles.add(box(e.getBoundingBox()));
                if(blocks.size()+fluids.size()+obstacles.size()>MAX_SHAPES)
                    return Region.unavailable(Availability.BUDGET);
            }
            return new Region(Availability.AVAILABLE,blocks,fluids,obstacles);
        }catch(RuntimeException|LinkageError failure){return Region.unavailable(Availability.UNKNOWN);}
    }
    private static Box box(AABB a){return new Box(a.minX,a.minY,a.minZ,a.maxX,a.maxY,a.maxZ);}
}
