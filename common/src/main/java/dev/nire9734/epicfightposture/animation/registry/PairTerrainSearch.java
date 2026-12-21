package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;

/** Bounded search over detached pair trajectories. A reviewed snapshot is NOT
 * a playback certificate. Never moves actors or changes animation/event clocks. */
public final class PairTerrainSearch {
    private static final double EPS=1e-7;
    private static final int MAX_ALTERNATIVES=4,MAX_KNOTS=4096;
    public enum Action { EXECUTION, ASSASSINATION }
    public enum Kind { ORIGINAL, SHIFT, ROTATE, SHIFT_ROTATE, SHORTEN, BEND, ALTERNATIVE }
    public enum Outcome { FOUND, EXHAUSTED, BUDGET, INVALID_INPUT }
    public record Event(String id,double time) {
        public Event {if(id==null||id.isBlank()||!Double.isFinite(time)||time<0)throw new IllegalArgumentException("invalid event");}
    }
    /** Provider-verified physical entity-origin trace, NOT FK root samples.
     * Its clock starts at animation start, after placement. */
    public record Plan(String id,Action action,double baseYaw,Trace attacker,Trace victim,List<Event> events) {
        public Plan {
            if(id==null||id.isBlank()||action==null||!Double.isFinite(baseYaw)||Math.abs(baseYaw)>10000||attacker==null||victim==null
                    ||events==null||events.isEmpty()||events.size()>64||duration(attacker)!=duration(victim))
                throw new IllegalArgumentException("invalid plan");
            events=List.copyOf(events);Set<String> ids=new HashSet<>();
            for(var e:events)if(e.time()>duration(attacker)||!ids.add(e.id()))throw new IllegalArgumentException("invalid event list");
        }
    }
    public record Start(Point attacker,Point victim) {
        public Start {Objects.requireNonNull(attacker);Objects.requireNonNull(victim);}
    }
    /** All units are world blocks, seconds, radians. No unbounded teleport. */
    public record Policy(double shift,double maxYaw,double attackerTravel,double victimTravel,
                         double maxWarp,double maxWarpSpeed,int maxAttempts,int maxQueries) {
        public Policy {
            if(!range(shift,0,1.5)||!range(maxYaw,0,Math.PI)||!range(attackerTravel,0,8)
                    ||!range(victimTravel,0,3)||!range(maxWarp,0,1.5)||!range(maxWarpSpeed,0,4)
                    ||maxAttempts<1||maxAttempts>128||maxQueries<1||maxQueries>32768)
                throw new IllegalArgumentException("invalid search policy");
        }
    }
    /** Common translation/yaw about victim's planned starting origin.
     * Compression acts only on horizontal pair-centroid travel, not separation;
     * lateral bend is a piecewise-linear tent with zero at both ends. */
    public record Proposal(Kind kind,double dx,double dz,double yaw,double compression,double bend) {}
    public record Candidate(Plan original,Plan motion,Proposal proposal,Trace attackerTerrain,Trace victimTerrain) {}
    /** Reviewer must re-check actual provider eligibility, pose/weapon contact,
     * original timing, root motion, support locks, facing and original travel
     * constraints for THIS exact candidate; unavailable evidence must reject.
     * Alternative plans require their own complete event and pair evidence. */
    public record Review(boolean acceptable,String reason) {
        public Review {if(reason==null||reason.isBlank())throw new IllegalArgumentException("missing review reason");}
    }
    @FunctionalInterface public interface Reviewer { Review review(Candidate candidate); }
    /** A fresh probe for each candidate (server adapter has a cell budget). */
    @FunctionalInterface public interface ProbeFactory { WorldProbe create(); }
    public record Attempt(String plan,Proposal proposal,Status terrain,boolean reviewed,String reason) {}
    public record Result(Outcome outcome,Candidate candidate,List<Attempt> attempts,int queries,String reason) {
        public Result {attempts=List.copyOf(attempts);}
        public boolean found(){return outcome==Outcome.FOUND&&candidate!=null;}
    }
    private record Choice(Plan plan,Proposal proposal) {}
    private record TrackSample(Point p,Span span) {}
    private PairTerrainSearch(){}

