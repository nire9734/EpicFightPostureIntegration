package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;

/** Minecraft 1.20.1 has only position and normal matrices in a Pose. */
final class PoseStackVersionBridge {
    static void copyFrame(PoseStack.Pose source, PoseStack.Pose target) {
        target.pose().set(source.pose());
        target.normal().set(source.normal());
    }

    static void normalMatrixChanged(PoseStack.Pose pose) {
        // 1.20.1 has no separate trusted-normal flag.
    }

    private PoseStackVersionBridge() {}
}
