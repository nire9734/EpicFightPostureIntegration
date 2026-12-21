package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;
import static dev.nire9734.epicfightposture.animation.registry.ContactPoseSampler.*;

/** Geometry-only, bounded, model-space contact evidence. Never locks a joint or authorizes playback. */
public final class SupportContactAnalyzer {
    public static final int MAX_REGIONS=128, MAX_POINTS=4096, MAX_SAMPLES=4096;
    private static final long MAX_WORK=4_000_000;
    private static final double EPS=1e-5;
    public enum Evidence { MESH_SURFACE, JOINT_PROXY }
    public enum Phase { GROUND_ALLOWED, AIRBORNE, CARRIED, UNKNOWN }
    public enum Contact { STATIONARY, SLIDING, CLEAR, TRANSITION, UNCONFIRMED, EXCLUDED }
    public enum Status { ANALYZED, INVALID_INPUT, BUDGET_EXCEEDED }
    public enum Difference { TARGET_CLEARANCE, TARGET_PENETRATION, TARGET_SLIDE, TARGET_UNRESOLVED }
    /** Bind-model point with normalized skin weights; no hard-coded number of limbs. */
    public record Point(String id,SkeletonVec3 bindPosition,Map<String,Double> weights) {
        public Point {
            if(id==null||id.isBlank()||bindPosition==null||!vec(bindPosition).bounded()
                    ||weights==null||weights.isEmpty()||weights.size()>8)throw new IllegalArgumentException("invalid point");
            Map<String,Double> ordered=new TreeMap<>();
            double total=0;
            for(var e:weights.entrySet()){
                if(e.getKey()==null||e.getKey().isBlank()||e.getValue()==null||!Double.isFinite(e.getValue())||e.getValue()<=0)
                    throw new IllegalArgumentException("invalid weight");
                total+=e.getValue();ordered.put(e.getKey(),e.getValue());
            }
            if(Math.abs(total-1)>.005)throw new IllegalArgumentException("unnormalized skin weights");
            for(var e:ordered.entrySet())e.setValue(e.getValue()/total);
            weights=Collections.unmodifiableMap(ordered);
        }
    }
    /** Region IDs are supplied by provider metadata, never guessed from a Mob ID. */
    public record Region(String id,Evidence evidence,List<Point> points) {
        public Region {
            if(id==null||id.isBlank()||evidence==null||points==null||points.isEmpty()||points.size()>MAX_POINTS)
                throw new IllegalArgumentException("invalid region");
            points=List.copyOf(points);
            Set<String> seen=new HashSet<>();
            for(var p:points)if(!seen.add(p.id()))throw new IllegalArgumentException("duplicate point");
        }
    }
    public record Surface(String skeleton,List<Region> regions) {
        public Surface {
            if(skeleton==null||regions==null||regions.isEmpty()||regions.size()>MAX_REGIONS)
                throw new IllegalArgumentException("invalid surface");
            regions=List.copyOf(regions);
            Set<String> ids=new HashSet<>();int n=0;
            for(var r:regions) {
                if(!ids.add(r.id()))throw new IllegalArgumentException("duplicate region");
                n+=r.points().size();
                if(n>MAX_POINTS)throw new IllegalArgumentException("point budget");
            }
        }
        /** Generic fallback grouping by strongest skin influence, not anatomical proof.
         * Stable joint name resolves ties; source/target semantics are still supplied separately. */
        public static Surface byDominantJoint(String skeleton,List<Point> points) {
            if(points==null||points.isEmpty()||points.size()>MAX_POINTS)throw new IllegalArgumentException("point budget");
            Map<String,List<Point>> regions=new TreeMap<>();
            for(var p:points) {
                String joint=p.weights().entrySet().stream().sorted(Comparator
                        .<Map.Entry<String,Double>>comparingDouble(e->-e.getValue()).thenComparing(Map.Entry::getKey))
                        .findFirst().orElseThrow().getKey();
                regions.computeIfAbsent(joint,x->new ArrayList<>()).add(p);
            }
            return new Surface(skeleton,regions.entrySet().stream().map(e->new Region(e.getKey(),Evidence.MESH_SURFACE,e.getValue())).toList());
        }
    }
    /** Plane in the same space as skeleton and mesh; normal must be unit length.
     * height = dot(normal,p)-offset. Never infer a floor from the lowest moving joint. */
    public record Plane(SkeletonVec3 normal,double offset) {
        public Plane {
            if(normal==null||Math.abs(vec(normal).length()-1)>1e-5||!Double.isFinite(offset)||Math.abs(offset)>1e9)
                throw new IllegalArgumentException("invalid support plane");
        }
        double height(Vec v){return v.dot(vec(normal))-offset;}
    }
    public record Window(double start,double end,Phase phase) {
        public Window {
            if(!Double.isFinite(start)||!Double.isFinite(end)||start<0||end<=start||phase==null)
                throw new IllegalArgumentException("invalid phase window");
        }
    }
    /** Thresholds in model units / seconds, explicitly chosen by caller.
     * No body-size/AABB based assumption or automatic support certification. */
    public record Options(Plane plane,int hz,double heightTolerance,double normalSpeed,
                          double tangentSpeed,double minimumDuration,List<Window> windows) {
        public Options {
            if(plane==null||hz<10||hz>120||!positive(heightTolerance)||!positive(normalSpeed)
                    ||!positive(tangentSpeed)||!positive(minimumDuration)||windows==null||windows.size()>256)
                throw new IllegalArgumentException("invalid settings");
            windows=List.copyOf(windows);
            double previous=0;
            for(var w:windows){if(w.start()<previous)throw new IllegalArgumentException("overlapping phase windows");previous=w.end();}
        }
        private static boolean positive(double v){return Double.isFinite(v)&&v>0&&v<=1e6;}
    }
    /** Segment observations retain sampled signed clearance and same-material-point speed.
     * No continuous collision or actual world contact claim. */
    public record Segment(double start,double end,String region,Evidence evidence,Phase phase,Contact contact,
                          double minimumHeight,double maximumLowestHeight,double tangentSpeed,
                          String contactPoint,SkeletonVec3 contactStart,SkeletonVec3 contactEnd,
                          SkeletonVec3 lowestStart,SkeletonVec3 lowestEnd,boolean penetrating) {}
    public record Interval(String region,Contact contact,double start,double end) {}
    public record Result(Status status,String skeleton,double duration,Options options,List<Segment> segments,
                         List<Interval> intervals,String reason) {
        public Result {segments=List.copyOf(segments);intervals=List.copyOf(intervals);}
        public boolean analyzed(){return status==Status.ANALYZED;}
    }
    public record Mismatch(String sourceRegion,String targetRegion,double start,double end,Difference difference) {}
    public record Comparison(boolean comparable,List<Mismatch> mismatches,String reason) {
        public Comparison {mismatches=List.copyOf(mismatches);}
    }
    private record Influence(String joint,double weight,Vec local) {}
    private record PreparedPoint(String id,List<Influence> influences) {}
    private record PreparedRegion(Region region,List<PreparedPoint> points) {}
    private SupportContactAnalyzer(){}

