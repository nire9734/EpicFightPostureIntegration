package dev.nire9734.epicfightposture.compat.golem;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;

import static org.junit.jupiter.api.Assertions.*;

class GolemAttackerRigPolicyTest {
    private static Joint joint(String name, int id, Joint... children) {
        Joint joint = new Joint(name, id, new OpenMatrix4f());
        joint.addSubJoints(children);
        return joint;
    }

    private static Armature rig(Joint root, Joint... joints) {
        Map<String, Joint> byName = new HashMap<>();
        byName.put(root.getName(), root);
        for (Joint joint : joints) byName.put(joint.getName(), joint);
        return new Armature("fixture", byName.size(), root, byName);
    }

    private static Armature required() {
        Joint hand = joint("Hand", 2);
        Joint spine = joint("Spine", 1, hand);
        return rig(joint("Root", 0, spine), spine, hand);
    }

    @Test
    void plainArmatureWithRequiredBipedLayoutIsAccepted() {
        assertTrue(GolemAttackerRigPolicy.supports(required(), required()));
    }

    @Test
    void additionalWeaponBonesAndRemappedNonRootIdsAreAccepted() {
        Joint hand = joint("Hand", 3);
        Joint extra = joint("WeaponExtra", 1);
        Joint spine = joint("Spine", 2, extra, hand);
        assertTrue(GolemAttackerRigPolicy.supports(rig(joint("Root", 0, spine), spine, extra, hand), required()));
    }

    @Test
    void missingOrReparentedRequiredBoneIsRejected() {
        Joint spine = joint("Spine", 1);
        Joint extra = joint("WeaponExtra", 2);
        assertFalse(GolemAttackerRigPolicy.supports(rig(joint("Root", 0, spine, extra), spine, extra), required()));
        Joint hand = joint("Hand", 2);
        assertFalse(GolemAttackerRigPolicy.supports(rig(joint("Root", 0, spine, hand), spine, hand), required()));
    }

    @Test
    void invalidIndexRootIdentityAndMissingRigAreRejected() {
        Joint hand = joint("Hand", 5);
        Joint spine = joint("Spine", 1, hand);
        assertFalse(GolemAttackerRigPolicy.supports(rig(joint("Root", 0, spine), spine, hand), required()));
        Joint hand2 = joint("Hand", 2);
        Joint spine2 = joint("Spine", 0, hand2);
        assertFalse(GolemAttackerRigPolicy.supports(rig(joint("Root", 1, spine2), spine2, hand2), required()));
        assertFalse(GolemAttackerRigPolicy.supports(null, required()));
    }
}
