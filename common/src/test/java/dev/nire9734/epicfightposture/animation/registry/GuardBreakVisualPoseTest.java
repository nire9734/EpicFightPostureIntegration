package dev.nire9734.epicfightposture.animation.registry;

import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuardBreakVisualPoseTest {
    @Test void pairedRuntimeRejectsOutOfBudgetSamplingWithoutChangingNativePose(){
        var s=GuardBreakVisualPlanTest.rig(1,1);
        var target=GuardBreakVisualPlanTest.rig(1.5f,.75f);
        var plan=GuardBreakVisualPlan.assessPaired(s,target,GuardBreakVisualPlanTest.clip(s,.1f)).plan().orElseThrow();
        var pose=new Pose();
        var root=JointTransform.fromPrimitives(1,2,3,0,0,0,1,1,1,1);
        var arm=JointTransform.fromPrimitives(.1f,0,0,0,0,0,1,1,1,1);
        var leg=JointTransform.fromPrimitives(.1f,0,0,0,0,0,1,1,1,1);
        pose.getJointTransformData().put("root",root);
        pose.getJointTransformData().put("arm",arm);
        pose.getJointTransformData().put("leg",leg);
        var result=ClientGuardBreakRetarget.apply(plan,1,pose);
        assertNotSame(pose,result);
        assertSame(root,result.getJointTransformData().get("root"));
        assertEquals(.1f,arm.translation().x,1e-6);
        pose.getJointTransformData().put("arm",JointTransform.fromPrimitives(.2f,0,0,0,0,0,1,1,1,1));
        assertSame(pose,ClientGuardBreakRetarget.apply(plan,1,pose));
    }
    @Test void actualPoseBoundaryPreservesNativeRootRotationScaleAndRejectsMissingTrack(){
        var source=GuardBreakVisualPlanTest.rig(1,1);
        var target=GuardBreakVisualPlanTest.rig(1.5f,.75f);
        var plan=GuardBreakVisualPlan.prepare(source,target,GuardBreakVisualPlanTest.clip(source,.1f)).orElseThrow();
        var pose=new Pose();
        var root=JointTransform.fromPrimitives(1,2,3,0,0,0,1,1,1,1);
        var arm=JointTransform.fromPrimitives(.1f,0,0,0,0,0,1,1,2,1);
        pose.getJointTransformData().put("root",root);
        pose.getJointTransformData().put("arm",arm);
        assertSame(pose,ClientGuardBreakRetarget.apply(plan,1,pose));
        pose.getJointTransformData().put("leg",JointTransform.fromPrimitives(.1f,0,0,0,0,0,1,1,1,1));
        var result=ClientGuardBreakRetarget.apply(plan,1,pose);
        assertNotSame(pose,result);
        assertSame(root,result.getJointTransformData().get("root"));
        var adjusted=result.getJointTransformData().get("arm");
        assertEquals(.15f,adjusted.translation().x,1e-6);
        assertEquals(.1f,arm.translation().x,1e-6);
        assertEquals(arm.rotation().w(),adjusted.rotation().w(),1e-6);
        assertEquals(arm.scale().y,adjusted.scale().y,1e-6);
        assertEquals(.075f,result.getJointTransformData().get("leg").translation().x,1e-6);
        assertSame(pose,ClientGuardBreakRetarget.apply(plan,0,pose));
    }
}
