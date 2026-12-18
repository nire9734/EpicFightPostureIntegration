package dev.nire9734.epicfightposture.compat.golem;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;

/**
 * Biped attack animations address joints by name. Accept a different concrete
 * armature class only if all required bones retain their named parent paths.
 * Extra sibling joints and different non-root indices are allowed; each index
 * must still be valid in its own rig. The root id is preserved because EF's
 * root-collider shortcut compares both root name and id.
 */
final class GolemAttackerRigPolicy {
    private record Pair(Joint actual, Joint required) {}

    static boolean supports(Armature actual, Armature required) {
        return mismatch(actual, required) == null;
    }

    /** Null means compatible; otherwise return the first failed structural contract. */
    static String mismatch(Armature actual, Armature required) {
        if (actual == null || required == null || actual.rootJoint == null || required.rootJoint == null)
            return "MISSING_RIG_OR_ROOT";
        if (actual.getJointNumber() < required.getJointNumber()) return "JOINT_COUNT";
        if (actual.rootJoint.getId() != required.rootJoint.getId()) return "ROOT_ID";
        var work = new ArrayDeque<Pair>();
        Set<Joint> seenActual = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Joint> seenRequired = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<String> names = new HashSet<>();
        work.add(new Pair(actual.rootJoint, required.rootJoint));
        while (!work.isEmpty()) {
            Pair pair = work.removeLast();
            Joint a = pair.actual(), r = pair.required();
            if (!seenActual.add(a) || !seenRequired.add(r)
                    || !names.add(r.getName()) || !r.getName().equals(a.getName())
                    || !registered(actual, a) || !registered(required, r)
                    || seenRequired.size() > required.getJointNumber()) return "INVALID_JOINT_" + r.getName();
            for (Joint child : r.getSubJoints()) {
                Joint match = null;
                for (Joint candidate : a.getSubJoints()) {
                    if (child.getName().equals(candidate.getName())) {
                        if (match != null) return "DUPLICATE_CHILD_" + child.getName();
                        match = candidate;
                    }
                }
                if (match == null) return "MISSING_CHILD_" + r.getName() + "/" + child.getName();
                work.add(new Pair(match, child));
            }
        }
        return seenRequired.size() == required.getJointNumber() ? null : "INCOMPLETE_REQUIRED_LAYOUT";
    }

    private static boolean registered(Armature armature, Joint joint) {
        int id = joint.getId();
        return id >= 0 && id < armature.getJointNumber()
                && armature.searchJointByName(joint.getName()) == joint
                && armature.searchJointById(id) == joint;
    }

    private GolemAttackerRigPolicy() {}
}
