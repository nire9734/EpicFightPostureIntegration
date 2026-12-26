package dev.nire9734.epicfightposture.compat.humanoid.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ModelPartRootScaleTest {
    @Test void correctsOnlyTheUnbakedRatio() {
        assertEquals(1.25F, ModelPartRootScale.ratio(1F, 1.25F, 1.25F, 1.25F));
        assertEquals(1F, ModelPartRootScale.ratio(1.25F, 1.25F, 1.25F, 1.25F));
        assertEquals(.8F, ModelPartRootScale.ratio(1.25F, 1F, 1F, 1F));
    }

    @Test void rejectsUnknownNonUniformOrOutOfRangeScales() {
        assertEquals(1F, ModelPartRootScale.ratio(1F, 1.25F, 1F, 1.25F));
        assertEquals(1F, ModelPartRootScale.ratio(Float.NaN, 1.25F, 1.25F, 1.25F));
        assertEquals(1F, ModelPartRootScale.ratio(1F, 0F, 0F, 0F));
        assertEquals(1F, ModelPartRootScale.ratio(1F, Float.POSITIVE_INFINITY, 1F, 1F));
        assertEquals(1F, ModelPartRootScale.ratio(.25F, 4F, 4F, 4F));
    }

    @Test void limitsCorrectionToFeetOriginAndCapturesBakeScale() {
        ModelPart root = new ModelPart(List.of(), Map.of());
        root.setInitialPose(PartPose.offset(0F, 24F, 0F));
        root.xScale = root.yScale = root.zScale = 1.25F;
        var captured = ModelPartRootScale.capture(root);
        assertTrue(captured.supported());
        assertEquals(1.25F, captured.bakedScale());
        root.xScale = root.yScale = root.zScale = 1F;
        assertEquals(1.25F, captured.bakedScale());
        root.setInitialPose(PartPose.offset(0F, 12F, 0F));
        assertFalse(ModelPartRootScale.capture(root).supported());
    }
}
