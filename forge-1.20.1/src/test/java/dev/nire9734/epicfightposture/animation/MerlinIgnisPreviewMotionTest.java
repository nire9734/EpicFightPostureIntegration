package dev.nire9734.epicfightposture.animation;

import java.util.*;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import static org.junit.jupiter.api.Assertions.*;

class MerlinIgnisPreviewMotionTest {
    private static Joint add(Map<String, Joint> all, String name, Joint... children) {
        Joint joint = new Joint(name, all.size(), new OpenMatrix4f());
        joint.addSubJoints(children);
        all.put(name, joint);
        return joint;
    }

    private static Armature rig(boolean reparentShield) {
        Map<String, Joint> j = new HashMap<>();
        Joint sword = add(j, "sword");
        Joint shield = add(j, "shield");
        Joint right = add(j, "shoulder_R", add(j, "arm_up_R",
                add(j, "arm_down_R", add(j, "hand_R", sword))));
        Joint hand = reparentShield ? add(j, "hand_L", shield) : add(j, "hand_L");
        Joint down = reparentShield ? add(j, "arm_down_L", hand) : add(j, "arm_down_L", hand, shield);
        Joint left = add(j, "shoulder_L", add(j, "arm_up_L", down));
        Joint chest = add(j, "chest", add(j, "head"), right, left);
        Joint root = add(j, "Root", add(j, "body", chest));
        return new Armature("fixture", j.size(), root, j);
    }

    @Test void expectedTreeAcceptedButReparentedShieldRejected() {
        assertTrue(MerlinIgnisRig.matches(rig(false)));
        assertFalse(MerlinIgnisRig.matches(rig(true)));
        assertFalse(MerlinIgnisRig.matches(null));
    }

    @Test void previewClipsCoverOnlyVerifiedJointsAndHaveFixedRoot() {
        verify(MerlinIgnisPreviewMotion.neutralize(), 3F);
        verify(MerlinIgnisPreviewMotion.victim(), 5F);
    }

    private static void verify(AnimationClip clip, float duration) {
        assertEquals(duration, clip.getClipTime());
        assertEquals(MerlinIgnisRig.joints(), clip.getJointTransforms().keySet());
        for (var sheet : clip.getJointTransforms().values()) {
            var frames = sheet.getKeyframes();
            assertEquals(0F, frames[0].time());
            assertEquals(duration, frames[frames.length - 1].time());
            for (var frame : frames) {
                assertTrue(Float.isFinite(frame.time()));
                assertEquals(1F, frame.transform().rotation().lengthSquared(), 1.0E-4F);
            }
        }
        for (var frame : clip.getJointTransform("Root").getKeyframes()) {
            var t = frame.transform();
            assertEquals(0F, t.translation().x);
            assertEquals(0F, t.translation().y);
            assertEquals(0F, t.translation().z);
            assertEquals(1F, t.rotation().w, 1E-5F);
        }
    }

    @Test void pairedVictimTimelineReactsAtBothCanonicalHitWindows() {
        var clip = MerlinIgnisPreviewMotion.victim();
        var chest = clip.getJointTransform("chest");
        // Greater absolute X rotation at the end of each native hit window.
        assertTrue(Math.abs(chest.getInterpolatedRotation(.93F).x)
                > Math.abs(chest.getInterpolatedRotation(.70F).x));
        assertTrue(Math.abs(chest.getInterpolatedRotation(3.36F).x)
                > Math.abs(chest.getInterpolatedRotation(3.10F).x));
    }
}
