package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;

/** Single pair, server-thread-owned session contract for reviewed automatic
 * playback. No native task, camera, animator, gravity or entity mutations. */
public final class PairExecutionSession {
    private static final double EPS=1e-7;
    private static final int MAX_WINDOW_KNOTS=256,MAX_WINDOW_QUERIES=520;
    private static final long MAX_WINDOW_CELLS=16_384;
    public enum State { PREPARED, RUNNING, FINISHED, INTERRUPTED }
    public enum Decision { PROCEED, RELEASE, ABORT_AND_RELEASE, IGNORED }
    /** Fresh unique session ID, distinct from reused entity UUIDs and task IDs.
     * Exact provider task/clip ownership must be checked by runtime adapter. */
    public record Identity(UUID session,UUID attacker,UUID victim,String world,String attackerClip,String victimClip,long generation) {
        public Identity {
            if(session==null||attacker==null||victim==null||attacker.equals(victim)||world==null||world.isBlank()
                    ||attackerClip==null||attackerClip.isBlank()||victimClip==null||victimClip.isBlank())
                throw new IllegalArgumentException("invalid session identity");
        }
    }
    public record Policy(double horizon,double maxAdvance,double maxDrift,int maxTicks) {
        public Policy {
            if(!range(horizon,.05,.5)||!range(maxAdvance,.001,horizon)||!range(maxDrift,0,.25)
                    ||maxTicks<1||maxTicks>1200)throw new IllegalArgumentException("invalid session policy");
        }
    }
    /** Live adapter evidence; clock is the provider's verified animation/entity motion clock,
     * not world tick / 20 guessed from CE totalTick. */
    public record Frame(Identity identity,long tick,double elapsed,boolean exactTask,boolean clipsMatch,
                        boolean actorsValid,boolean nativeFinished,Point attacker,Point victim,
                        Box attackerBody,Box victimBody,double attackerModelYaw,double victimModelYaw) {}
    public record PreStart(Point attacker,Point victim,Box attackerBody,Box victimBody) {}
    public record Update(Decision decision,State state,Identity identity,long sequence,
                         ExecutionHeading.Angles heading,Status terrain,double checkedUntil,String reason) {}
    private record Slice(Trace trace,boolean groundStart,boolean groundEnd) {}
    private record Sample(Point point,Span span) {}
    private final Identity identity;
    private final PairTerrainSearch.Candidate candidate;
    private final ExecutionHeading.Track attackerHeading,victimHeading;
    private final Policy policy;
    private final Limits limits;
    private final double duration;
    private final long preparedTick;
    private State state=State.PREPARED;
    private long lastTick,sequence;
    private double lastTime=0;
    private PairExecutionSession(Identity identity,PairTerrainSearch.Candidate candidate,
                                 ExecutionHeading.Track a,ExecutionHeading.Track v,Policy policy,Limits limits,long tick){
        this.identity=identity;this.candidate=candidate;attackerHeading=a;victimHeading=v;
        this.policy=policy;this.limits=limits;duration=duration(candidate.motion().attacker());preparedTick=tick;lastTick=tick-1;
    }
    /** Immediately before placement, recheck the complete selected terrain
     * candidate. No ownership until exact native adoption is confirmed. */
    public static Optional<PairExecutionSession> prepare(Identity id,PairTerrainSearch.Result search,
            ExecutionHeading.Track a,ExecutionHeading.Track v,Policy policy,Limits limits,long tick,PreStart live,WorldProbe world){
        if(id==null||search==null||!search.found()||a==null||v==null||policy==null||limits==null||world==null||live==null||tick<0)return Optional.empty();
        var candidate=search.candidate();double d=duration(candidate.motion().attacker());
        if(a.duration()!=d||v.duration()!=d||live.attacker()==null||live.victim()==null
                ||distance(live.attacker(),candidate.attackerTerrain().knots().get(0).origin())>EPS
                ||distance(live.victim(),candidate.victimTerrain().knots().get(0).origin())>EPS
                ||!inside(live.attackerBody(),candidate.attackerTerrain().relativeBody())
                ||!inside(live.victimBody(),candidate.victimTerrain().relativeBody()))return Optional.empty();
        var terrain=TerrainPathValidator.validate(candidate.attackerTerrain(),candidate.victimTerrain(),limits,world);
        if(!terrain.safeSnapshot())return Optional.empty();
        return Optional.of(new PairExecutionSession(id,candidate,a,v,policy,limits,tick));
    }
    /** Called before movement, once for each successive server tick. Recheck
     * current position, body and short future swept path using fresh world data.
     * A stale identity cannot end a replacement session or clear its heading. */
    public Update advance(Frame f,WorldProbe world){
        if(f==null||!identity.equals(f.identity()))return ignored("stale session identity");
        if(terminal())return ignored("terminal session");
        if(f.tick()==lastTick)return ignored("duplicate tick; no new movement authorization");
        if(world==null||f.tick()<preparedTick||f.tick()-preparedTick>=policy.maxTicks()
                ||(state==State.PREPARED?f.tick()-preparedTick>1:f.tick()!=lastTick+1)
                ||!Double.isFinite(f.elapsed())||f.elapsed()<lastTime||f.elapsed()>duration
                ||f.elapsed()-lastTime>policy.maxAdvance()+EPS)
            return abort("invalid or skipped execution clock",Status.UNKNOWN_TRAJECTORY);
        if(!f.actorsValid())return abort("actor missing, disconnected, dead or changed world",Status.UNAVAILABLE_WORLD);
        if(!f.exactTask()||!f.clipsMatch())return abort("task or playback ownership changed",Status.UNKNOWN_TRAJECTORY);
        if(state==State.PREPARED&&(f.elapsed()>EPS||!sameYaw(f.attackerModelYaw(),attackerHeading.base())
                ||!sameYaw(f.victimModelYaw(),victimHeading.base())))
            return abort("missing confirmed start or model-heading mismatch",Status.UNKNOWN_TRAJECTORY);
        try {
            var a=candidate.motion().attacker();var v=candidate.motion().victim();
            if(!inside(f.attackerBody(),a.relativeBody())||!inside(f.victimBody(),v.relativeBody())
                    ||f.attacker()==null||f.victim()==null)return abort("live body exceeds reviewed envelope",Status.UNKNOWN_TRAJECTORY);
            double now=f.elapsed(),end=Math.min(duration,now+policy.horizon());
            // At terminal time still check actual position and final ground;
            // duplicate a stationary endpoint for the validator's positive span.
            Slice aa=slice(a,now,end,f.attacker(),policy.maxDrift());
            Slice vv=slice(v,now,end,f.victim(),policy.maxDrift());
            if(aa==null||vv==null)return abort("actual motion deviates from reviewed path",Status.UNKNOWN_TRAJECTORY);
            int[] calls={0};long[] cells={0};
            var check=TerrainPathValidator.validateWindow(aa.trace(),vv.trace(),limits,(actor,box)->{
                long x=(long)(Math.ceil(box.maxX())-Math.floor(box.minX())),
                     y=(long)(Math.ceil(box.maxY())-Math.floor(box.minY())),
                     z=(long)(Math.ceil(box.maxZ())-Math.floor(box.minZ()));
                if(++calls[0]>MAX_WINDOW_QUERIES||x<=0||y<=0||z<=0||x>MAX_WINDOW_CELLS||y>MAX_WINDOW_CELLS
                        ||z>MAX_WINDOW_CELLS||x*y>MAX_WINDOW_CELLS||x*y*z>MAX_WINDOW_CELLS-cells[0])
                    return Region.unavailable(Availability.BUDGET);
                cells[0]+=x*y*z;return world.inspect(actor,box);
            },aa.groundStart(),aa.groundEnd(),vv.groundStart(),vv.groundEnd());
            if(!check.safeSnapshot())return abort("lookahead: "+check.reason(),check.status());
            if(f.nativeFinished()){
                if(now<duration-EPS)return abort("native completion before reviewed end",Status.UNKNOWN_TRAJECTORY);
                state=State.FINISHED;return update(Decision.RELEASE,null,check.status(),end,"normal completion");
            }
            if(now>=duration)return abort("native task outlived reviewed motion",Status.UNKNOWN_TRAJECTORY);
            var angles=new ExecutionHeading.Angles(attackerHeading.at(lastTime),attackerHeading.at(now),
                    victimHeading.at(lastTime),victimHeading.at(now));
            state=State.RUNNING;lastTime=now;lastTick=f.tick();
            return update(Decision.PROCEED,angles,check.status(),end,"lookahead clear; model heading only");
        }catch(RuntimeException|LinkageError failure){return abort("lookahead evidence unavailable",Status.UNAVAILABLE_WORLD);}
    }
    /** Explicit lifecycle interruption (disconnect/unload/replacement/etc).
     * Only the matching session may release its own future adapter override. */
    public Update interrupt(Identity key,String reason){
        if(!identity.equals(key)||terminal())return ignored("stale or ended session");
        return abort(reason==null?"interrupted":reason,Status.UNKNOWN_TRAJECTORY);
    }
    public State state(){return state;}
    private boolean terminal(){return state==State.FINISHED||state==State.INTERRUPTED;}
    private Update abort(String why,Status terrain){state=State.INTERRUPTED;return update(Decision.ABORT_AND_RELEASE,null,terrain,lastTime,why);}
    private Update ignored(String why){return new Update(Decision.IGNORED,state,identity,sequence,null,null,lastTime,why);}
    private Update update(Decision d,ExecutionHeading.Angles a,Status terrain,double until,String why){
        return new Update(d,state,identity,++sequence,a,terrain,until,why);
    }