    public static Result analyze(SkeletonProfile skeleton,PoseRetargeter.Clip clip,Surface surface,Options options) {
        return analyze(skeleton,clip,surface,options,null,false);
    }
    // Same geometry and grid for corrected poses, not a separate approximation.
    static Result analyze(SkeletonProfile skeleton,PoseRetargeter.Clip clip,Surface surface,Options options,
                          ContactCorrection.Curve correction) {
        return analyze(skeleton,clip,surface,options,correction,false);
    }
    static Result analyze(SkeletonProfile skeleton,PoseRetargeter.Clip clip,Surface surface,Options options,
                          ContactCorrection.Curve correction,boolean midpoints) {
        try {
            if(correction!=null&&!correction.matches(clip))return failure(Status.INVALID_INPUT,"overlay/clip mismatch");
            if(skeleton==null||clip==null||surface==null||options==null||!skeleton.fingerprint().equals(surface.skeleton()))
                return failure(Status.INVALID_INPUT,"surface/skeleton mismatch or missing input");
            if(options.windows().stream().anyMatch(w->w.end()>clip.seconds()+EPS))
                return failure(Status.INVALID_INPUT,"phase beyond clip");
            double steps=Math.ceil((double)clip.seconds()*options.hz());
            if(steps+1>MAX_SAMPLES)return failure(Status.BUDGET_EXCEEDED,"sample budget");
            TreeSet<Double> times=new TreeSet<>();
            for(int i=0;i<=(int)steps;i++)times.add(i==0?0:Math.min(clip.seconds(),(double)i/options.hz()));
            for(var w:options.windows()){times.add(Math.min(clip.seconds(),w.start()));times.add(Math.min(clip.seconds(),w.end()));}
            TreeSet<Double> keyTimes=new TreeSet<>();
            for(var track:clip.tracks().values())for(var k:track)keyTimes.add((double)Math.min(clip.seconds(),k.time()));
            for(double t:keyTimes) {
                var floor=times.floor(t);var ceil=times.ceiling(t);
                if((floor==null||t-floor>EPS)&&(ceil==null||ceil-t>EPS))times.add(t);
                if(times.size()>MAX_SAMPLES)return failure(Status.BUDGET_EXCEEDED,"key/sample budget");
            }
            if(midpoints) {
                if(times.size()*2L-1>MAX_SAMPLES)return failure(Status.BUDGET_EXCEEDED,"midpoint sample budget");
                var grid=new ArrayList<>(times);
                for(int i=1;i<grid.size();i++)times.add((grid.get(i-1)+grid.get(i))*.5);
            }
            long influenceCount=0;
            for(var r:surface.regions())for(var p:r.points())influenceCount+=p.weights().size();
            if((influenceCount+skeleton.bones().size())*times.size()>MAX_WORK)
                return failure(Status.BUDGET_EXCEEDED,"skinning work budget");
            var sampler=new ContactPoseSampler(skeleton,clip);
            List<PreparedRegion> regions=prepare(surface,sampler.binds());
            List<Segment> segments=new ArrayList<>();
            List<List<Vec>> previous=null;double last=0;
            for(double time:times) {
                var posed=positions(regions,correction==null?sampler.sample(time):correction.sample(sampler,time));
                if(previous!=null) {
                    var phase=phase(options.windows(),last,time);
                    for(int i=0;i<regions.size();i++)
                        segments.add(segment(regions.get(i),previous.get(i),posed.get(i),last,time,phase,options));
                }
                previous=posed;last=time;
            }
            return new Result(Status.ANALYZED,skeleton.fingerprint(),clip.seconds(),options,segments,
                    intervals(segments,options.minimumDuration()),"model-space evidence only; root motion, mesh coverage and intent require review");
        } catch(RuntimeException failure){return failure(Status.INVALID_INPUT,"invalid pose or geometry: "+failure.getMessage());}
    }
    private static Result failure(Status status,String reason){
        return new Result(status,null,0,null,List.of(),List.of(),reason);
    }
    private static List<PreparedRegion> prepare(Surface surface,Map<String,Frame> binds) {
        List<PreparedRegion> regions=new ArrayList<>();
        for(var region:surface.regions()) {
            List<PreparedPoint> points=new ArrayList<>();
            for(var p:region.points()) {
                List<Influence> influences=new ArrayList<>();
                for(var w:p.weights().entrySet()) {
                    var bind=binds.get(w.getKey());
                    if(bind==null)throw new IllegalArgumentException("unknown influence joint");
                    var local=bind.inverse(vec(p.bindPosition()));
                    if(!local.bounded())throw new IllegalArgumentException("unbounded bind point");
                    influences.add(new Influence(w.getKey(),w.getValue(),local));
                }
                points.add(new PreparedPoint(p.id(),List.copyOf(influences)));
            }
            regions.add(new PreparedRegion(region,List.copyOf(points)));
        }
        return List.copyOf(regions);
    }
    private static List<List<Vec>> positions(List<PreparedRegion> regions,Map<String,Frame> pose) {
        List<List<Vec>> output=new ArrayList<>();
        for(var r:regions) {
            List<Vec> points=new ArrayList<>();
            for(var p:r.points()) {
                Vec sum=new Vec(0,0,0);
                for(var w:p.influences())sum=sum.add(pose.get(w.joint()).apply(w.local()).scale(w.weight()));
                if(!sum.bounded())throw new IllegalArgumentException("unbounded skinned point");
                points.add(sum);
            }
            output.add(points);
        }
        return output;
    }
    private static Phase phase(List<Window> windows,double a,double b) {
        for(var w:windows)if(a>=w.start()&&b<=w.end())return w.phase();
        return Phase.UNKNOWN;
    }
    private static Segment segment(PreparedRegion region,List<Vec> before,List<Vec> after,double start,double end,Phase phase,Options o) {
        double minA=Double.POSITIVE_INFINITY,minB=minA,best=Double.POSITIVE_INFINITY;
        String point=null;Vec contactA=null,contactB=null,lowestA=null,lowestB=null;
        double dt=end-start;var n=vec(o.plane().normal());
        for(int i=0;i<before.size();i++) {
            var a=before.get(i);var b=after.get(i);
            double ha=o.plane().height(a),hb=o.plane().height(b);
            if(ha<minA){minA=ha;lowestA=a;}
            if(hb<minB){minB=hb;lowestB=b;}
            // Same material point in both samples. Never derive slip by switching
            // to a different lowest vertex as the body rotates.
            if(dt>EPS&&Math.abs(ha)<=o.heightTolerance()&&Math.abs(hb)<=o.heightTolerance()
                    &&Math.abs(hb-ha)/dt<=o.normalSpeed()) {
                var d=b.add(a.scale(-1));double tangent=d.add(n.scale(-d.dot(n))).length()/dt;
                if(tangent<best){best=tangent;point=region.points().get(i).id();contactA=a;contactB=b;}
            }
        }
        double min=Math.min(minA,minB),maxLowest=Math.max(minA,minB);
        Contact state;
        if(phase==Phase.AIRBORNE||phase==Phase.CARRIED)state=Contact.EXCLUDED;
        else if(phase!=Phase.GROUND_ALLOWED||region.region().evidence()!=Evidence.MESH_SURFACE)state=Contact.UNCONFIRMED;
        else if(point!=null)state=best<=o.tangentSpeed()?Contact.STATIONARY:Contact.SLIDING;
        else if(min>o.heightTolerance())state=Contact.CLEAR;
        else state=Contact.TRANSITION;
        return new Segment(start,end,region.region().id(),region.region().evidence(),phase,state,min,maxLowest,
                point==null?-1:best,point,contactA==null?null:vector(contactA),contactB==null?null:vector(contactB),
                vector(lowestA),vector(lowestB),min< -o.heightTolerance());
    }
    private static List<Interval> intervals(List<Segment> segments,double minimum) {
        Map<String,Interval> pending=new TreeMap<>();List<Interval> done=new ArrayList<>();
        for(var s:segments) {
            var old=pending.get(s.region());
            boolean support=!s.penetrating()&&(s.contact()==Contact.STATIONARY||s.contact()==Contact.SLIDING);
            if(old!=null&&(!support||old.contact()!=s.contact()||old.end()!=s.start())){
                if(old.end()-old.start()+EPS>=minimum)done.add(old);
                pending.remove(s.region());old=null;
            }
            if(support)pending.put(s.region(),new Interval(s.region(),s.contact(),old==null?s.start():old.start(),s.end()));
        }
        for(var old:pending.values())if(old.end()-old.start()+EPS>=minimum)done.add(old);
        done.sort(Comparator.comparingDouble(Interval::start).thenComparing(Interval::region));
        return List.copyOf(done);
    }
    /** Compare only explicit source/target region correspondence and identical sample timeline.
     * Different target mesh vertices are allowed. No inference that matching labels are semantic proof. */
    public static Comparison compare(Result source,Result target,Map<String,String> regions) {
        if(source==null||target==null||!source.analyzed()||!target.analyzed()||regions==null||regions.isEmpty()
                ||regions.size()>MAX_REGIONS||source.duration()!=target.duration()||!source.options().equals(target.options()))
            return new Comparison(false,List.of(),"incompatible timeline or settings");
        record Index(String region,double start,double end){}
        Map<Index,Segment> byTarget=new HashMap<>();Set<String> sourceIds=new HashSet<>(),targetIds=new HashSet<>();
        for(var s:target.segments()){byTarget.put(new Index(s.region(),s.start(),s.end()),s);targetIds.add(s.region());}
        for(var s:source.segments())sourceIds.add(s.region());
        if(!sourceIds.containsAll(regions.keySet())||!targetIds.containsAll(regions.values())
                ||new HashSet<>(regions.values()).size()!=regions.size())
            return new Comparison(false,List.of(),"missing or ambiguous region correspondence");
        Map<String,List<Interval>> stable=new HashMap<>();
        for(var i:source.intervals())if(i.contact()==Contact.STATIONARY)stable.computeIfAbsent(i.region(),x->new ArrayList<>()).add(i);
        List<Mismatch> output=new ArrayList<>();
        Map<String,Integer> intervalCursor=new HashMap<>();
        for(var s:source.segments()){
            String id=regions.get(s.region());if(id==null)continue;
            var t=byTarget.get(new Index(id,s.start(),s.end()));
            if(t==null)return new Comparison(false,List.of(),"sample grid mismatch");
            if(t.evidence()!=Evidence.MESH_SURFACE||s.evidence()!=Evidence.MESH_SURFACE)
                return new Comparison(false,List.of(),"surface evidence missing");
            if(s.phase()!=Phase.GROUND_ALLOWED||s.penetrating()||s.contact()!=Contact.STATIONARY)continue;
            var candidates=stable.getOrDefault(s.region(),List.of());
            int cursor=intervalCursor.getOrDefault(s.region(),0);
            while(cursor<candidates.size()&&candidates.get(cursor).end()<=s.start())cursor++;
            intervalCursor.put(s.region(),cursor);
            if(cursor>=candidates.size()||candidates.get(cursor).start()>s.start()||candidates.get(cursor).end()<s.end())continue;
            Difference difference=t.penetrating()?Difference.TARGET_PENETRATION:switch(t.contact()){
                case CLEAR->Difference.TARGET_CLEARANCE;case SLIDING->Difference.TARGET_SLIDE;
                case STATIONARY->null;default->Difference.TARGET_UNRESOLVED;
            };
            if(difference!=null)output.add(new Mismatch(s.region(),id,s.start(),s.end(),difference));
        }
        return new Comparison(true,output,"source stationary contact comparison only; not a correction authorization");
    }
}
