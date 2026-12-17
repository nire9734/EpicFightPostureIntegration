package dev.nire9734.epicfightposture.neoforge.compat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import static org.junit.jupiter.api.Assertions.*;

class NeoForgeRigContractTest {
    private static Armature rig(float pivot, String name, boolean detached) {
        Joint root = new Joint("root", 0, new OpenMatrix4f());
        OpenMatrix4f local = new OpenMatrix4f();
        local.m30 = pivot;
        Joint child = new Joint(name, 1, local);
        if (!detached) root.addSubJoints(child);
        Armature rig = new Armature("same_identifier", 2, root, Map.of("root", root, name, child));
        rig.bakeOriginMatrices();
        return rig;
    }

    @Test void sameStandardAndEquivalentCustomReapproveExistingAndNewIndividuals() {
        for (float pivot : new float[]{0F, 1.25F}) {
            var old = rig(pivot, "child", false);
            var proof = new NeoForgeRigContract.Proof(old);
            var initial = NeoForgeRigContract.capture(rig(pivot, "child", false));
            assertTrue(proof.approve(old, initial, 1));
            assertFalse(proof.approve(old, null, 2)); // scan/re-registration not ready
            var equivalent = NeoForgeRigContract.capture(rig(pivot, "child", false));
            assertTrue(proof.approve(old, equivalent, 2));
            var fresh = rig(pivot, "child", false);
            assertTrue(new NeoForgeRigContract.Proof(fresh).approve(fresh, equivalent, 2));
        }
    }

    @Test void standardCustomTransitionsAndSameIdChangedStructureAreRejected() {
        var standard = rig(0F, "child", false);
        var custom = rig(2F, "child", false);
        var a = new NeoForgeRigContract.Proof(standard);
        var b = new NeoForgeRigContract.Proof(custom);
        assertFalse(a.approve(standard, NeoForgeRigContract.capture(custom), 2));
        assertFalse(b.approve(custom, NeoForgeRigContract.capture(standard), 3));
        assertFalse(a.approve(standard, NeoForgeRigContract.capture(rig(0F, "other_name", false)), 4));
        assertNull(NeoForgeRigContract.capture(rig(0F, "child", true)));
    }

    @Test void meshMustReferenceExistingDenseJointIds() {
        var contract = NeoForgeRigContract.capture(rig(0F, "child", false));
        assertNotNull(contract);
        assertTrue(contract.supportsMesh(new int[][]{{0, 1}, {1}}));
        assertFalse(contract.supportsMesh(new int[][]{{0, 2}}));
        assertFalse(contract.supportsMesh(new int[][]{{-1}}));
    }

    @Test void attachmentSwapAndInPlaceBindChangesDoNotReapproveOldAnimator() {
        var attached = rig(0F, "child", false);
        var proof = new NeoForgeRigContract.Proof(attached);
        var candidate = NeoForgeRigContract.capture(rig(0F, "child", false));
        assertTrue(proof.approve(attached, candidate, 1));
        assertFalse(proof.approve(rig(0F, "child", false), candidate, 2));
        attached.rootJoint.removeSubJoints(attached.searchJointById(1));
        assertFalse(proof.approve(attached, candidate, 2));
    }
}
