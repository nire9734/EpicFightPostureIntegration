package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.ContactPoseSampler.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Bounded model-space contact correction preview. No entity motion or playback authorization. */
public final class ContactCorrection {
    private static final double EPS=1e-5;
    private static final int MAX_ANCHORS=16,MAX_HINGES=8,MAX_SPANS=256,ITERATIONS=14;
    private static final long MAX_SOLVE_WORK=8_000_000;
    public enum Outcome { CORRECTED, ALREADY_ACCEPTABLE, NO_TRUSTED_SUPPORT, INVALID_INPUT,
        BUDGET_EXCEEDED, CONSTRAINT_CONFLICT, POST_VALIDATION_FAILED }
    /** Explicit material-point correspondence, not merely a similar joint/region label. */
    public record Anchor(String sourceRegion,String sourcePoint,String targetRegion,String targetPoint) {
        public Anchor {
            for(String s:List.of(sourceRegion,sourcePoint,targetRegion,targetPoint))
                if(s.isBlank())throw new IllegalArgumentException("empty anchor identity");
        }
    }
    /** Provider-declared correction axis in joint bind-local coordinates and bounded relative angle.
     * This is not a certificate of absolute anatomical joint limits. */
    public record Hinge(String joint,SkeletonVec3 axis,double maxRadians) {
        public Hinge {
            if(joint==null||joint.isBlank()||axis==null||Math.abs(vec(axis).length()-1)>EPS
                    ||!Double.isFinite(maxRadians)||maxRadians<=0||maxRadians>Math.PI/6)
                throw new IllegalArgumentException("invalid hinge");
        }
    }
    /** Model units and seconds. Explicit limits; no AABB-based automatic scaling. */
    public record Limits(double rootDistance,double rootSpeed,double angularSpeed,double residual,
                         double sourceDrift,double blendSeconds,List<Hinge> hinges) {
        public Limits {
            if(!range(rootDistance,0,2)||!range(rootSpeed,0,20)||!range(angularSpeed,0,20)
                    ||!range(residual,EPS,.25)||!range(sourceDrift,EPS,.25)||!range(blendSeconds,EPS,1)
                    ||hinges==null||hinges.size()>MAX_HINGES)throw new IllegalArgumentException("invalid limits");
            hinges=List.copyOf(hinges);
            if(hinges.stream().map(Hinge::joint).distinct().count()!=hinges.size())throw new IllegalArgumentException("duplicate hinge");
        }
        private static boolean range(double n,double min,double max){return Double.isFinite(n)&&n>=min&&n<=max;}
    }
    public record Node(double time,SkeletonVec3 rootOffset,Map<String,Double> angles) {
        public Node {angles=Collections.unmodifiableMap(new TreeMap<>(angles));}
    }
    /** Immutable overlay bound to the exact source clip content. Original channels untouched. */
    public static final class Curve {
        private final PoseRetargeter.Clip clip;
        private final List<Node> nodes;
        private final List<Hinge> hinges;
        private Curve(PoseRetargeter.Clip clip,List<Node> nodes,List<Hinge> hinges){
            this.clip=clip;this.nodes=List.copyOf(nodes);this.hinges=List.copyOf(hinges);
        }
        public List<Node> nodes(){return nodes;}
        public List<Hinge> hinges(){return hinges;}
        public boolean matches(PoseRetargeter.Clip other){return clip.equals(other);}
        public Node at(double time){
            if(!Double.isFinite(time)||time<0||time>clip.seconds())throw new IllegalArgumentException("time outside clip");
            int l=0,r=nodes.size()-1;
            while(r-l>1){int m=(l+r)/2;if(nodes.get(m).time()<=time)l=m;else r=m;}
            var a=nodes.get(l);var b=nodes.get(r);
            if(time==a.time())return a;if(time==b.time())return b;
            double t=(time-a.time())/(b.time()-a.time());
            Map<String,Double> angles=new TreeMap<>();
            for(var h:hinges)angles.put(h.joint(),a.angles().get(h.joint())*(1-t)+b.angles().get(h.joint())*t);
            return new Node(time,SkeletonVec3.lerp(a.rootOffset(),b.rootOffset(),(float)t),angles);
        }
        Map<String,Frame> sample(ContactPoseSampler sampler,double time){
            var n=at(time);return sampler.sample(time,vec(n.rootOffset()),rotations(hinges,n.angles()));
        }
    }
    public record Result(Outcome outcome,Curve curve,SupportContactAnalyzer.Result before,
                         SupportContactAnalyzer.Result after,int trustedSpans,double maxResidual,String reason) {
        public boolean previewReady(){return curve!=null&&(outcome==Outcome.CORRECTED||outcome==Outcome.ALREADY_ACCEPTABLE);}
    }
    private record Influence(String joint,double weight,Vec local) {}
    private record Target(Anchor anchor,List<Influence> influences) {
        Vec position(Map<String,Frame> pose){
            var sum=new Vec(0,0,0);
            for(var i:influences)sum=sum.add(pose.get(i.joint()).apply(i.local()).scale(i.weight()));
            return sum;
        }
    }
    private record Span(Target target,double start,double end,Vec goal) {}
    private record Goal(Target target,Vec desired,double blend) {}
    private record Fit(Vec root,Map<String,Double> angles,double error,double residual) {}
    private ContactCorrection(){}

