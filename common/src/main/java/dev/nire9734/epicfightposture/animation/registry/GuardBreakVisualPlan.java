package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Conservative automatic visual subset: measured local translation only.
 * Never changes root, rotation, scale, contact or gameplay eligibility. */
final class GuardBreakVisualPlan {
    static final int MAX_KEYS=8192;
    private static final double MAX_DELTA=.15, AXIS_EPS=.0001;
    private final Map<String,Double> ratios;
    private GuardBreakVisualPlan(Map<String,Double> ratios){this.ratios=Map.copyOf(ratios);}
    Map<String,Double> ratios(){return ratios;}

    static Optional<GuardBreakVisualPlan> prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        if(source==null||target==null||clip==null||!source.fingerprint().equals(clip.skeleton())
                ||source.fingerprint().equals(target.fingerprint())||clip.seconds()>20)return Optional.empty();
        var build=RetargetPlan.prepare(source,target);
        if(!build.ready()||!build.plan().extraTargetJoints().isEmpty())return Optional.empty();
        var plan=build.plan();
        if(!plan.checkTracks(clip.tracks().keySet()).complete())return Optional.empty();
        var targets=new HashMap<String,SkeletonProfile.Bone>();
        for(var bone:target.bones())targets.put(bone.name(),bone);
        for(var bone:source.bones()){
            var other=targets.get(bone.name());
            if(other==null||!Objects.equals(bone.parent(),other.parent()))return Optional.empty();
            for(int i=0;i<12;i++)if(Math.abs(bone.bindLocal().get(i)-other.bindLocal().get(i))>AXIS_EPS)return Optional.empty();
            if(bone.parent()==null&&!bone.bindLocal().equals(other.bindLocal()))return Optional.empty();
        }
        int keys=0;
        Map<String,Double> ratios=new HashMap<>();
        for(var entry:clip.tracks().entrySet()){
            keys+=entry.getValue().size();
            if(keys>MAX_KEYS)return Optional.empty();
            var binding=plan.bindings().get(entry.getKey());
            if(binding==null||binding.semanticReviewRequired())return Optional.empty();
            if(binding.kind()!=RetargetPlan.SegmentKind.MEASURED)continue;
            double ratio=binding.lengthRatio();
            if(ratio<.5||ratio>2||!Double.isFinite(ratio))return Optional.empty();
            if(Math.abs(ratio-1)<AXIS_EPS)continue;
            boolean movement=false;
            for(var key:entry.getValue()){
                var p=key.translation();
                if(!allowedDelta(p.x(),p.y(),p.z(),ratio))return Optional.empty();
                movement|=p.x()!=0||p.y()!=0||p.z()!=0;
            }
            if(movement)ratios.put(entry.getKey(),ratio);
        }
        return ratios.isEmpty()?Optional.empty():Optional.of(new GuardBreakVisualPlan(ratios));
    }
    static boolean allowedDelta(float x,float y,float z,double ratio){
        return Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z)&&Double.isFinite(ratio)
                &&Math.hypot(Math.hypot(x,y),z)*Math.abs(ratio-1)<=MAX_DELTA;
    }
    static double weight(float time,float duration){
        if(!Float.isFinite(time)||!Float.isFinite(duration)||duration<=0||time<0||time>duration)return 0;
        double edge=Math.min(.12,duration*.25);
        double w=Math.min(1,Math.min(time,duration-time)/edge);
        return w*w*(3-2*w);
    }
}
