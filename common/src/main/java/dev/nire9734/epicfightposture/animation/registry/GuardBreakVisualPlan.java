package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/**
 * Automatic visual subset for same-axis, same-name guard rigs. The bind root
 * position is anatomical, not an animated root-motion channel. Keep native
 * root, rotations, scale and unsafe/unmeasurable tracks untouched.
 */
final class GuardBreakVisualPlan {
    static final int MAX_KEYS=8192;
    private static final double MAX_DELTA=.15, AXIS_EPS=.0001, MIN_MOVEMENT=1e-5;
    private final Map<String,Double> ratios;
    private GuardBreakVisualPlan(Map<String,Double> ratios){this.ratios=Map.copyOf(ratios);}
    Map<String,Double> ratios(){return ratios;}

    record Assessment(Optional<GuardBreakVisualPlan> plan,String reason,Map<String,String> nativeTracks) {
        Assessment { nativeTracks=Map.copyOf(nativeTracks); }
    }
    private static Assessment reject(String reason){
        return new Assessment(Optional.empty(),reason,Map.of());
    }
    static Optional<GuardBreakVisualPlan> prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        return assess(source,target,clip).plan();
    }
    static Assessment assess(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        if(source==null||target==null||clip==null||!source.fingerprint().equals(clip.skeleton()))
            return reject("INVALID_SOURCE");
        if(source.fingerprint().equals(target.fingerprint()))return reject("IDENTICAL_BIND_RIG");
        if(clip.seconds()>20)return reject("DURATION_LIMIT");
        var a=SkeletonFeatures.of(source); var b=SkeletonFeatures.of(target);
        if(!a.geometryValid()||!b.geometryValid())return reject("INVALID_GEOMETRY");
        var targets=new HashMap<String,SkeletonProfile.Bone>();
        for(var bone:target.bones())targets.put(bone.name(),bone);
        // All source joints must correspond by name/parent and local basis.
        // Extra target branches remain native; no guessed mappings are introduced.
        for(var bone:source.bones()){
            var other=targets.get(bone.name());
            if(other==null||!Objects.equals(bone.parent(),other.parent()))
                return reject("STRUCTURE_MISMATCH:"+bone.name());
            var x=a.node(bone.name()); var y=b.node(bone.name());
            if(!RetargetPlan.properUniform(x.localBasis())||!RetargetPlan.properUniform(y.localBasis()))
                return reject("UNSUPPORTED_BASIS:"+bone.name());
            for(int i=0;i<12;i++)if(Math.abs(bone.bindLocal().get(i)-other.bindLocal().get(i))>AXIS_EPS)
                return reject("AXIS_MISMATCH:"+bone.name());
            // Translation (including Root bind translation) may differ. This
            // does not authorize changing the Root animation or entity motion.
        }
        int keys=0;
        Map<String,Double> ratios=new TreeMap<>();
        Map<String,String> nativeTracks=new TreeMap<>();
        double sourceEps=Math.max(1e-9,a.extent()*1e-7), targetEps=Math.max(1e-9,b.extent()*1e-7);
        for(var entry:clip.tracks().entrySet()){
            String name=entry.getKey();
            keys+=entry.getValue().size();
            if(keys>MAX_KEYS)return reject("KEY_BUDGET");
            var x=a.node(name); var y=b.node(name);
            if(x==null||y==null)return reject("UNKNOWN_SOURCE_TRACK:"+name);
            if(x.parent()==null){nativeTracks.put(name,"ROOT_NATIVE");continue;}
            double l=x.edge().length(), r=y.edge().length();
            if(l<=sourceEps||r<=targetEps){nativeTracks.put(name,"UNMEASURABLE_SEGMENT");continue;}
            double ratio=r/l;
            if(ratio<.5||ratio>2||!Double.isFinite(ratio)){
                nativeTracks.put(name,"RATIO_LIMIT:"+ratio);continue;
            }
            if(Math.abs(ratio-1)<AXIS_EPS){nativeTracks.put(name,"UNCHANGED_RATIO");continue;}
            boolean safe=true;
            double maxCorrection=0;
            for(var key:entry.getValue()){
                var p=key.translation();
                if(!allowedDelta(p.x(),p.y(),p.z(),ratio)){safe=false;break;}
                maxCorrection=Math.max(maxCorrection,Math.hypot(Math.hypot(p.x(),p.y()),p.z())*Math.abs(ratio-1));
            }
            if(!safe){nativeTracks.put(name,"DELTA_LIMIT");continue;}
            if(maxCorrection<MIN_MOVEMENT){nativeTracks.put(name,"NO_MEANINGFUL_TRANSLATION");continue;}
            ratios.put(name,ratio);
        }
        return ratios.isEmpty()
                ?new Assessment(Optional.empty(),"NO_SAFE_MOVING_TRACK",nativeTracks)
                :new Assessment(Optional.of(new GuardBreakVisualPlan(ratios)),"SAFE_TRANSLATION_SUBSET",nativeTracks);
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