    public static Result search(Plan original,List<Plan> alternatives,Start start,Policy policy,Limits terrain,
                                ProbeFactory probes,Reviewer reviewer){
        List<Attempt> attempts=new ArrayList<>();int[] queries={0};long[] cells={0};boolean[] budget={false};
        if(original==null||alternatives==null||alternatives.size()>MAX_ALTERNATIVES||start==null||policy==null
                ||terrain==null||probes==null||reviewer==null)
            return new Result(Outcome.INVALID_INPUT,null,attempts,0,"missing or excessive search input");
        Set<String> ids=new HashSet<>();ids.add(original.id());
        for(var alt:alternatives)if(alt==null||alt.action()!=original.action()||!ids.add(alt.id()))
            return new Result(Outcome.INVALID_INPUT,null,attempts,0,"alternative action/id mismatch");
        List<Choice> choices=choices(original,alternatives,policy);
        for(var choice:choices){
            if(attempts.size()>=policy.maxAttempts()||queries[0]>=policy.maxQueries()||budget[0])
                return new Result(Outcome.BUDGET,null,attempts,queries[0],"global candidate/query budget");
            var p=choice.proposal();var source=choice.plan();
            try {
                Candidate candidate=build(source,p,start,policy);
                if(candidate==null){
                    attempts.add(new Attempt(source.id(),p,Status.UNKNOWN_TRAJECTORY,false,"placement/warp bound exceeded"));
                    continue;
                }
                WorldProbe world=probes.create();
                if(world==null)throw new IllegalArgumentException("missing world probe");
                var result=TerrainPathValidator.validate(candidate.attackerTerrain(),candidate.victimTerrain(),terrain,(actor,box)->{
                    if(queries[0]>=policy.maxQueries()){budget[0]=true;return Region.unavailable(Availability.BUDGET);}
                    long x=(long)(Math.ceil(box.maxX())-Math.floor(box.minX())),
                            y=(long)(Math.ceil(box.maxY())-Math.floor(box.minY())),
                            z=(long)(Math.ceil(box.maxZ())-Math.floor(box.minZ()));
                    if(x>262_144||y>262_144||z>262_144||x*y>262_144){
                        budget[0]=true;return Region.unavailable(Availability.BUDGET);
                    }
                    long volume=x*y*z;
                    if(volume<=0||volume>262_144-cells[0]){budget[0]=true;return Region.unavailable(Availability.BUDGET);}
                    cells[0]+=volume;queries[0]++;return world.inspect(actor,box);
                });
                if(!result.safeSnapshot()){
                    attempts.add(new Attempt(source.id(),p,result.status(),false,result.reason()));continue;
                }
                Review review=reviewer.review(candidate);
                if(review==null||!review.acceptable()){
                    attempts.add(new Attempt(source.id(),p,result.status(),false,review==null?"missing pair review":review.reason()));continue;
                }
                attempts.add(new Attempt(source.id(),p,result.status(),true,review.reason()));
                return new Result(Outcome.FOUND,candidate,attempts,queries[0],"reviewed terrain snapshot; not live playback authorization");
            }catch(RuntimeException|LinkageError failure){
                attempts.add(new Attempt(source.id(),p,Status.UNAVAILABLE_WORLD,false,"candidate unavailable: "+failure.getClass().getSimpleName()));
            }
        }
        return new Result(budget[0]||attempts.size()>=policy.maxAttempts()?Outcome.BUDGET:Outcome.EXHAUSTED,
                null,attempts,queries[0],"no reviewed safe candidate within search limits");
    }
    private static List<Choice> choices(Plan original,List<Plan> alternatives,Policy p){
        List<Choice> choices=new ArrayList<>();
        choices.add(new Choice(original,new Proposal(Kind.ORIGINAL,0,0,0,1,0)));
        var rigid=rigid(p);
        for(var proposal:rigid)choices.add(new Choice(original,proposal));
        if(p.maxWarp()>0&&p.maxWarpSpeed()>0){
            // Search original frame first, then a small deterministic subset of
            // rotated/translated frames. Never a combinatorial exhaustive search.
            List<Proposal> bases=new ArrayList<>();bases.add(new Proposal(Kind.ORIGINAL,0,0,0,1,0));
            rigid.stream().filter(q->q.kind()==Kind.ROTATE).limit(4).forEach(bases::add);
            rigid.stream().filter(q->q.kind()==Kind.SHIFT).limit(4).forEach(bases::add);
            for(var b:bases){
                for(double c:new double[]{.85,.65,.45})choices.add(new Choice(original,new Proposal(Kind.SHORTEN,b.dx(),b.dz(),b.yaw(),c,0)));
                for(double sign:new double[]{1,-1})choices.add(new Choice(original,new Proposal(Kind.BEND,b.dx(),b.dz(),b.yaw(),1,sign*p.maxWarp()*.5)));
            }
        }
        // Alternatives are independent prequalified candidate plans, not a mix
        // of the attacker's animation from one pair and victim from another.
        for(var alt:alternatives)choices.add(new Choice(alt,new Proposal(Kind.ALTERNATIVE,0,0,0,1,0)));
        // Fair second pass: alternate frames round-robin, bounded per plan.
        for(var b:rigid.stream().filter(q->q.kind()!=Kind.SHIFT_ROTATE).limit(8).toList())
            for(var alt:alternatives)choices.add(new Choice(alt,new Proposal(Kind.ALTERNATIVE,b.dx(),b.dz(),b.yaw(),1,0)));
        // Reserve attempts for alternative baseline/rigid choices instead of
        // letting numerous first-plan variants starve them under a low limit.
        if(choices.size()>p.maxAttempts()&&!alternatives.isEmpty()&&p.maxAttempts()>1){
            List<Choice> primary=choices.stream().filter(c->c.plan()==original).toList();
            List<Choice> others=choices.stream().filter(c->c.plan()!=original).toList();
            int reserve=Math.min(others.size(),Math.min(p.maxAttempts()-1,Math.max(alternatives.size(),p.maxAttempts()/4)));
            int take=Math.min(primary.size(),p.maxAttempts()-reserve);
            List<Choice> capped=new ArrayList<>(primary.subList(0,take));
            capped.addAll(others.subList(0,Math.min(others.size(),p.maxAttempts()-take)));return capped;
        }
        return choices;
    }
    private static List<Proposal> rigid(Policy p){
        List<Proposal> list=new ArrayList<>();
        if(p.shift()>0)for(double ratio:new double[]{.5,1})for(int i=0;i<8;i++){
            double a=i*Math.PI/4;list.add(new Proposal(Kind.SHIFT,Math.cos(a)*p.shift()*ratio,Math.sin(a)*p.shift()*ratio,0,1,0));
        }
        if(p.maxYaw()>0)for(double ratio:new double[]{.125,.25,.5,1})for(int sign:new int[]{1,-1}){
            if(sign==-1&&Math.abs(p.maxYaw()*ratio-Math.PI)<EPS)continue;
            list.add(new Proposal(Kind.ROTATE,0,0,sign*p.maxYaw()*ratio,1,0));
        }
        if(p.shift()>0&&p.maxYaw()>0)for(int i=0;i<8;i++){
            double a=i*Math.PI/4;list.add(new Proposal(Kind.SHIFT_ROTATE,Math.cos(a)*p.shift()*.5,Math.sin(a)*p.shift()*.5,
                    (i%2==0?1:-1)*p.maxYaw()*.5,1,0));
        }
        return list;
    }
    private static Candidate build(Plan source,Proposal p,Start start,Policy policy){
        var a=source.attacker();var v=source.victim();double end=duration(a);
        var pivot=v.knots().get(0).origin();
        TreeSet<Double> grid=new TreeSet<>();
        for(var k:a.knots())grid.add(k.elapsed());for(var k:v.knots())grid.add(k.elapsed());
        boolean warp=p.compression()!=1||p.bend()!=0;
        if(warp)grid.add(end*.5);
        if(grid.size()>=MAX_KNOTS)return null; // reserve placement knot
        Point center0=mid(a.knots().get(0).origin(),pivot);
        List<Knot> ak=new ArrayList<>(),vk=new ArrayList<>();List<Span> as=new ArrayList<>(),vs=new ArrayList<>();
        Point prevOffset=null;double previous=0;
        for(double t:grid){
            var aa=sample(a,t);var vv=sample(v,t);Point center=mid(aa.p(),vv.p());
            double tent=1-Math.abs(2*t/end-1);
            // Work in unrotated frame; bend sideways relative to original base yaw.
            Point offset=new Point((center.x()-center0.x())*(p.compression()-1)+Math.cos(source.baseYaw())*p.bend()*tent,
                    0,(center.z()-center0.z())*(p.compression()-1)-Math.sin(source.baseYaw())*p.bend()*tent);
            if(horizontal(offset)>policy.maxWarp()+EPS||(prevOffset!=null&&distance(offset,prevOffset)>
                    policy.maxWarpSpeed()*(t-previous)+EPS))return null;
            if(prevOffset!=null){
                // Grid includes all phase boundaries. Keep original phase and
                // deviation bound, since the common correction is linear per span.
                as.add(rotatedSpan(sample(a,(previous+t)*.5).span(),p.yaw()));vs.add(rotatedSpan(sample(v,(previous+t)*.5).span(),p.yaw()));
            }
            ak.add(new Knot(t,transform(aa.p(),offset,pivot,p)));
            vk.add(new Knot(t,transform(vv.p(),offset,pivot,p)));
            prevOffset=offset;previous=t;
        }
        if(distance(start.attacker(),ak.get(0).origin())>policy.attackerTravel()+EPS
                ||distance(start.victim(),vk.get(0).origin())>policy.victimTravel()+EPS)return null;
        var at=new Trace(a.evidence(),rotatedBody(a.relativeBody(),p.yaw()),ak,as);
        var vt=new Trace(v.evidence(),rotatedBody(v.relativeBody(),p.yaw()),vk,vs);
        Plan motion=new Plan(source.id(),source.action(),source.baseYaw()+p.yaw(),at,vt,source.events());
        return new Candidate(source,motion,p,placement(at,start.attacker()),placement(vt,start.victim()));
    }
    /** Separate planning-only placement slot before the untouched animation clock.
     * Even a CE snap must have a clear supported corridor, not wall teleport. */
    private static Trace placement(Trace t,Point current){
        List<Knot> k=new ArrayList<>();k.add(new Knot(0,current));
        for(var n:t.knots())k.add(new Knot(1+n.elapsed(),n.origin()));
        List<Span> s=new ArrayList<>();s.add(new Span(Phase.GROUNDED,0));s.addAll(t.spans());
        // Tighten each diagonal swept hull while keeping a continuous
        // envelope for every subspan. No point-sampling-only shortcut.
        List<Knot> dense=new ArrayList<>();List<Span> phases=new ArrayList<>();dense.add(k.get(0));
        for(int i=0;i<s.size();i++){
            Knot a=k.get(i),b=k.get(i+1);
            int count=Math.max(1,(int)Math.ceil(distance(a.origin(),b.origin())/.5));
            if(count>MAX_KNOTS-dense.size())throw new IllegalArgumentException("terrain subdivision budget");
            for(int j=1;j<=count;j++){
                if(j==count)dense.add(b);
                else{
                    double f=j/(double)count;
                    dense.add(new Knot(a.elapsed()+(b.elapsed()-a.elapsed())*f,
                            new Point(a.origin().x()*(1-f)+b.origin().x()*f,
                                    a.origin().y()*(1-f)+b.origin().y()*f,a.origin().z()*(1-f)+b.origin().z()*f)));
                }
                phases.add(s.get(i));
            }
        }
        return new Trace(t.evidence(),t.relativeBody(),dense,phases);
    }
    private static TrackSample sample(Trace t,double time){
        var ks=t.knots();int l=0,r=ks.size()-1;
        while(r-l>1){int m=(l+r)/2;if(ks.get(m).elapsed()<=time)l=m;else r=m;}
        var a=ks.get(l);var b=ks.get(r);double f=(time-a.elapsed())/(b.elapsed()-a.elapsed());
        return new TrackSample(new Point(a.origin().x()*(1-f)+b.origin().x()*f,
                a.origin().y()*(1-f)+b.origin().y()*f,a.origin().z()*(1-f)+b.origin().z()*f),t.spans().get(l));
    }
    private static Point transform(Point a,Point o,Point pivot,Proposal p){
        double x=a.x()+o.x()-pivot.x(),z=a.z()+o.z()-pivot.z(),c=Math.cos(p.yaw()),s=Math.sin(p.yaw());
        return new Point(pivot.x()+c*x+s*z+p.dx(),a.y(),pivot.z()-s*x+c*z+p.dz());
    }
    /** Keep original and rotated bounds as a conservative envelope. Entity
     * AABB does not normally rotate; nonstandard body shapes require review. */
    private static Span rotatedSpan(Span span,double yaw){
        double factor=Math.abs(Math.cos(yaw))+Math.abs(Math.sin(yaw));
        return new Span(span.phase(),span.deviation()*Math.max(1,factor));
    }
    private static Box rotatedBody(Box b,double yaw){
        if(yaw==0)return b;
        double minX=b.minX(),minZ=b.minZ(),maxX=b.maxX(),maxZ=b.maxZ(),c=Math.cos(yaw),s=Math.sin(yaw);
        for(double x:new double[]{b.minX(),b.maxX()})for(double z:new double[]{b.minZ(),b.maxZ()}){
            double xx=c*x+s*z,zz=-s*x+c*z;
            minX=Math.min(minX,xx);maxX=Math.max(maxX,xx);minZ=Math.min(minZ,zz);maxZ=Math.max(maxZ,zz);
        }
        return new Box(minX,b.minY(),minZ,maxX,b.maxY(),maxZ);
    }
    private static Point mid(Point a,Point b){return new Point(a.x()*.5+b.x()*.5,a.y()*.5+b.y()*.5,a.z()*.5+b.z()*.5);}
    private static double distance(Point a,Point b){return Math.hypot(Math.hypot(a.x()-b.x(),a.y()-b.y()),a.z()-b.z());}
    private static double horizontal(Point a){return Math.hypot(a.x(),a.z());}
    private static double duration(Trace t){return t.knots().get(t.knots().size()-1).elapsed();}
    private static boolean range(double v,double lo,double hi){return Double.isFinite(v)&&v>=lo&&v<=hi;}
}
