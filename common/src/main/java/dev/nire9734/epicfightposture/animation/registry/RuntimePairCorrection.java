package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;

/** Conservative relative-anchor fit, using PAIR.1's reference-gap principle.
 * A collider-joint origin is only a geometric proxy, not a weapon hit certificate. */
final class RuntimePairCorrection {
    private static final double REFERENCE_LIMIT=.20, AMBIGUITY=.025, MAX_ERROR=.18, MAX_SHIFT=.025, DEAD=.012;
    record Anchor(String joint,Vec referenceGap,Vec targetGap) {}
    record Fit(String joint,Vec shift) {}
    static double phaseWeight(double time,double start,double end){
        if(!Double.isFinite(time)||!Double.isFinite(start)||!Double.isFinite(end)
                ||end<=start||time<=start||time>=end)return 0;
        double edge=Math.min(.05,(end-start)*.25);
        double w=Math.min(1,Math.min(time-start,end-time)/edge);
        return w*w*(3-2*w);
    }
    static Optional<Fit> solve(List<Anchor> anchors,double weight){
        if(anchors==null||anchors.isEmpty()||anchors.size()>16||!Double.isFinite(weight)||weight<=0||weight>1)
            return Optional.empty();
        List<Anchor> ranked=new ArrayList<>();
        for(var a:anchors){
            if(a==null||a.joint()==null||a.referenceGap()==null||a.targetGap()==null
                    ||!a.referenceGap().bounded()||!a.targetGap().bounded())return Optional.empty();
            ranked.add(a);
        }
        ranked.sort(Comparator.comparingDouble(a->a.referenceGap().length()));
        var best=ranked.get(0);double distance=best.referenceGap().length();
        if(distance>=REFERENCE_LIMIT||(ranked.size()>1&&ranked.get(1).referenceGap().length()-distance<AMBIGUITY))
            return Optional.empty();
        Vec error=best.referenceGap().add(best.targetGap().scale(-1));
        // Horizontal alone: do not compete with the existing support overlay.
        Vec horizontal=new Vec(error.x(),0,error.z());
        double length=horizontal.length();
        if(error.length()>MAX_ERROR||length<=DEAD)return Optional.empty();
        double separation=ranked.size()==1?1:Math.min(1,
                (ranked.get(1).referenceGap().length()-distance-AMBIGUITY)/.035);
        double w=Math.min(1,(length-DEAD)/DEAD)*Math.min(1,(REFERENCE_LIMIT-distance)/.05)
                *Math.min(1,(MAX_ERROR-error.length())/.03)*Math.max(0,separation)*weight;
        Vec shift=horizontal.scale(w*Math.min(1,MAX_SHIFT/length));
        return shift.length()>1e-5?Optional.of(new Fit(best.joint(),shift)):Optional.empty();
    }
    private RuntimePairCorrection(){}
}
