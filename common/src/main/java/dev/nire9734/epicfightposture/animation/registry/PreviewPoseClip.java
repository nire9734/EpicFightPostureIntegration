package dev.nire9734.epicfightposture.animation.registry;

import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.Pose;
import java.util.*;

/** Detached, finite render-only preparation. Does not register a playable animation. */
public final class PreviewPoseClip {
    private final AnimationClip clip;
    private final ContactPoseOverlay contact;
    private final Set<String> tracks;
    private final String fingerprint;
    private final Set<PoseRetargeter.Review> reviews;

    private PreviewPoseClip(PoseRetargeter.Result result) { this(result,null); }

    private PreviewPoseClip(PoseRetargeter.Result result, ContactPoseOverlay contact) {
        this.contact = contact;
        clip = EpicFightClipAdapter.materializePreview(result);
        tracks = Set.copyOf(result.clip().tracks().keySet());
        fingerprint = result.clip().skeleton();
        reviews = result.reviews();
        // Exercise actual EF sampling before permitting a render.
        sample(0);
        sample(seconds() * .5f);
        sample(seconds());
    }

    public static PreviewPoseClip prepare(SkeletonProfile source, SkeletonProfile target,
                                          AnimationClip original, boolean transformed) {
        var plan = RetargetPlan.prepare(source, target);
        if (!plan.ready()) throw new IllegalArgumentException(plan.reason());
        var inspected = EpicFightClipAdapter.inspect(source.fingerprint(), original);
        if (!inspected.available()) throw new IllegalArgumentException(inspected.reason());
        var raw = inspected.clip();
        if (raw.seconds() > 20) throw new IllegalArgumentException("preview duration exceeds 20 seconds");
        var converted = PoseRetargeter.convert(plan.plan(), raw);
        if (!converted.previewReady()) throw new IllegalArgumentException(converted.reason());
        if (transformed) return new PreviewPoseClip(converted);
        // Raw comparison is allowed only when the target has every original
        // animated joint. No dropping or renaming tracks to fake a comparison.
        Set<String> names = new HashSet<>();
        for (var bone : target.bones()) names.add(bone.name());
        if (!names.containsAll(raw.tracks().keySet()))
            throw new IllegalArgumentException("raw comparison would contain unknown target joints");
        var comparison = new PoseRetargeter.Clip(target.fingerprint(), raw.seconds(), raw.tracks());
        return new PreviewPoseClip(new PoseRetargeter.Result(PoseRetargeter.Status.PREVIEW_READY,
                comparison, converted.reviews(), "uncorrected local-channel comparison only"));
    }

    /** Only a solver-validated curve for the exact converted clip may be applied.
     * Not used automatically when geometry/support evidence is absent. */
    public static PreviewPoseClip prepareCorrected(SkeletonProfile target, PoseRetargeter.Result converted,
                                                   ContactCorrection.Result correction) {
        if (converted == null || !converted.previewReady() || correction == null || !correction.previewReady())
            throw new IllegalArgumentException("validated conversion and contact result required");
        return new PreviewPoseClip(converted,new ContactPoseOverlay(target,converted.clip(),correction.curve()));
    }

    public float seconds() { return clip.getClipTime(); }
    public String fingerprint() { return fingerprint; }
    public Set<PoseRetargeter.Review> reviews() { return reviews; }

    /** A fresh EF Pose for one draw, with no access to registered clip or animator state. */
    public Pose sample(float time) {
        if (!Float.isFinite(time) || time < 0 || time > seconds())
            throw new IllegalArgumentException("preview time outside clip");
        Pose pose = clip.getPoseInTime(time);
        if (pose == null || !pose.getJointTransformData().keySet().equals(tracks))
            throw new IllegalArgumentException("EF pose track mismatch");
        if (contact != null) contact.apply(pose,time);
        for (var transform : pose.getJointTransformData().values()) {
            if (transform == null) throw new IllegalArgumentException("missing EF joint transform");
            var p = transform.translation(); var q = transform.rotation(); var s = transform.scale();
            if (!Float.isFinite(p.x) || !Float.isFinite(p.y) || !Float.isFinite(p.z)
                    || !Float.isFinite(q.x()) || !Float.isFinite(q.y()) || !Float.isFinite(q.z()) || !Float.isFinite(q.w())
                    || !Float.isFinite(s.x) || !Float.isFinite(s.y) || !Float.isFinite(s.z))
                throw new IllegalArgumentException("nonfinite EF pose");
        }
        return pose;
    }
}
