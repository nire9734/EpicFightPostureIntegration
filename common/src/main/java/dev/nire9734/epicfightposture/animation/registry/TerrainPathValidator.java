package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Detached continuous-envelope checks. No movement, chunk loading or eligibility mutation. */
public final class TerrainPathValidator {
    private static final double EPS=1e-7;
    private static final int MAX_KNOTS=4096, MAX_SHAPES=256, MAX_QUERIES=8192;
    private static final long MAX_SUPPORT_WORK=4_000_000;
    public enum Status { SAFE_SNAPSHOT, UNKNOWN_TRAJECTORY, INVALID_INPUT, UNAVAILABLE_WORLD,
        OUTSIDE_WORLD, COLLISION, FLUID, OBSTRUCTED, UNSUPPORTED, BUDGET_EXCEEDED }
    public enum Phase { GROUNDED, AIRBORNE, CARRIED, UNKNOWN }
    public enum Actor { ATTACKER, VICTIM }
    public record Point(double x,double y,double z) {
        public Point { if(!bounded(x)||!bounded(y)||!bounded(z))throw new IllegalArgumentException("invalid point"); }
    }
    /** World or origin-relative AABB; positive volume required. */
    public record Box(double minX,double minY,double minZ,double maxX,double maxY,double maxZ) {
        public Box {
            if(!bounded(minX)||!bounded(minY)||!bounded(minZ)||!bounded(maxX)||!bounded(maxY)||!bounded(maxZ)
                    ||maxX<=minX||maxY<=minY||maxZ<=minZ)throw new IllegalArgumentException("invalid box");
        }
        Box move(Point p){return new Box(minX+p.x,minY+p.y,minZ+p.z,maxX+p.x,maxY+p.y,maxZ+p.z);}
        Box union(Box b){return new Box(Math.min(minX,b.minX),Math.min(minY,b.minY),Math.min(minZ,b.minZ),
                Math.max(maxX,b.maxX),Math.max(maxY,b.maxY),Math.max(maxZ,b.maxZ));}
        Box expand(double d){return new Box(minX-d,minY-d,minZ-d,maxX+d,maxY+d,maxZ+d);}
        boolean intersects(Box b){return minX<b.maxX-EPS&&maxX>b.minX+EPS
                &&minY<b.maxY-EPS&&maxY>b.minY+EPS&&minZ<b.maxZ-EPS&&maxZ>b.minZ+EPS;}
    }
    public record Knot(double elapsed,Point origin) {
        public Knot {if(!Double.isFinite(elapsed)||elapsed<0||origin==null)throw new IllegalArgumentException("invalid knot");}
    }
    /** Explicit bound on actual entity origin and AABB deviation between knots, not
     * sampled FK error. The caller must verify this bound and the phase provenance. */
    public record Span(Phase phase,double deviation) {
        public Span {
            if(phase==null||!Double.isFinite(deviation)||deviation<0||deviation>1)
                throw new IllegalArgumentException("invalid span");
        }
    }
    public record Trace(String evidence,Box relativeBody,List<Knot> knots,List<Span> spans) {
        public Trace {
            if(evidence==null||evidence.isBlank()||relativeBody==null||knots==null||spans==null
                    ||knots.size()<2||knots.size()>MAX_KNOTS||spans.size()!=knots.size()-1)
                throw new IllegalArgumentException("invalid trace");
            knots=List.copyOf(knots);spans=List.copyOf(spans);
            double prev=-1;
            for(var k:knots){if(k.elapsed<=prev)throw new IllegalArgumentException("nonmonotonic time");prev=k.elapsed;}
            if(knots.get(0).elapsed!=0)throw new IllegalArgumentException("missing initial origin");
        }
    }
    /** No implicit step/drop or fluid allowance. Support must cover the entire
     * horizontal swept footprint within the declared tolerance under the feet. */
    public record Limits(double maxSupportDrop) {
        public Limits {if(!Double.isFinite(maxSupportDrop)||maxSupportDrop<=EPS||maxSupportDrop>.6)
            throw new IllegalArgumentException("invalid support drop");}
    }
    public enum Availability { AVAILABLE, UNLOADED, OUTSIDE, BUDGET, UNKNOWN }
    /** Collision shape boxes and hazardous volume boxes in world space. All queried
     * shapes must be returned, not only blocks with solid full-cube collision. */
    public record Region(Availability availability,List<Box> blocks,List<Box> fluids,List<Box> obstacles) {
        public Region {
            Objects.requireNonNull(availability);
            blocks=List.copyOf(blocks);fluids=List.copyOf(fluids);obstacles=List.copyOf(obstacles);
        }
        public static Region unavailable(Availability a){return new Region(a,List.of(),List.of(),List.of());}
    }
    @FunctionalInterface public interface WorldProbe { Region inspect(Actor actor,Box region); }
    public record Result(Status status,Actor actor,double start,double end,String reason,int queries) {
        public boolean safeSnapshot(){return status==Status.SAFE_SNAPSHOT;}
    }
    private static final class Budget {int queries;long supportWork;}
    private TerrainPathValidator(){}

