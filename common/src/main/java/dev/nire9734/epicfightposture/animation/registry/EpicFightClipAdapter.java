package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.TransformSheet;

import java.lang.reflect.Field;
import java.util.*;

/** The only version-specific clip boundary. Never mutates a registered clip. */
public final class EpicFightClipAdapter {
    private static final Field ENTRIES=entriesField();
    private EpicFightClipAdapter(){}
    private static Field entriesField() {
        // Both supported EF versions expose no read accessor for auxiliary entries.
        // Inspect only emptiness; do not modify those internal transformations.
        try {
            Field f=JointTransform.class.getDeclaredField("entries");
            return Map.class.isAssignableFrom(f.getType())&&f.trySetAccessible()?f:null;
        } catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return null;}
    }
    private static boolean plain(JointTransform t) {
        if(t==null||t.getClass()!=JointTransform.class||ENTRIES==null)return false;
        try{return ENTRIES.get(t) instanceof Map<?,?> map && map.isEmpty();}
        catch(IllegalAccessException|RuntimeException|LinkageError failure){return false;}
    }
    /** Detached source channels for diagnostics, using exactly the converter's validation boundary. */
    public record Inspection(PoseRetargeter.Clip clip,PoseRetargeter.Status failure,String reason) {
        public boolean available(){return clip!=null&&failure==null;}
    }
    private static Inspection inspectionFailure(PoseRetargeter.Status status,String reason){
        return new Inspection(null,status,reason);
    }
    public static PoseRetargeter.Result convert(RetargetPlan plan,String sourceFingerprint,AnimationClip original) {
        if(plan==null||!plan.sourceFingerprint().equals(sourceFingerprint))
            return PoseRetargeter.failure(PoseRetargeter.Status.INVALID_CLIP,"clip or plan source unavailable");
        var inspected=inspect(sourceFingerprint,original);
        return inspected.available()?PoseRetargeter.convert(plan,inspected.clip())
                :PoseRetargeter.failure(inspected.failure(),inspected.reason());
    }
    public static Inspection inspect(String sourceFingerprint,AnimationClip original) {
        if(sourceFingerprint==null||original==null)
            return inspectionFailure(PoseRetargeter.Status.INVALID_CLIP,"clip or source unavailable");
        try {
            var tracks=original.getJointTransforms();
            if(original.getClass()!=AnimationClip.class||tracks.isEmpty()||tracks.size()>PoseRetargeter.MAX_TRACKS)
                return inspectionFailure(PoseRetargeter.Status.UNSUPPORTED_TRANSFORM,"nonstandard or oversized clip");
            Map<String,List<PoseRetargeter.Key>> copy=new TreeMap<>();
            long count=0;
            for(var entry:tracks.entrySet()) {
                if(entry.getValue()==null||entry.getValue().getClass()!=TransformSheet.class)
                    return inspectionFailure(PoseRetargeter.Status.UNSUPPORTED_TRANSFORM,"nonstandard transform sheet");
                var frames=entry.getValue().getKeyframes();
                if(frames==null||frames.length==0)
                    return inspectionFailure(PoseRetargeter.Status.INVALID_CLIP,"empty track");
                count+=frames.length;
                if(count>PoseRetargeter.MAX_KEYS)
                    return inspectionFailure(PoseRetargeter.Status.INVALID_CLIP,"key budget exceeded");
                List<PoseRetargeter.Key> keys=new ArrayList<>(frames.length);
                for(var frame:frames) {
                    if(frame==null||frame.getClass()!=Keyframe.class||!plain(frame.transform()))
                        return inspectionFailure(PoseRetargeter.Status.UNSUPPORTED_TRANSFORM,
                                "unknown or auxiliary joint transform at "+entry.getKey());
                    var t=frame.transform();var p=t.translation();var r=t.rotation();var s=t.scale();
                    keys.add(new PoseRetargeter.Key(frame.time(),new SkeletonVec3(p.x,p.y,p.z),
                            PoseRetargeter.checkedRotation(r.x(),r.y(),r.z(),r.w()),new SkeletonVec3(s.x,s.y,s.z)));
                }
                copy.put(entry.getKey(),keys);
            }
            return new Inspection(new PoseRetargeter.Clip(sourceFingerprint,original.getClipTime(),copy),null,"plain source clip");
        } catch(RuntimeException|LinkageError failure) {
            return inspectionFailure(PoseRetargeter.Status.INVALID_CLIP,"clip channel inspection or conversion failed");
        }
    }
    /** Fresh, detached EF data for diagnostics only. No registration, baking, animation instance or playback. */
    public static AnimationClip materializePreview(PoseRetargeter.Result result) {
        if(result==null||!result.previewReady())throw new IllegalArgumentException("converted preview required");
        var original=result.clip();var preview=new AnimationClip();
        for(var entry:original.tracks().entrySet()) {
            List<Keyframe> frames=new ArrayList<>();
            for(var key:entry.getValue()) {
                var p=key.translation();var q=key.rotation();var s=key.scale();
                frames.add(new Keyframe(key.time(),JointTransform.fromPrimitives(p.x(),p.y(),p.z(),
                        q.x(),q.y(),q.z(),q.w(),s.x(),s.y(),s.z())));
            }
            preview.addJointTransform(entry.getKey(),new TransformSheet(frames));
        }
        preview.setClipTime(original.seconds());
        return preview;
    }
}
