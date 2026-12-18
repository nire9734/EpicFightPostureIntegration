package dev.nire9734.epicfightposture.animation;

import java.util.*;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;

/** Required joint names and parent relations of the verified Merlin Ignis API.
 * No mesh, bind matrices, or animation data from the addon are embedded. */
final class MerlinIgnisRig {
    private static final Map<String, String> PARENTS = Map.ofEntries(
            Map.entry("Root", ""), Map.entry("body", "Root"),
            Map.entry("chest", "body"), Map.entry("head", "chest"),
            Map.entry("shoulder_R", "chest"), Map.entry("arm_up_R", "shoulder_R"),
            Map.entry("arm_down_R", "arm_up_R"), Map.entry("hand_R", "arm_down_R"),
            Map.entry("sword", "hand_R"), Map.entry("shoulder_L", "chest"),
            Map.entry("arm_up_L", "shoulder_L"), Map.entry("arm_down_L", "arm_up_L"),
            Map.entry("shield", "arm_down_L"), Map.entry("hand_L", "arm_down_L"));

    static Set<String> joints() { return PARENTS.keySet(); }

    static boolean matches(Armature rig) {
        if (rig == null || rig.rootJoint == null || rig.getJointNumber() != PARENTS.size()) return false;
        var seen = new HashMap<String, String>();
        var ids = new HashSet<Integer>();
        return walk(rig, rig.rootJoint, "", seen, ids) && seen.equals(PARENTS);
    }

    private static boolean walk(Armature rig, Joint joint, String parent,
                                Map<String, String> seen, Set<Integer> ids) {
        String name = joint.getName();
        int id = joint.getId();
        // Bound recursion by the known schema, rejecting cycles and duplicates.
        if (!Objects.equals(PARENTS.get(name), parent) || seen.putIfAbsent(name, parent) != null
                || id < 0 || id >= PARENTS.size() || !ids.add(id)
                || rig.searchJointByName(name) != joint || rig.searchJointById(id) != joint) return false;
        for (Joint child : joint.getSubJoints()) {
            if (!walk(rig, child, name, seen, ids)) return false;
        }
        return true;
    }
    private MerlinIgnisRig() {}
}
