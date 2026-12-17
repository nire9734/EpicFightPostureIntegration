package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;

/** Minecraft 1.21.1 additionally tracks whether normal normalization can be skipped. */
final class PoseStackVersionBridge {
    static void copyFrame(PoseStack.Pose source, PoseStack.Pose target) {
        target.pose().set(source.pose());
        target.normal().set(source.normal());
        target.trustedNormals = source.trustedNormals;
    }

    static void normalMatrixChanged(PoseStack.Pose pose) {
        // Direct inverse-transpose composition may introduce non-unit normals.
        // Conservatively request normalization even for a unit transform.
        pose.trustedNormals = false;
    }

    private PoseStackVersionBridge() {}
}
