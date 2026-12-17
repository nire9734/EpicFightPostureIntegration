package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;

/** A source layer receives an independent root frame, never the caller's deque. */
public final class IsolatedLayerPose {
    public static PoseStack copyOf(PoseStack source) {
        PoseStack copy = new PoseStack();
        PoseStackVersionBridge.copyFrame(source.last(), copy.last());
        return copy;
    }

    private IsolatedLayerPose() {}
}
