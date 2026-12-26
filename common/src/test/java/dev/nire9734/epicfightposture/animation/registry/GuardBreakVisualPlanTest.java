package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GuardBreakVisualPlanTest {
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y){
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,0f,1f));
    }
    static SkeletonProfile rig(float arm,float leg){
        return SkeletonProfile.of(List.of(bone(0,"root",null,0,0),bone(1,"arm","root",arm,0),
                bone(2,"leg","root",0,-leg),bone(3,"helper","root",0,0)));
    }
    private static List<PoseRetargeter.Key> keys(float x){
        return List.of(new PoseRetargeter.Key(0,new SkeletonVec3(x,0,0),SkeletonQuat.IDENTITY,new SkeletonVec3(1,1,1)));
    }
    static PoseRetargeter.Clip clip(SkeletonProfile source,float x){
        return new PoseRetargeter.Clip(source.fingerprint(),1,Map.of("root",keys(1),"helper",keys(1),"arm",keys(x),"leg",keys(.1f)));
    }
    @Test void pairedBudgetPreservesDirectionAndLimitsTotalLocalDelta(){
        var s=rig(1,1);var target=rig(1.5f,.75f);
        var guard=GuardBreakVisualPlan.prepare(s,target,clip(s,.1f)).orElseThrow();
        var pair=GuardBreakVisualPlan.assessPaired(s,target,clip(s,.1f)).plan().orElseThrow();
        assertTrue(pair.ratios().get("arm")>1&&pair.ratios().get("arm")<guard.ratios().get("arm"));
        assertTrue(pair.ratios().get("leg")<1&&pair.ratios().get("leg")>guard.ratios().get("leg"));
        double total=pair.ratios().values().stream().mapToDouble(r->Math.abs(r-1)*.1).sum();
        assertEquals(.05,total,1e-6);
        assertTrue(pair.allowedTotal(total));
        assertFalse(pair.allowedTotal(.051));
        assertTrue(guard.allowedTotal(.075));
        assertFalse(pair.ratios().containsKey("root"));
    }
    @Test void onlyMeasuredTranslationWithBoundedRatioIsSelected(){
        var source=rig(1,1);var target=rig(1.5f,.75f);var clip=clip(source,.1f);
        var plan=GuardBreakVisualPlan.prepare(source,target,clip).orElseThrow();
        assertEquals(Map.of("arm",1.5,"leg",.75),plan.ratios());
        assertFalse(plan.ratios().containsKey("root"));
        assertFalse(plan.ratios().containsKey("helper"));
        assertEquals(.1f,clip.tracks().get("arm").get(0).translation().x());
    }
    @Test void exactRigLargeCorrectionAndUnknownTracksRemainNative(){
        var s=rig(1,1);
        assertTrue(GuardBreakVisualPlan.prepare(s,s,clip(s,.1f)).isEmpty());
        assertTrue(GuardBreakVisualPlan.prepare(s,rig(3,1),clip(s,.1f)).isEmpty());
        assertTrue(GuardBreakVisualPlan.prepare(s,rig(2,1),clip(s,1)).isEmpty());
        assertTrue(GuardBreakVisualPlan.prepare(s,rig(1.5f,1),
                new PoseRetargeter.Clip(s.fingerprint(),1,Map.of("unknown",keys(.1f)))).isEmpty());
    }
    @Test void differentBindRootAndUnanimatedTargetExtraDoNotReject(){
        var s=rig(1,1);
        var bones=new ArrayList<>(rig(1.5f,.75f).bones());
        bones.removeIf(b->b.name().equals("root"));
        bones.add(bone(0,"root",null,0,1.1f));
        bones.add(bone(4,"extra","root",0,1));
        var assessment=GuardBreakVisualPlan.assess(s,SkeletonProfile.of(bones),clip(s,.1f));
        assertEquals("SAFE_TRANSLATION_SUBSET",assessment.reason());
        assertEquals(Map.of("arm",1.5,"leg",.75),assessment.plan().orElseThrow().ratios());
        assertEquals("ROOT_NATIVE",assessment.nativeTracks().get("root"));
        assertEquals("UNMEASURABLE_SEGMENT",assessment.nativeTracks().get("helper"));
    }
    @Test void unsafeDimensionOrMovementDoesNotDiscardOtherValidTracks(){
        var s=rig(1,1);
        var assessment=GuardBreakVisualPlan.assess(s,rig(3,.75f),clip(s,.1f));
        assertEquals(Map.of("leg",.75),assessment.plan().orElseThrow().ratios());
        assertTrue(assessment.nativeTracks().get("arm").startsWith("RATIO_LIMIT"));
        var excessive=GuardBreakVisualPlan.assess(s,rig(2,.75f),clip(s,1));
        assertEquals(Map.of("leg",.75),excessive.plan().orElseThrow().ratios());
        assertEquals("DELTA_LIMIT",excessive.nativeTracks().get("arm"));
    }
    @Test void rotationOnlyTracksAreNotReportedAsApplied(){
        var s=rig(1,1);
        var assessment=GuardBreakVisualPlan.assess(s,rig(1.5f,1),clip(s,0));
        assertTrue(assessment.plan().isEmpty());
        assertEquals("NO_SAFE_MOVING_TRACK",assessment.reason());
        assertEquals("NO_MEANINGFUL_TRANSLATION",assessment.nativeTracks().get("arm"));
    }
    @Test void axisDifferenceRejectedAndBoundaryWeightReturnsNative(){
        var s=rig(1,1);
        var bones=new ArrayList<>(rig(1.5f,1).bones());
        bones.removeIf(b->b.name().equals("arm"));
        bones.add(new SkeletonProfile.Bone(1,"arm","root",List.of(0f,1f,0f,0f,-1f,0f,0f,0f,0f,0f,1f,0f,1.5f,0f,0f,1f)));
        assertEquals("AXIS_MISMATCH:arm",GuardBreakVisualPlan.assess(s,SkeletonProfile.of(bones),clip(s,.1f)).reason());
        assertEquals(0,GuardBreakVisualPlan.weight(0,1),1e-9);
        assertEquals(0,GuardBreakVisualPlan.weight(1,1),1e-9);
        assertEquals(1,GuardBreakVisualPlan.weight(.5f,1),1e-9);
        assertTrue(GuardBreakVisualPlan.weight(.05f,1)>0&&GuardBreakVisualPlan.weight(.05f,1)<1);
        assertFalse(GuardBreakVisualPlan.allowedDelta(Float.NaN,0,0,2));
    }
}