    private static Slice slice(Trace t,double start,double end,Point actual,double maxDrift){
        var expected=sample(t,start).point();double drift=distance(actual,expected);
        if(drift>maxDrift+EPS)return null;
        boolean groundedStart=groundAt(t,start),groundedEnd=groundAt(t,end);
        // Keep actual and nominal corridors inside the envelope without turning
        // horizontal numerical drift into artificial downward floor penetration.
        Box b=t.relativeBody();double dx=Math.abs(actual.x()-expected.x()),dy=Math.abs(actual.y()-expected.y()),dz=Math.abs(actual.z()-expected.z());
        Box envelope=new Box(b.minX()-dx,b.minY()-dy,b.minZ()-dz,b.maxX()+dx,b.maxY()+dy,b.maxZ()+dz);
        double delta=end-start;
        TreeSet<Double> times=new TreeSet<>();times.add(start);times.add(end);
        for(var k:t.knots())if(k.elapsed()>start&&k.elapsed()<end)times.add(k.elapsed());
        if(times.size()>MAX_WINDOW_KNOTS)return null;
        List<Knot> knots=new ArrayList<>();List<Span> spans=new ArrayList<>();
        knots.add(new Knot(0,actual));
        if(delta==0){
            // At the final time, the real body must be supported and the
            // short corridor to the expected terminal position must be clear.
            knots.add(new Knot(.001,expected));spans.add(new Span(Phase.GROUNDED,0));
            return new Slice(new Trace(t.evidence(),envelope,knots,spans),true,true);
        }
        // Preserve whole-segment bound after replacing first origin;
        // the component-wise expanded envelope covers both paths.
        double previous=start;
        for(double time:times)if(time>start){
            var s=sample(t,(previous+time)*.5).span();
            spans.add(s);
            knots.add(new Knot(time-start,sample(t,time).point()));previous=time;
        }
        return new Slice(new Trace(t.evidence(),envelope,knots,spans),groundedStart,groundedEnd);
    }
    private static boolean groundAt(Trace t,double time){
        if(time==0||time==duration(t))return true;
        for(int i=0;i<t.spans().size();i++)if(time>=t.knots().get(i).elapsed()&&time<=t.knots().get(i+1).elapsed()
                &&(t.spans().get(i).phase()==Phase.GROUNDED||t.spans().get(i).phase()==Phase.UNKNOWN))return true;
        return false;
    }
    private static Sample sample(Trace t,double time){
        var ks=t.knots();int l=0,r=ks.size()-1;
        while(r-l>1){int m=(l+r)/2;if(ks.get(m).elapsed()<=time)l=m;else r=m;}
        var a=ks.get(l);var b=ks.get(r);double f=(time-a.elapsed())/(b.elapsed()-a.elapsed());
        return new Sample(new Point(a.origin().x()*(1-f)+b.origin().x()*f,a.origin().y()*(1-f)+b.origin().y()*f,
                a.origin().z()*(1-f)+b.origin().z()*f),t.spans().get(l));
    }
    private static boolean inside(Box live,Box envelope){
        return live!=null&&live.minX()>=envelope.minX()-EPS&&live.minY()>=envelope.minY()-EPS&&live.minZ()>=envelope.minZ()-EPS
                &&live.maxX()<=envelope.maxX()+EPS&&live.maxY()<=envelope.maxY()+EPS&&live.maxZ()<=envelope.maxZ()+EPS;
    }
    private static double distance(Point a,Point b){return Math.hypot(Math.hypot(a.x()-b.x(),a.y()-b.y()),a.z()-b.z());}
    private static double duration(Trace t){return t.knots().get(t.knots().size()-1).elapsed();}
    private static boolean sameYaw(double a,double b){return Double.isFinite(a)&&Math.abs(a)<=10000
            &&Math.abs(Math.IEEEremainder(a-b,360))<=.01;}
    private static boolean range(double x,double a,double b){return Double.isFinite(x)&&x>=a&&x<=b;}
}
