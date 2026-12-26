package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.SecondaryDeformationPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinningSubdivisionTest {
    @Test
    void rigidEdgesRemainSingleQuads() {
        HumanoidSkinWeightResolver.SkinWeights arm =
                HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.ARM_RIGHT);

        assertFalse(SkinningSubdivision.weightsDiffer(arm, arm));
        assertEquals(1, SkinningSubdivision.segmentCount(24.0F, false));
    }

    @Test
    void deformingOneBoneLimbEdgesSampleEverySourcePixel() {
        HumanoidSkinWeightResolver.SkinWeights arm =
                HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.ARM_RIGHT);
        HumanoidSkinWeightResolver.SkinWeights hand =
                HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.HAND_RIGHT);

        assertTrue(SkinningSubdivision.weightsDiffer(arm, hand));
        assertEquals(24, SkinningSubdivision.segmentCount(24.0F, true));
    }

    @Test
    void secondaryPolicyOnlySubdividesDeformableGeometry() {
        var arm = HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.ARM_RIGHT);
        var hand = HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.HAND_RIGHT);

        var rigid = SecondaryDeformationPolicy.classify(List.of(hand, hand, hand, hand)).orElseThrow();
        var deformable = SecondaryDeformationPolicy.classify(List.of(arm, arm, hand, hand)).orElseThrow();

        assertEquals(SecondaryDeformationPolicy.Mode.RIGID_ATTACHMENT, rigid.mode());
        assertEquals(1, SkinningSubdivision.segmentCount(12.0F,
                rigid.mode() == SecondaryDeformationPolicy.Mode.DEFORMABLE));

        assertEquals(SecondaryDeformationPolicy.Mode.DEFORMABLE, deformable.mode());
        assertEquals(12, SkinningSubdivision.segmentCount(12.0F,
                deformable.mode() == SecondaryDeformationPolicy.Mode.DEFORMABLE));
    }

    @Test
    void deeplingStyleMainLimbAndFinShareIntegerSampleBoundaries() {
        int limbSegments = SkinningSubdivision.segmentCount(24.0F, true);
        int finSegments = SkinningSubdivision.segmentCount(12.0F, true);

        // A Deepling-style main arm runs from -1 to 23 while its planar fin runs
        // from 1 to 13. One-pixel tessellation gives both surfaces identical
        // samples at every attachment position instead of only at unrelated ends.
        for (int y = 1; y <= 13; y++) {
            float limbSample = -1.0F + limbSegments * ((y + 1.0F) / 24.0F) / limbSegments * 24.0F;
            float finSample = 1.0F + finSegments * ((y - 1.0F) / 12.0F) / finSegments * 12.0F;
            assertEquals((float) y, limbSample, 1.0E-5F);
            assertEquals((float) y, finSample, 1.0E-5F);
        }
    }

    @Test
    void pathologicalLongEdgesAreCapped() {
        assertEquals(32, SkinningSubdivision.segmentCount(1000.0F, true));
    }
    @Test
    void bindSpaceGridAddsIntermediateBendVerticesAndKeepsUv(){
        var c=new SkinningSubdivision.Corner[]{
            new SkinningSubdivision.Corner(new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(0,0,0),0,0),
            new SkinningSubdivision.Corner(new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(.25f,0,0),1,0),
            new SkinningSubdivision.Corner(new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(.25f,1,0),1,1),
            new SkinningSubdivision.Corner(new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(0,1,0),0,1)};
        var grid=SkinningSubdivision.grid(c,p->HumanoidSkinWeightResolver.SkinWeights.rigid(
                p.y()<.5f?HumanoidSkinWeightResolver.ARM_RIGHT:HumanoidSkinWeightResolver.HAND_RIGHT));
        assertEquals(1,grid.uSegments());
        assertEquals(16,grid.vSegments());
        assertEquals(34,grid.vertices());
        var middle=SkinningSubdivision.sample(c,.5f,.5f);
        assertEquals(.125f,middle.position().x(),1e-6f);
        assertEquals(.5f,middle.position().y(),1e-6f);
        assertEquals(.5f,middle.u(),1e-6f);
        assertEquals(.5f,middle.v(),1e-6f);
        assertEquals(c[2],SkinningSubdivision.sample(c,1,1));
        var rigid=SkinningSubdivision.grid(c,p->HumanoidSkinWeightResolver.SkinWeights.rigid(0));
        assertEquals(4,rigid.vertices());
    }
}
