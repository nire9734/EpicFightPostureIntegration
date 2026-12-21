package dev.nire9734.epicfightposture.animation.registry;

import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import java.util.*;

/** Shared, bounded bind-rig capture. No server or client state is retained here. */
public final class EpicFightSkeletonReader {
    private EpicFightSkeletonReader() {}
    public static SkeletonProfile inspect(Armature armature) {
        if (armature == null) throw new IllegalArgumentException("missing armature");
        int count = armature.getJointNumber();
        if (count <= 0 || count > 512) throw new IllegalArgumentException("joint count");
        List<SkeletonProfile.Bone> bones = new ArrayList<>();
        Set<Joint> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        capture(armature.rootJoint, null, bones, seen, count);
        if (bones.size() != count) throw new IllegalArgumentException("incomplete armature");
        return SkeletonProfile.of(bones);
    }

    private static void capture(Joint joint, String parent, List<SkeletonProfile.Bone> bones,
                                Set<Joint> seen, int count) {
        if (joint == null || !seen.add(joint) || seen.size() > count)
            throw new IllegalArgumentException("malformed hierarchy");
        var m = joint.getLocalTransform();
        if (m == null) throw new IllegalArgumentException("missing transform");
        bones.add(new SkeletonProfile.Bone(joint.getId(), joint.getName(), parent,
                List.of(m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13,
                        m.m20, m.m21, m.m22, m.m23, m.m30, m.m31, m.m32, m.m33)));
        for (Joint child : joint.getSubJoints()) capture(child, joint.getName(), bones, seen, count);
    }
}


