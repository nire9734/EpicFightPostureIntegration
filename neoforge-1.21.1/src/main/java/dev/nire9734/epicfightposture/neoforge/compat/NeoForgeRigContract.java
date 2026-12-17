package dev.nire9734.epicfightposture.neoforge.compat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;

/** Immutable structural proof, never a renderer or animator mutation. */
public final class NeoForgeRigContract {
    private record Entry(int id, String name, int parent, int childIndex,
                         List<Float> local, List<Float> inverseBind) {}
    private record Node(Joint joint, int parent, int childIndex) {}

    public static final class Snapshot {
        private final Class<?> kind;
        private final List<Entry> joints;
        private final Set<Integer> ids;

        private Snapshot(Class<?> kind, List<Entry> joints, Set<Integer> ids) {
            this.kind = kind;
            this.joints = List.copyOf(joints);
            this.ids = Set.copyOf(ids);
        }

        public boolean equivalent(Snapshot other) {
            return other != null && kind == other.kind && joints.equals(other.joints);
        }

        /** Check every vertex reference, including negative IDs and missing joints. */
        public boolean supportsMesh(int[][] references) {
            if (references == null || references.length == 0) return false;
            for (int[] vertex : references) {
                if (vertex == null) return false;
                for (int id : vertex) if (!ids.contains(id)) return false;
            }
            return true;
        }
    }

    /** The captured instance and its original bind contract remain immutable in the proof. */
    public static final class Proof {
        private final Armature constructed;
        private final Snapshot original;
        private long approvedGeneration = -1;
        private Snapshot approvedCandidate;

        public Proof(Armature armature) {
            constructed = armature;
            original = capture(armature);
        }

        public synchronized boolean approve(Armature attached, Snapshot candidate, long generation) {
            if (attached == null || attached != constructed || original == null || candidate == null
                    || generation < 0) return false;
            if (approvedGeneration == generation && approvedCandidate == candidate) return true;
            Snapshot live = capture(attached);
            if (!original.equivalent(live) || !original.equivalent(candidate)) return false;
            approvedGeneration = generation;
            approvedCandidate = candidate;
            return true;
        }
    }

    public static Snapshot capture(Armature armature) {
        if (armature == null) return null;
        try {
            int count = armature.getJointNumber();
            if (count <= 0 || armature.rootJoint == null) return null;
            Set<Joint> visited = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
            Set<Integer> ids = new HashSet<>();
            Set<String> names = new HashSet<>();
            List<Entry> joints = new ArrayList<>();
            ArrayDeque<Node> todo = new ArrayDeque<>();
            todo.push(new Node(armature.rootJoint, -1, 0));
            while (!todo.isEmpty()) {
                Node node = todo.pop();
                Joint joint = node.joint();
                if (!visited.add(joint) || joint.getId() < 0 || joint.getId() >= count
                        || joint.getName() == null || !ids.add(joint.getId()) || !names.add(joint.getName())
                        || armature.searchJointById(joint.getId()) != joint
                        || armature.searchJointByName(joint.getName()) != joint) return null;
                var local = matrix(joint.getLocalTransform());
                var inverse = matrix(joint.getToOrigin());
                if (local == null || inverse == null) return null;
                joints.add(new Entry(joint.getId(), joint.getName(), node.parent(), node.childIndex(), local, inverse));
                var children = joint.getSubJoints();
                if (children == null) return null;
                for (int i = children.size() - 1; i >= 0; i--) {
                    if (children.get(i) == null) return null;
                    todo.push(new Node(children.get(i), joint.getId(), i));
                }
            }
            // Epic Fight's pose matrices and mesh skinning require dense joint IDs.
            return ids.size() == count ? new Snapshot(armature.getClass(), joints, ids) : null;
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    private static List<Float> matrix(OpenMatrix4f m) {
        if (m == null) return null;
        float[] values = {m.m00,m.m01,m.m02,m.m03,m.m10,m.m11,m.m12,m.m13,
                m.m20,m.m21,m.m22,m.m23,m.m30,m.m31,m.m32,m.m33};
        List<Float> result = new ArrayList<>(16);
        for (float v : values) {
            if (!Float.isFinite(v)) return null;
            result.add(v == 0F ? 0F : v);
        }
        return List.copyOf(result);
    }

    private NeoForgeRigContract() {}
}
