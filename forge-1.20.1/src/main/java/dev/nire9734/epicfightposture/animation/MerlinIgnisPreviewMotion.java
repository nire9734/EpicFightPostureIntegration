package dev.nire9734.epicfightposture.animation;

import org.joml.Quaternionf;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.TransformSheet;

/** Original provisional brace/recoil motions, authored as joint-local rotations.
 * No root translation, damage events, phase events, or external animation tracks.
 * The 5 s victim timeline targets CE's verified 0.76–0.93 and 3.16–3.36 s hit windows.
 * Visual calibration on the live rig is mandatory before gameplay admission. */
final class MerlinIgnisPreviewMotion {
    static final float BREAK_SECONDS = 3.0F;
    static final float VICTIM_SECONDS = 5.0F;

    static AnimationClip neutralize() {
        return clip(new float[]{0F, .20F, .46F, 2.60F, BREAK_SECONDS},
                new float[]{0F, 17F, 29F, 29F, 0F});
    }

    static AnimationClip victim() {
        return clip(new float[]{0F, .70F, .93F, 1.15F, 3.10F, 3.36F, 3.70F, VICTIM_SECONDS},
                new float[]{29F, 29F, 40F, 27F, 29F, 45F, 33F, 0F});
    }

    private static AnimationClip clip(float[] times, float[] bend) {
        AnimationClip clip = new AnimationClip();
        for (String joint : MerlinIgnisRig.joints()) {
            Keyframe[] frames = new Keyframe[times.length];
            for (int i = 0; i < times.length; i++) {
                float weight = bend[i];
                float x = 0F, z = 0F;
                switch (joint) {
                    case "body" -> x = weight * .45F;
                    case "chest" -> x = weight * .55F;
                    case "head" -> x = -weight * .35F;
                    case "shoulder_R" -> z = weight * -.16F;
                    case "shoulder_L" -> z = weight * .16F;
                    case "arm_up_R" -> { x = -weight * .30F; z = weight * -.35F; }
                    case "arm_up_L" -> { x = -weight * .20F; z = weight * .30F; }
                    case "arm_down_R" -> x = weight * .48F;
                    case "arm_down_L" -> x = weight * .32F;
                    default -> { /* Root, hands, attached sword/shield: identity in local space. */ }
                }
                float radians = (float) (Math.PI / 180.0);
                frames[i] = new Keyframe(times[i], JointTransform.rotation(
                        new Quaternionf().rotationXYZ(x * radians, 0F, z * radians)));
            }
            clip.addJointTransform(joint, new TransformSheet(frames));
        }
        clip.setClipTime(times[times.length - 1]);
        clip.bakeKeyframes();
        return clip;
    }
    private MerlinIgnisPreviewMotion() {}
}
