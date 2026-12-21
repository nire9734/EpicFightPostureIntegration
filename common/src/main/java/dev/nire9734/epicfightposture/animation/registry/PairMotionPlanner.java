package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.ContactPoseSampler.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;

/** Bounded, detached pair preview. Never changes CE types, clocks, events or live entities. */
public final class PairMotionPlanner {
    private static final int MAX_SAMPLES=4096, MAX_CONTACTS=64;
    private static final long MAX_WORK=4_000_000;
    private static final double EPS=1e-6;
    private static final Vec ZERO=new Vec(0,0,0);
    public enum Status { PREVIEW_READY, UNVERIFIED_PAIR, INVALID_INPUT, BUDGET_EXCEEDED,
        REFERENCE_MISMATCH, PLACEMENT_LIMIT, CONTACT_CONFLICT }
    public enum Kind { GRIP, IMPACT, OTHER }
    /** Provider-supplied clock and entity/model transform, in a shared pair frame (+Y up).
     * Yaw radians are unwrapped. Linear interpolation is explicit; no inferred CE root motion. */
    public record Knot(double elapsed,double clipTime,SkeletonVec3 origin,double yaw) {
        public Knot {
            if(!finite(elapsed)||!finite(clipTime)||elapsed<0||clipTime<0||origin==null
                    ||!vec(origin).bounded()||!finite(yaw)||Math.abs(yaw)>10000)
                throw new IllegalArgumentException("invalid trajectory knot");
        }
    }
    public record Actor(String assetId,SkeletonProfile skeleton,PoseRetargeter.Clip clip,
                        ContactCorrection.Curve support,List<Knot> trajectory) {
        public Actor {
            if(assetId==null||assetId.isBlank()||skeleton==null||clip==null||trajectory==null
                    ||trajectory.size()<2||trajectory.size()>MAX_SAMPLES
                    ||!skeleton.fingerprint().equals(clip.skeleton())||(support!=null&&!support.matches(clip)))
                throw new IllegalArgumentException("invalid actor");
            trajectory=List.copyOf(trajectory);
            double elapsed=-1, time=-1;
            for(var k:trajectory){
                if(k.elapsed()<=elapsed||k.clipTime()<time||k.clipTime()>clip.seconds())
                    throw new IllegalArgumentException("invalid clock");
                elapsed=k.elapsed();time=k.clipTime();
            }
            if(trajectory.get(0).elapsed()!=0)throw new IllegalArgumentException("missing start");
        }
    }
    public sealed interface Anchor permits JointPoint, MeshPoint {}
    /** Local-space equipment/hand anchor; offset must come from provider geometry. */
    public record JointPoint(String joint,SkeletonVec3 local) implements Anchor {
        public JointPoint {
            if(joint==null||joint.isBlank()||local==null||!vec(local).bounded())
                throw new IllegalArgumentException("invalid joint anchor");
        }
    }
    /** Explicit skinned material point; not a joint-position proxy. */
    public record MeshPoint(SupportContactAnalyzer.Point point) implements Anchor {
        public MeshPoint { Objects.requireNonNull(point); }
    }
    /** IMPACT is instantaneous and must name the existing damage event; other contacts
     * may span an interval. Separate source/target anchors are explicit semantic evidence. */
    public record Contact(String id,Kind kind,double start,double end,Anchor sourceAttacker,
                          Anchor sourceVictim,Anchor targetAttacker,Anchor targetVictim) {
        public Contact {
            if(id==null||id.isBlank()||kind==null||!finite(start)||!finite(end)||start<0||end<start
                    ||(kind==Kind.IMPACT&&start!=end)||sourceAttacker==null||sourceVictim==null
                    ||targetAttacker==null||targetVictim==null)
                throw new IllegalArgumentException("invalid contact");
        }
    }
    public record DamageEvent(String id,double time) {
        public DamageEvent {
            if(id==null||id.isBlank()||!finite(time)||time<0)throw new IllegalArgumentException("invalid event");
        }
    }
    /** Explicit caller-supplied schedule; ticks are CE lifetime, not fabricated damage timing.
     * Evidence identifies reviewed provider metadata, not permission or runtime certification. */
    public record Request(AnimationAssetRegistry.Pair pair,String evidence,Actor sourceAttacker,
                          Actor sourceVictim,Actor targetAttacker,Actor targetVictim,
                          List<DamageEvent> damageEvents,List<Contact> contacts) {
        public Request {
            Objects.requireNonNull(pair);
            if(evidence==null||evidence.isBlank()||sourceAttacker==null||sourceVictim==null
                    ||targetAttacker==null||targetVictim==null||damageEvents==null||contacts==null
                    ||damageEvents.size()>MAX_CONTACTS||contacts.size()>MAX_CONTACTS)
                throw new IllegalArgumentException("invalid pair request");
            damageEvents=List.copyOf(damageEvents);contacts=List.copyOf(contacts);
        }
    }
    /** Constant horizontal placement only: never offsets a planted actor mid-clip.
     * Attacker share 0 keeps the attacker fixed; 1 keeps the victim fixed. */
    public record Limits(int hz,double referenceTolerance,double residualTolerance,
                         double maxAttackerShift,double maxVictimShift,double attackerShare) {
        public Limits {
            if(hz<10||hz>120||!positive(referenceTolerance)||!positive(residualTolerance)
                    ||!nonnegative(maxAttackerShift)||!nonnegative(maxVictimShift)
                    ||!nonnegative(attackerShare)||attackerShare>1)
                throw new IllegalArgumentException("invalid limits");
        }
    }
    public record Sample(double elapsed,SkeletonVec3 attackerOrigin,SkeletonVec3 victimOrigin,
                         SkeletonVec3 attackerRoot,SkeletonVec3 victimRoot) {}
    public record Observation(String contact,double elapsed,double referenceGap,double before,double after) {}
    public record Result(Status status,SkeletonVec3 attackerShift,SkeletonVec3 victimShift,
                         List<Sample> path,List<Observation> observations,List<DamageEvent> events,String reason) {
        public Result {path=List.copyOf(path);observations=List.copyOf(observations);events=List.copyOf(events);}
        public boolean previewReady(){return status==Status.PREVIEW_READY;}
    }
    private record Track(Actor actor,ContactPoseSampler sampler,String root) {
        Track(Actor actor){this(actor,new ContactPoseSampler(actor.skeleton(),actor.clip()),
                SkeletonFeatures.of(actor.skeleton()).root());}
        Pose at(double elapsed){
            var ks=actor.trajectory();int l=0,r=ks.size()-1;
            while(r-l>1){int m=(r+l)/2;if(ks.get(m).elapsed()<=elapsed)l=m;else r=m;}
            var a=ks.get(l);var b=ks.get(r);double f=(elapsed-a.elapsed())/(b.elapsed()-a.elapsed());
            double t=a.clipTime()+(b.clipTime()-a.clipTime())*f;
            t=Math.max(0,Math.min(actor.clip().seconds(),t));
            var frames=actor.support()==null?sampler.sample(t):actor.support().sample(sampler,t);
            return new Pose(frames,sampler.binds(),vec(a.origin()).scale(1-f).add(vec(b.origin()).scale(f)),
                    a.yaw()+(b.yaw()-a.yaw())*f,root);
        }
    }
    private record Pose(Map<String,Frame> frames,Map<String,Frame> binds,Vec origin,double yaw,String root) {
        Vec world(Vec p){
            double c=Math.cos(yaw),s=Math.sin(yaw);
            return origin.add(new Vec(c*p.x()+s*p.z(),p.y(),-s*p.x()+c*p.z()));
        }
        Vec anchor(Anchor anchor){
            Vec p=ZERO;
            if(anchor instanceof JointPoint j)p=frame(frames,j.joint()).apply(vec(j.local()));
            else if(anchor instanceof MeshPoint m){
                for(var e:m.point().weights().entrySet()){
                    var local=frame(binds,e.getKey()).inverse(vec(m.point().bindPosition()));
                    p=p.add(frame(frames,e.getKey()).apply(local).scale(e.getValue()));
                }
            }
            return world(p);
        }
        Vec rootPoint(){return world(frame(frames,root).position());}
    }
    private record Error(String id,double time,double referenceGap,Vec delta) {}
    private PairMotionPlanner(){}
    public static Result plan(AnimationAssetRegistry.Snapshot inventory,Request req,Limits limits){
        try {
            Objects.requireNonNull(inventory);Objects.requireNonNull(req);Objects.requireNonNull(limits);
            var pair=req.pair();
            if(!inventory.pairs().contains(pair)||!sourceMatches(inventory,req.sourceAttacker(),pair.attackerId())
                    ||!sourceMatches(inventory,req.sourceVictim(),pair.victimId()))
                return fail(Status.UNVERIFIED_PAIR,"pair/source clips not registered");
            if(!sameClock(req.sourceAttacker(),req.targetAttacker())||!sameClock(req.sourceVictim(),req.targetVictim()))
                return fail(Status.UNVERIFIED_PAIR,"clip identity or provider clock differs");
            double duration=pair.ticks()/20.0;
            if(req.damageEvents().isEmpty()||req.contacts().isEmpty())
                return fail(Status.UNVERIFIED_PAIR,"missing event/contact evidence");
            Map<String,Double> events=new HashMap<>();
            for(var e:req.damageEvents())if(e.time()>duration||events.put(e.id(),e.time())!=null)
                return fail(Status.INVALID_INPUT,"duplicate or out-of-range event");
            Set<String> ids=new HashSet<>(), impacts=new HashSet<>();
            TreeSet<Double> times=new TreeSet<>();
            if(duration*limits.hz()>MAX_SAMPLES-1)return fail(Status.BUDGET_EXCEEDED,"sample budget");
            for(int i=0;i<duration*limits.hz();i++)times.add(i/(double)limits.hz());
            times.add(duration);
            for(var c:req.contacts()){
                if(c.end()>duration||!ids.add(c.id()))return fail(Status.INVALID_INPUT,"invalid contact interval/id");
                if(c.kind()==Kind.IMPACT){
                    if(!Objects.equals(events.get(c.id()),c.start()))return fail(Status.UNVERIFIED_PAIR,"impact clock mismatch");
                    impacts.add(c.id());
                }
                times.add(c.start());times.add(c.end());
            }
            if(!impacts.equals(events.keySet()))return fail(Status.UNVERIFIED_PAIR,"unmatched damage event");
            var actors=List.of(req.sourceAttacker(),req.sourceVictim(),req.targetAttacker(),req.targetVictim());
            long joints=0;
            for(var a:actors){
                if(a.trajectory().get(a.trajectory().size()-1).elapsed()!=duration)
                    return fail(Status.UNVERIFIED_PAIR,"trajectory does not cover CE lifetime");
                for(var k:a.trajectory())times.add(k.elapsed());
                // Check authored key and contact-overlay boundaries in addition to the regular grid.
                // A monotone provider clock can be inverted without changing playback timing.
                for(var track:a.clip().tracks().values())for(var k:track){
                    addClipTime(times,a,k.time());
                    if(times.size()>MAX_SAMPLES)return fail(Status.BUDGET_EXCEEDED,"key sample budget");
                }
                if(a.support()!=null)for(var node:a.support().nodes()){
                    addClipTime(times,a,node.time());
                    if(times.size()>MAX_SAMPLES)return fail(Status.BUDGET_EXCEEDED,"support sample budget");
                }
                joints+=a.skeleton().bones().size();
            }
            if(times.size()>MAX_SAMPLES||(long)times.size()*(joints+32L*req.contacts().size())>MAX_WORK)
                return fail(Status.BUDGET_EXCEEDED,"pair work budget");
            var sa=new Track(req.sourceAttacker());var sv=new Track(req.sourceVictim());
            var ta=new Track(req.targetAttacker());var tv=new Track(req.targetVictim());
            List<Error> errors=new ArrayList<>();
            List<Sample> path=new ArrayList<>();
            Vec sum=ZERO; double before=0;
            for(double t:times){
                var a=sa.at(t);var v=sv.at(t);var aa=ta.at(t);var vv=tv.at(t);
                path.add(new Sample(t,vector(aa.origin()),vector(vv.origin()),vector(aa.rootPoint()),vector(vv.rootPoint())));
                for(var c:req.contacts())if(t>=c.start()&&t<=c.end()){
                    Vec reference=a.anchor(c.sourceAttacker()).add(v.anchor(c.sourceVictim()).scale(-1));
                    if(!reference.bounded()||reference.length()>limits.referenceTolerance())
                        return fail(Status.REFERENCE_MISMATCH,"reference gap at "+c.id()+" / "+t);
                    Vec delta=aa.anchor(c.targetAttacker()).add(vv.anchor(c.targetVictim()).scale(-1)).add(reference.scale(-1));
                    if(!delta.bounded())return fail(Status.INVALID_INPUT,"unbounded contact");
                    errors.add(new Error(c.id(),t,reference.length(),delta));
                    sum=sum.add(delta);before=Math.max(before,delta.length());
                }
            }
            if(errors.isEmpty())return fail(Status.UNVERIFIED_PAIR,"no sampled contact");
            // Mean horizontal relative correction; verified against EVERY sampled contact,
            // so mutually exclusive grips/impacts and vertical mismatch fail closed.
            Vec correction=before<=limits.residualTolerance()?ZERO:
                    new Vec(sum.x()/errors.size(),0,sum.z()/errors.size());
            Vec aShift=vec(vector(correction.scale(-limits.attackerShare())));
            Vec vShift=vec(vector(correction.scale(1-limits.attackerShare())));
            if(aShift.length()>limits.maxAttackerShift()+EPS||vShift.length()>limits.maxVictimShift()+EPS)
                return fail(Status.PLACEMENT_LIMIT,"required placement exceeds explicit budget");
            List<Observation> obs=new ArrayList<>();
            for(var e:errors){
                double after=e.delta().add(aShift).add(vShift.scale(-1)).length();
                if(after>limits.residualTolerance()+EPS)
                    return fail(Status.CONTACT_CONFLICT,"incompatible contact at "+e.id()+" / "+e.time());
                obs.add(new Observation(e.id(),e.time(),e.referenceGap(),e.delta().length(),after));
            }
            List<Sample> shifted=path.stream().map(p->new Sample(p.elapsed(),
                    vector(vec(p.attackerOrigin()).add(aShift)),vector(vec(p.victimOrigin()).add(vShift)),
                    vector(vec(p.attackerRoot()).add(aShift)),vector(vec(p.victimRoot()).add(vShift)))).toList();
            return new Result(Status.PREVIEW_READY,vector(aShift),vector(vShift),shifted,obs,req.damageEvents(),
                    "sampled pair contact preview; terrain, continuous collision and live event integration unverified");
        } catch(IllegalArgumentException|NullPointerException ex){
            return fail(Status.INVALID_INPUT,"invalid pair geometry or time: "+ex.getMessage());
        }
    }
    private static void addClipTime(Set<Double> times,Actor a,double clipTime){
        var ks=a.trajectory();int l=0,r=ks.size()-1;
        if(clipTime<ks.get(l).clipTime()||clipTime>ks.get(r).clipTime())return;
        while(r-l>1){int m=(l+r)/2;if(ks.get(m).clipTime()<clipTime)l=m;else r=m;}
        var x=ks.get(l);var y=ks.get(r);
        if(y.clipTime()>x.clipTime()){
            double f=(clipTime-x.clipTime())/(y.clipTime()-x.clipTime());
            times.add(Math.max(x.elapsed(),Math.min(y.elapsed(),x.elapsed()+f*(y.elapsed()-x.elapsed()))));
        }
    }
    private static Frame frame(Map<String,Frame> frames,String joint){
        var f=frames.get(joint);if(f==null)throw new IllegalArgumentException("unknown anchor joint "+joint);return f;
    }
    private static boolean sourceMatches(AnimationAssetRegistry.Snapshot i,Actor a,String id){
        var asset=i.assets().get(id);
        return asset!=null&&id.equals(a.assetId())&&asset.skeleton().equals(a.skeleton().fingerprint());
    }
    private static boolean sameClock(Actor a,Actor b){
        if(!a.assetId().equals(b.assetId())||a.clip().seconds()!=b.clip().seconds()
                ||a.trajectory().size()!=b.trajectory().size())return false;
        for(int i=0;i<a.trajectory().size();i++){
            var x=a.trajectory().get(i);var y=b.trajectory().get(i);
            if(x.elapsed()!=y.elapsed()||x.clipTime()!=y.clipTime()||x.yaw()!=y.yaw())return false;
        }
        return true;
    }
    private static boolean finite(double x){return Double.isFinite(x);}
    private static boolean positive(double x){return finite(x)&&x>0&&x<=1;}
    private static boolean nonnegative(double x){return finite(x)&&x>=0&&x<=1;}
    private static Result fail(Status s,String why){return new Result(s,null,null,List.of(),List.of(),List.of(),why);}
}
