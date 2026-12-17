package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IsolatedLayerPoseTest {
    @Test void independentLayerCannotPopCallerFrame() {
        PoseStack parent = new PoseStack();
        parent.pushPose();
        parent.translate(1, 2, 3);
        parent.pushPose();
        parent.scale(2, 3, 4);
        PoseStack.Pose entry = parent.last();
        Matrix4f position = new Matrix4f(entry.pose());
        Matrix3f normal = new Matrix3f(entry.normal());
        PoseStack layer = IsolatedLayerPose.copyOf(parent);
        assertEquals(position, layer.last().pose());
        assertEquals(normal, layer.last().normal());
        assertNotSame(entry, layer.last());
        layer.popPose();
        assertSame(entry, parent.last());
        assertEquals(position, parent.last().pose());
        assertEquals(normal, parent.last().normal());
        parent.popPose();
        parent.popPose();
        assertTrue(parent.clear());
    }

    @Test void mutatedOrUnbalancedLayerDoesNotAffectFollowingLayer() {
        PoseStack parent = new PoseStack();
        parent.scale(2, 3, 4);
        var before = new Matrix4f(parent.last().pose());
        var normals = new Matrix3f(parent.last().normal());
        PoseStack bad = IsolatedLayerPose.copyOf(parent);
        assertThrows(IllegalStateException.class, () -> {
            bad.translate(99, 42, 7);
            bad.pushPose();
            bad.pushPose();
            bad.scale(1, 5, 1);
            throw new IllegalStateException("third-party layer");
        });
        PoseStack next = IsolatedLayerPose.copyOf(parent);
        assertEquals(before, next.last().pose());
        assertEquals(normals, next.last().normal());
        assertTrue(parent.clear());
    }

    @Test void directCompositionUsesInverseTransposeAndDoesNotChangeParent() {
        PoseStack parent = new PoseStack();
        PoseStack layer = IsolatedLayerPose.copyOf(parent);
        PoseStackMatrixTransform.multiplyPositionAndNormal(layer, new Matrix4f().scaling(2, 3, 4));
        assertEquals(.5F, layer.last().normal().m00(), 1E-6F);
        assertEquals(1F / 3, layer.last().normal().m11(), 1E-6F);
        assertEquals(.25F, layer.last().normal().m22(), 1E-6F);
        assertEquals(new Matrix3f(), parent.last().normal());
    }
}