    public static Result correct(SkeletonProfile sourceRig,PoseRetargeter.Clip source,Surface sourceSurface,
                                 SkeletonProfile targetRig,PoseRetargeter.Clip target,Surface targetSurface,
                                 Options options,List<Anchor> anchors,Limits limits) {
        SupportContactAnalyzer.Result before=null;
        try {
            if(sourceRig==null||targetRig==null||source==null||target==null||sourceSurface==null||targetSurface==null
                    ||options==null||limits==null||anchors==null||anchors.isEmpty()||anchors.size()>MAX_ANCHORS
                    ||source.seconds()!=target.seconds()||new HashSet<>(anchors).size()!=anchors.size())
                return fail(Outcome.INVALID_INPUT,before,"missing or incompatible correction inputs");
            // Refuse proxy evidence at the supplied surface boundary. Actual mesh coverage
            // still needs external certification; this preview considers only supplied vertices.
            if(sourceSurface.regions().stream().anyMatch(r->r.evidence()!=Evidence.MESH_SURFACE)
                    ||targetSurface.regions().stream().anyMatch(r->r.evidence()!=Evidence.MESH_SURFACE))
                return fail(Outcome.INVALID_INPUT,before,"mesh evidence required");
            var sourceReport=analyze(sourceRig,source,sourceSurface,options);
            before=analyze(targetRig,target,targetSurface,options);
            if(!sourceReport.analyzed()||!before.analyzed())
                return fail(Outcome.INVALID_INPUT,before,"contact analysis unavailable");
            Map<String,String> regionMap=new TreeMap<>();
            Set<String> targets=new HashSet<>(),sources=new HashSet<>();
            var sampler=new ContactPoseSampler(targetRig,target);
            List<Target> prepared=new ArrayList<>();
            for(var a:anchors){
                String prior=regionMap.putIfAbsent(a.sourceRegion(),a.targetRegion());
                if((prior!=null&&!prior.equals(a.targetRegion()))
                        ||!sources.add(a.sourceRegion()+"\u0000"+a.sourcePoint())
                        ||!targets.add(a.targetRegion()+"\u0000"+a.targetPoint()))
                    return fail(Outcome.INVALID_INPUT,before,"ambiguous anchor");
                find(sourceSurface,a.sourceRegion(),a.sourcePoint());
                var p=find(targetSurface,a.targetRegion(),a.targetPoint());
                List<Influence> influences=new ArrayList<>();
                for(var w:p.weights().entrySet())
                    influences.add(new Influence(w.getKey(),w.getValue(),sampler.binds().get(w.getKey()).inverse(vec(p.bindPosition()))));
                prepared.add(new Target(a,List.copyOf(influences)));
            }
            if(!compare(sourceReport,before,regionMap).comparable())
                return fail(Outcome.INVALID_INPUT,before,"source/target time grid or region mismatch");
            var feature=SkeletonFeatures.of(targetRig);
            for(var h:limits.hinges())if(h.joint().equals(feature.root())||!sampler.binds().containsKey(h.joint()))
                return fail(Outcome.INVALID_INPUT,before,"unknown/root hinge");
            TreeSet<Double> times=new TreeSet<>();
            for(var s:before.segments()){times.add(s.start());times.add(s.end());}
            long evaluationCount=1L+ITERATIONS*2L*limits.hinges().size();
            long perFit=targetRig.bones().size()+8L*anchors.size();
            if(times.size()*evaluationCount*perFit>MAX_SOLVE_WORK)
                return fail(Outcome.BUDGET_EXCEEDED,before,"correction solve budget");
            List<Span> spans=new ArrayList<>();
            for(var t:prepared){
                spans.addAll(spans(sourceReport,t,sampler,options,limits));
                if(spans.size()>MAX_SPANS)return fail(Outcome.BUDGET_EXCEEDED,before,"contact span budget");
            }
            // Require a fully blended plateau at least as long as the minimum contact interval.
            spans.removeIf(s->s.end()-s.start()+EPS<options.minimumDuration()
                    +(s.start()==0?0:limits.blendSeconds())+(s.end()==target.seconds()?0:limits.blendSeconds()));
            if(spans.isEmpty())return fail(Outcome.NO_TRUSTED_SUPPORT,before,"no stationary source material-point interval");
            List<Node> nodes=new ArrayList<>();double worst=0;boolean changed=false;
            double tolerance=Math.min(limits.residual(),options.heightTolerance());
            for(double time:times){
                List<Goal> goals=new ArrayList<>();
                for(var span:spans)if(time>=span.start()&&time<=span.end()){
                    double blend=blend(time,span,target.seconds(),limits.blendSeconds());
                    if(blend>0)goals.add(new Goal(span.target(),span.goal(),blend));
                }
                Fit fit=solve(sampler,time,goals,limits,tolerance);
                worst=Math.max(worst,fit.residual());
                // The fit evaluates blended goals even during transition. A conflict is
                // never hidden by clipping offsets or returning a partial corrected curve.
                if(fit.residual()>tolerance)return fail(Outcome.CONSTRAINT_CONFLICT,before,"anchor residual exceeds limit at "+time);
                var n=new Node(time,vector(fit.root()),fit.angles());
                if(!nodes.isEmpty()&&!speedOk(nodes.get(nodes.size()-1),n,limits))
                    return fail(Outcome.CONSTRAINT_CONFLICT,before,"correction velocity exceeds limit at "+time);
                changed|=fit.root().length()>EPS||fit.angles().values().stream().anyMatch(a->Math.abs(a)>EPS);
                nodes.add(n);
            }
            var curve=new Curve(target,nodes,limits.hinges());
            if(!phaseSafe(curve,options))return fail(Outcome.CONSTRAINT_CONFLICT,before,"correction overlaps excluded/unknown phase");
            var after=analyze(targetRig,target,targetSurface,options,curve);
            if(!after.analyzed()||!penetrationSafe(before,after,options))
                return fail(Outcome.POST_VALIDATION_FAILED,before,"new/deeper surface penetration or invalid preview");
            if(changed){
                // Recheck every supplied mesh region between grid samples as well, with
                // the same extra sampling for baseline and correction. Fail on budget.
                var denseBefore=analyze(targetRig,target,targetSurface,options,null,true);
                var denseAfter=analyze(targetRig,target,targetSurface,options,curve,true);
                if(denseBefore.status()==Status.BUDGET_EXCEEDED||denseAfter.status()==Status.BUDGET_EXCEEDED)
                    return fail(Outcome.BUDGET_EXCEEDED,before,"midpoint surface validation budget");
                if(!denseBefore.analyzed()||!denseAfter.analyzed()||!penetrationSafe(denseBefore,denseAfter,options))
                    return fail(Outcome.POST_VALIDATION_FAILED,before,"interpolated surface penetration or invalid preview");
            }
            // Verify full-blend support on actual skinned anchors, including midpoint
            // interpolation. This is a finite check, not a continuous collision proof.
            Map<String,List<Segment>> targetSegments=new HashMap<>();
            for(var s:after.segments())targetSegments.computeIfAbsent(s.region(),x->new ArrayList<>()).add(s);
            var previousPose=curve.sample(sampler,nodes.get(0).time());
            for(int i=1;i<nodes.size();i++){
                double a=nodes.get(i-1).time(),b=nodes.get(i).time(),mid=(a+b)*.5;
                var original=sampler.sample(mid);var corrected=curve.sample(sampler,mid);
                var endPose=curve.sample(sampler,b);
                for(var span:spans)if(mid>=span.start()&&mid<=span.end()){
                    double blend=blend(mid,span,target.seconds(),limits.blendSeconds());
                    var p=span.target().position(original);
                    var goal=p.add(span.goal().add(p.scale(-1)).scale(blend));
                    double error=span.target().position(corrected).add(goal.scale(-1)).length();
                    worst=Math.max(worst,error);
                    if(error>tolerance)return fail(Outcome.POST_VALIDATION_FAILED,before,"interpolated anchor residual exceeds limit");
                    if(a>=span.start()&&b<=span.end()&&blend(a,span,target.seconds(),limits.blendSeconds())>=1-EPS
                            &&blend(b,span,target.seconds(),limits.blendSeconds())>=1-EPS){
                        var pa=span.target().position(previousPose);var pm=span.target().position(corrected);var pb=span.target().position(endPose);
                        var seg=targetSegments.get(span.target().anchor().targetRegion()).get(i-1);
                        if(seg.penetrating()||!stationary(pa,pm,mid-a,options)||!stationary(pm,pb,b-mid,options))
                            return fail(Outcome.POST_VALIDATION_FAILED,before,"full support is not stationary or penetrates");
                    }
                }
                previousPose=endPose;
            }
            return new Result(changed?Outcome.CORRECTED:Outcome.ALREADY_ACCEPTABLE,curve,before,after,spans.size(),worst,
                    "detached model-space preview; pair, terrain, anatomical limits and runtime still unverified");
        }catch(RuntimeException e){return fail(Outcome.INVALID_INPUT,before,"invalid correction input: "+e.getMessage());}
    }
    private static Result fail(Outcome outcome,SupportContactAnalyzer.Result before,String reason){
        return new Result(outcome,null,before,null,0,0,reason);
    }
    private static Point find(Surface surface,String region,String id){
        return surface.regions().stream().filter(r->r.id().equals(region)).flatMap(r->r.points().stream())
                .filter(p->p.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("unknown material point"));
    }
    private static List<Span> spans(SupportContactAnalyzer.Result report,Target target,ContactPoseSampler sampler,Options o,Limits limits){
        List<Span> out=new ArrayList<>();double start=-1,end=-1;Vec origin=null;boolean drift=false;
        for(var s:report.segments())if(s.region().equals(target.anchor().sourceRegion())){
            boolean good=s.phase()==Phase.GROUND_ALLOWED&&s.contact()==Contact.STATIONARY&&!s.penetrating()
                    &&target.anchor().sourcePoint().equals(s.contactPoint());
            if(!good||start>=0&&s.start()!=end){
                if(start>=0&&!drift&&end-start+EPS>=o.minimumDuration())out.add(span(target,start,end,sampler,o));
                start=-1;drift=false;
            }
            if(good){
                if(start<0){start=s.start();origin=vec(s.contactStart());}
                end=s.end();
                if(vec(s.contactStart()).add(origin.scale(-1)).length()>limits.sourceDrift()
                        ||vec(s.contactEnd()).add(origin.scale(-1)).length()>limits.sourceDrift())drift=true;
            }
        }
        if(start>=0&&!drift&&end-start+EPS>=o.minimumDuration())out.add(span(target,start,end,sampler,o));
        return out;
    }
    private static Span span(Target target,double start,double end,ContactPoseSampler sampler,Options o){
        var p=target.position(sampler.sample(start));
        return new Span(target,start,end,p.add(vec(o.plane().normal()).scale(-o.plane().height(p))));
    }
    private static double blend(double time,Span span,double duration,double ramp){
        double a=span.start()==0?1:(time-span.start())/ramp,b=span.end()==duration?1:(span.end()-time)/ramp;
        double v=Math.max(0,Math.min(1,Math.min(a,b)));
        return v*v*(3-2*v);
    }
    private static Map<String,SkeletonQuat> rotations(List<Hinge> hinges,Map<String,Double> angles){
        Map<String,SkeletonQuat> result=new HashMap<>();
        for(var h:hinges){
            double half=angles.getOrDefault(h.joint(),0d)*.5;
            if(half==0)continue;
            float s=(float)Math.sin(half);
            result.put(h.joint(),new SkeletonQuat(h.axis().x()*s,h.axis().y()*s,h.axis().z()*s,(float)Math.cos(half)));
        }
        return result;
    }
    private static Fit solve(ContactPoseSampler sampler,double time,List<Goal> goals,Limits limits,double tolerance){
        Map<String,Double> angles=new TreeMap<>();for(var h:limits.hinges())angles.put(h.joint(),0d);
        if(goals.isEmpty())return new Fit(new Vec(0,0,0),angles,0,0);
        var original=sampler.sample(time);
        List<Vec> desired=new ArrayList<>();
        for(var g:goals){var p=g.target().position(original);desired.add(p.add(g.desired().add(p.scale(-1)).scale(g.blend())));}
        Fit best=evaluate(sampler,time,goals,desired,limits,angles);
        double envelope=goals.stream().mapToDouble(Goal::blend).max().orElse(0);
        for(int i=0;i<ITERATIONS&&best.residual()>tolerance*.35;i++){
            double fraction=Math.pow(.65,i/2);
            for(var h:limits.hinges()){
                double bound=h.maxRadians()*envelope,step=bound*fraction*.5;
                double center=best.angles().get(h.joint());
                for(int sign:new int[]{-1,1}){
                    var trial=new TreeMap<>(best.angles());
                    trial.put(h.joint(),Math.max(-bound,Math.min(bound,center+sign*step)));
                    var f=evaluate(sampler,time,goals,desired,limits,trial);
                    if(f.error()+1e-12<best.error())best=f;
                }
            }
        }
        return best;
    }
    private static Fit evaluate(ContactPoseSampler sampler,double time,List<Goal> goals,List<Vec> desired,Limits limits,Map<String,Double> angles){
        var pose=sampler.sample(time,new Vec(0,0,0),rotations(limits.hinges(),angles));
        Vec root=new Vec(0,0,0);List<Vec> deltas=new ArrayList<>();
        for(int i=0;i<goals.size();i++){
            var d=desired.get(i).add(goals.get(i).target().position(pose).scale(-1));
            root=root.add(d);deltas.add(d);
        }
        root=root.scale(1d/goals.size());
        double max=limits.rootDistance()*goals.stream().mapToDouble(Goal::blend).max().orElse(0);
        if(root.length()>max)root=root.scale(max/root.length());
        double error=0,residual=0;
        for(var d:deltas){double e=d.add(root.scale(-1)).length();error+=e*e;residual=Math.max(residual,e);}
        return new Fit(root,Map.copyOf(angles),error,residual);
    }
    private static boolean speedOk(Node a,Node b,Limits limits){
        double dt=b.time()-a.time();
        if(dt<=0)return false;
        if(vec(b.rootOffset()).add(vec(a.rootOffset()).scale(-1)).length()>limits.rootSpeed()*dt+EPS)return false;
        for(var h:limits.hinges())if(Math.abs(b.angles().get(h.joint())-a.angles().get(h.joint()))>limits.angularSpeed()*dt+EPS)return false;
        return true;
    }
    private static boolean zero(Node n){
        return vec(n.rootOffset()).length()<=EPS&&n.angles().values().stream().allMatch(a->Math.abs(a)<=EPS);
    }
    private static boolean phaseSafe(Curve curve,Options o){
        var nodes=curve.nodes();
        for(int i=1;i<nodes.size();i++){
            var a=nodes.get(i-1);var b=nodes.get(i);
            boolean allowed=o.windows().stream().anyMatch(w->w.phase()==Phase.GROUND_ALLOWED&&a.time()>=w.start()&&b.time()<=w.end());
            if(!allowed&&(!zero(a)||!zero(b)))return false;
        }
        return true;
    }
    private static boolean stationary(Vec a,Vec b,double dt,Options o){
        if(dt<=0)return false;
        var n=vec(o.plane().normal());var d=b.add(a.scale(-1));double vertical=d.dot(n);
        return Math.abs(o.plane().height(a))<=o.heightTolerance()+EPS
                &&Math.abs(o.plane().height(b))<=o.heightTolerance()+EPS
                &&Math.abs(vertical)<=o.normalSpeed()*dt+EPS
                &&d.add(n.scale(-vertical)).length()<=o.tangentSpeed()*dt+EPS;
    }
    private static boolean penetrationSafe(SupportContactAnalyzer.Result before,SupportContactAnalyzer.Result after,Options o){
        if(before.segments().size()!=after.segments().size())return false;
        for(int i=0;i<before.segments().size();i++){
            var a=before.segments().get(i);var b=after.segments().get(i);
            if(!a.region().equals(b.region())||a.start()!=b.start()||a.end()!=b.end())return false;
            if(b.minimumHeight()<Math.min(-o.heightTolerance(),a.minimumHeight())-EPS)return false;
            if(o.plane().height(vec(b.lowestStart()))<Math.min(-o.heightTolerance(),o.plane().height(vec(a.lowestStart())))-EPS
                    ||o.plane().height(vec(b.lowestEnd()))<Math.min(-o.heightTolerance(),o.plane().height(vec(a.lowestEnd())))-EPS)return false;
        }
        return true;
    }
}
