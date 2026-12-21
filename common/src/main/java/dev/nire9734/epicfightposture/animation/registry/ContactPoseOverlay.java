package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import static dev.nire9734.epicfightposture.animation.registry.ContactPoseSampler.*;

/** Applies validated model-space correction to a FRESH detached EF raw pose.
 * No world position or root motion controller changes. */
final class ContactPoseOverlay {
    private final ContactCorrection.Curve curve;
    private final String root;
    private final SkeletonFeatures.Basis basis;

    ContactPoseOverlay(SkeletonProfile rig, PoseRetargeter.Clip clip, ContactCorrection.Curve curve) {
        if (curve == null || !curve.matches(clip) || !rig.fingerprint().equals(clip.skeleton()))
            throw new IllegalArgumentException("contact curve/clip/rig mismatch");
        var features = SkeletonFeatures.of(rig);
        if (!features.geometryValid()) throw new IllegalArgumentException("invalid contact rig");
        root = features.root();
        basis = features.node(root).localBasis();
        for (var h : curve.hinges()) if (features.node(h.joint()) == null)
            throw new IllegalArgumentException("missing contact hinge");
        this.curve = curve;
    }

    void apply(Pose pose, float time) {
        var node = curve.at(time);
        var offsets = pose.getJointTransformData();
        var p = basis.inverseTransform(vec(node.rootOffset()));
        if (p.length() > 0) {
            var old = offsets.getOrDefault(root, identity());
            var tr = old.translation(); var q = old.rotation(); var s = old.scale();
            var corrected = vector(p.add(new SkeletonFeatures.Vec(tr.x,tr.y,tr.z)));
            offsets.put(root, JointTransform.fromPrimitives(corrected.x(),corrected.y(),corrected.z(),
                    q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z));
        }
        for (var h : curve.hinges()) {
            double half = node.angles().get(h.joint())*.5;
            if (half == 0) continue;
            float sin = (float)Math.sin(half);
            var adjustment = new SkeletonQuat(h.axis().x()*sin,h.axis().y()*sin,h.axis().z()*sin,(float)Math.cos(half));
            var old = offsets.getOrDefault(h.joint(),identity());
            var t = old.translation(); var s = old.scale(); var q = old.rotation();
            // EF FK uses inverse of stored quaternion; active correction precedes
            // existing active rotation, so stored rotation multiplies inverse correction.
            var corrected = PoseRetargeter.checkedRotation(q.x(),q.y(),q.z(),q.w()).multiply(adjustment.inverse());
            offsets.put(h.joint(),JointTransform.fromPrimitives(t.x,t.y,t.z,
                    corrected.x(),corrected.y(),corrected.z(),corrected.w(),s.x,s.y,s.z));
        }
    }

    private static JointTransform identity() {
        return JointTransform.fromPrimitives(0,0,0,0,0,0,1,1,1,1);
    }
}
