package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Conservative runtime policy. Geometric evidence is not authored contact intent. */
final class RuntimeSupportCorrection {
    private static final double MIN_DURATION=.10, FADE=.08, DEAD_ZONE=.008;
    private static final double GUARD_LIMIT=.10, PAIR_LIMIT=.035;
    record Candidate(String region,String point,double start,double end) {
        double weight(double time){
            double x=Math.max(0,Math.min(1,Math.min(time-start,end-time)/FADE));
            return x*x*(3-2*x);
        }
    }
    static List<Candidate> candidates(Result evidence){
        if(evidence==null||!evidence.analyzed())return List.of();
        Map<String,Candidate> active=new HashMap<>();
        List<Candidate> result=new ArrayList<>();
        for(var s:evidence.segments()){
            var previous=active.remove(s.region());
            boolean usable=s.phase()==Phase.UNKNOWN&&s.evidence()==Evidence.MESH_SURFACE
                    &&!s.penetrating()&&s.contactPoint()!=null&&s.tangentSpeed()>=0
                    &&s.tangentSpeed()<=evidence.options().tangentSpeed();
            if(usable&&previous!=null&&previous.point().equals(s.contactPoint())
                    &&Math.abs(previous.end()-s.start())<1e-6){
                active.put(s.region(),new Candidate(s.region(),s.contactPoint(),previous.start(),s.end()));
            }else{
                finish(result,previous);
                if(usable)active.put(s.region(),new Candidate(s.region(),s.contactPoint(),s.start(),s.end()));
            }
        }
        active.values().forEach(c->finish(result,c));
        result.sort(Comparator.comparingDouble(Candidate::start).thenComparing(Candidate::region));
        return List.copyOf(result);
    }
    private static void finish(List<Candidate> result,Candidate c){
        if(c!=null&&c.end()-c.start()>=MIN_DURATION)result.add(c);
    }
    /** Lowest surface point for each matching dominant joint, relative to its bind floor.
     * All mesh vertices also participate in the global penetration guard. */
    static double offset(List<Candidate> candidates,double time,Map<String,Double> heights,
                         double globalMin,boolean paired,double clipWeight){
        if(!Double.isFinite(time)||!Double.isFinite(globalMin)||!Double.isFinite(clipWeight)
                ||clipWeight<=0||clipWeight>1)return 0;
        double limit=paired?PAIR_LIMIT:GUARD_LIMIT;
        // A deeply intersecting pose is not suitable for a small visual correction.
        if(globalMin< -limit)return 0;
        double weight=0,lowest=Double.POSITIVE_INFINITY;
        for(var c:candidates){
            double w=c.weight(time);
            Double h=heights.get(c.region());
            if(w<=0||h==null||!Double.isFinite(h))continue;
            lowest=Math.min(lowest,h);
            weight=Math.max(weight,w);
        }
        if(weight==0||Math.abs(lowest)>limit||Math.abs(lowest)<DEAD_ZONE)return 0;
        double delta=-lowest;
        if(delta<0){
            // Unknown pair intent: never pull a possibly lifted victim downward.
            if(paired)return 0;
            // Lowering cannot create new sampled penetration anywhere on the body.
            delta=Math.max(delta,-Math.max(0,globalMin));
        }
        return delta*weight*clipWeight;
    }
    private RuntimeSupportCorrection(){}
}
