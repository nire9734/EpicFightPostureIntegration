package dev.nire9734.epicfightposture.neoforge.compat.models;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nire9734.epicfightposture.compat.humanoid.client.IsolatedLayerPose;
import dev.nire9734.epicfightposture.compat.humanoid.client.PoseStackMatrixTransform;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeoForgePoseNormalTest {
    @Test void copiesTrustedAndUntrustedNormalState() {
        PoseStack parent = new PoseStack();
        assertTrue(IsolatedLayerPose.copyOf(parent).last().trustedNormals);
        parent.scale(2F, 3F, 4F);
        PoseStack layer = IsolatedLayerPose.copyOf(parent);
        assertFalse(parent.last().trustedNormals);
        assertEquals(parent.last().trustedNormals, layer.last().trustedNormals);
        Vector3f expected = parent.last().transformNormal(1, 0, 0, new Vector3f());
        Vector3f actual = layer.last().transformNormal(1, 0, 0, new Vector3f());
        assertEquals(expected, actual);
        assertEquals(1F, actual.length(), 1E-5F);
    }

    @Test void directNonUniformCompositionInvalidatesTrustedNormals() {
        PoseStack pose = new PoseStack();
        assertTrue(pose.last().trustedNormals);
        PoseStackMatrixTransform.multiplyPositionAndNormal(pose, new Matrix4f().scaling(2, 3, 4));
        assertFalse(pose.last().trustedNormals);
        assertEquals(1F, pose.last().transformNormal(1, 0, 0, new Vector3f()).length(), 1E-5F);
    }
}