    /** Both traces include the pre-placement origin and end position. Ground
     * is required at both ends; explicitly evidenced airborne/carried spans
     * only skip ground testing in their interior, never obstacles or fluids. */
    public static Result validate(Trace attacker,Trace victim,Limits limits,WorldProbe world){
        return validateWindow(attacker,victim,limits,world,true,true,true,true);
    }
    /** Internal lookahead only: endpoint support may be skipped solely when
     * the reviewed physical trace explicitly marks a carried/airborne phase.
     * Full pre-placement validation still always requires both endpoints. */
    static Result validateWindow(Trace attacker,Trace victim,Limits limits,WorldProbe world,
                                 boolean attackerStart,boolean attackerEnd,boolean victimStart,boolean victimEnd){
        Budget budget=new Budget();
        try {
            if(attacker==null||victim==null||limits==null||world==null)
                return fail(Status.INVALID_INPUT,null,0,0,"missing input",budget);
            if(duration(attacker)!=duration(victim))
                return fail(Status.UNKNOWN_TRAJECTORY,null,0,0,"pair duration mismatch",budget);
            for(var role:Actor.values()){
                Trace t=role==Actor.ATTACKER?attacker:victim;
                for(var s:t.spans)if(s.phase==Phase.UNKNOWN)
                    return fail(Status.UNKNOWN_TRAJECTORY,role,0,duration(t),"unverified movement phase",budget);
                // Endpoints remain checked even for a fully airborne/carried interval.
                for(int i:new int[]{0,t.knots.size()-1}){
                    Knot k=t.knots.get(i); Box body=t.relativeBody.move(k.origin);
                    boolean first=i==0;
                    boolean needsGround=role==Actor.ATTACKER?(first?attackerStart:attackerEnd):(first?victimStart:victimEnd);
                    Result r=check(role,k.elapsed,k.elapsed,body,body.minY,body.minY,needsGround,limits,world,budget);
                    if(r!=null)return r;
                }
                for(int i=0;i<t.spans.size();i++){
                    Knot a=t.knots.get(i),b=t.knots.get(i+1);Span span=t.spans.get(i);
                    Box ba=t.relativeBody.move(a.origin),bb=t.relativeBody.move(b.origin);
                    Box swept=ba.union(bb).expand(span.deviation);
                    Result r=check(role,a.elapsed,b.elapsed,swept,
                            Math.min(ba.minY,bb.minY)-span.deviation,
                            Math.max(ba.minY,bb.minY)+span.deviation,
                            span.phase==Phase.GROUNDED,limits,world,budget);
                    if(r!=null)return r;
                }
            }
            return new Result(Status.SAFE_SNAPSHOT,null,0,duration(attacker),
                    "conservative terrain envelope clear in queried snapshot; revalidate before movement",budget.queries);
        } catch(RuntimeException|LinkageError failure){
            return fail(Status.UNAVAILABLE_WORLD,null,0,0,"invalid geometry or world query: "+failure.getClass().getSimpleName(),budget);
        }
    }
    private static Result check(Actor actor,double start,double end,Box body,double lowFeet,double highFeet,
                                boolean ground,Limits limits,WorldProbe world,Budget budget){
        if(++budget.queries>MAX_QUERIES)return fail(Status.BUDGET_EXCEEDED,actor,start,end,"query budget",budget);
        double lower=ground?Math.min(body.minY,highFeet-limits.maxSupportDrop-EPS):body.minY;
        Box query=new Box(body.minX,lower,body.minZ,body.maxX,body.maxY,body.maxZ);
        Region region=world.inspect(actor,query);
        if(region==null||region.availability!=Availability.AVAILABLE){
            Status s=region==null?Status.UNAVAILABLE_WORLD:switch(region.availability){
                case OUTSIDE->Status.OUTSIDE_WORLD;case BUDGET->Status.BUDGET_EXCEEDED;
                default->Status.UNAVAILABLE_WORLD;};
            return fail(s,actor,start,end,"unknown or unavailable region",budget);
        }
        if((long)region.blocks.size()+region.fluids.size()+region.obstacles.size()>MAX_SHAPES)
            return fail(Status.BUDGET_EXCEEDED,actor,start,end,"shape budget",budget);
        for(Box b:region.blocks)if(body.intersects(b))
            return fail(Status.COLLISION,actor,start,end,"swept body intersects block shape",budget);
        for(Box b:region.fluids)if(query.intersects(b))
            return fail(Status.FLUID,actor,start,end,"fluid in body/support envelope",budget);
        for(Box b:region.obstacles)if(body.intersects(b))
            return fail(Status.OBSTRUCTED,actor,start,end,"third entity or dynamic obstacle",budget);
        if(ground){
            // Each supporting rectangle is an actual collision-shape top. A
            // shared height interval is deliberately conservative on slopes/steps.
            List<Box> supports=region.blocks.stream().filter(b->b.maxY<=lowFeet+EPS
                    &&b.maxY>=highFeet-limits.maxSupportDrop-EPS
                    &&b.maxX>body.minX&&b.minX<body.maxX&&b.maxZ>body.minZ&&b.minZ<body.maxZ).toList();
            long work=(long)(2*supports.size()+2)*(supports.size()+1);
            budget.supportWork+=work;
            if(budget.supportWork>MAX_SUPPORT_WORK)return fail(Status.BUDGET_EXCEEDED,actor,start,end,"support work budget",budget);
            if(!covered(body,supports))return fail(Status.UNSUPPORTED,actor,start,end,"swept footprint lacks continuous support",budget);
        }
        return null;
    }
    /** Rectangle union coverage by x slabs, not a center-point raycast. */
    private static boolean covered(Box b,List<Box> shapes){
        TreeSet<Double> xs=new TreeSet<>();xs.add(b.minX);xs.add(b.maxX);
        for(Box s:shapes){xs.add(Math.max(b.minX,s.minX));xs.add(Math.min(b.maxX,s.maxX));}
        Double prev=null;
        for(double x:xs){
            if(prev==null){prev=x;continue;}
            double left=prev;prev=x;if(x-left<=EPS)continue;
            List<Box> slab=shapes.stream().filter(s->s.minX<=left+EPS&&s.maxX>=x-EPS)
                    .sorted(Comparator.comparingDouble(Box::minZ)).toList();
            double z=b.minZ;
            for(Box s:slab){if(s.minZ>z+EPS)break;z=Math.max(z,s.maxZ);if(z>=b.maxZ-EPS)break;}
            if(z<b.maxZ-EPS)return false;
        }
        return true;
    }
    private static double duration(Trace t){return t.knots.get(t.knots.size()-1).elapsed;}
    private static boolean bounded(double v){return Double.isFinite(v)&&Math.abs(v)<=30_000_100;}
    private static Result fail(Status s,Actor a,double x,double y,String why,Budget budget){
        return new Result(s,a,x,y,why,budget.queries);
    }
}
