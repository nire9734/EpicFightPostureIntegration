package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;
import static dev.nire9734.epicfightposture.animation.registry.ContactCorrection.*;

class ContactCorrectionTest {
    private static SkeletonVec3 v(float x,float y,float z){return new SkeletonVec3(x,y,z);}
    private static PoseRetargeter.Key key(float t,SkeletonVec3 p){return new PoseRetargeter.Key(t,p,SkeletonQuat.IDENTITY,v(1,1,1));}
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y,float z){
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,z,1f));
    }
    private static SkeletonProfile rig(){return SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"limb","root",0,.2f,0)));}
    private static PoseRetargeter.Clip clip(SkeletonProfile rig,SkeletonVec3 a,SkeletonVec3 b){
        return new PoseRetargeter.Clip(rig.fingerprint(),1,Map.of("root",List.of(key(0,a),key(1,b))));
    }
    private static PoseRetargeter.Clip still(SkeletonProfile rig){return clip(rig,SkeletonVec3.ZERO,SkeletonVec3.ZERO);}
    private static Region region(String name,SkeletonVec3 position,String bone){
        return new Region(name,Evidence.MESH_SURFACE,List.of(new Point(name+"-p",position,Map.of(bone,1d))));
    }
    private static Surface surface(SkeletonProfile rig,Region... r){return new Surface(rig.fingerprint(),List.of(r));}
    private static Anchor anchor(String region){return new Anchor(region,region+"-p",region,region+"-p");}
    private static Options options(List<Window> w){return new Options(new Plane(v(0,1,0),0),40,.025,.08,.12,.1,w);}
    private static Options ground(){return options(List.of(new Window(0,1,Phase.GROUND_ALLOWED)));}
    private static Limits limits(double root,List<Hinge> hinges){return new Limits(root,5,5,.02,.025,.1,hinges);}
    private static ContactCorrection.Result run(SkeletonProfile rig,PoseRetargeter.Clip source,Surface ss,
            PoseRetargeter.Clip target,Surface ts,Options options,List<Anchor> anchors,Limits limits){
        return correct(rig,source,ss,rig,target,ts,options,anchors,limits);
    }
    @Test void rootCorrectionRemovesFloatingAndPenetrationWithoutMutatingClip(){
        var rig=rig();var source=still(rig);var s=surface(rig,region("sole",v(0,0,0),"limb"));
        for(float height:new float[]{.2f,-.15f}){
            var target=clip(rig,v(0,height,0),v(0,height,0));
            var result=run(rig,source,s,target,s,ground(),List.of(anchor("sole")),limits(.3,List.of()));
            assertTrue(result.previewReady(),result.reason());
            assertEquals(Outcome.CORRECTED,result.outcome());
            assertEquals(-height,result.curve().at(.5).rootOffset().y(),1e-6);
            assertTrue(result.after().segments().stream().allMatch(x->x.contact()==Contact.STATIONARY&&!x.penetrating()));
            assertEquals(height,target.tracks().get("root").get(0).translation().y(),1e-6);
            var converted = new PoseRetargeter.Result(PoseRetargeter.Status.PREVIEW_READY,target,Set.of(),"fixture");
            var preview = PreviewPoseClip.prepareCorrected(rig,converted,result);
            assertEquals(0,preview.sample(.5f).getJointTransformData().get("root").translation().y,1e-5);
            assertEquals(0,preview.sample(.5f).getJointTransformData().get("root").translation().y,1e-5);
            var wrong = new PoseRetargeter.Result(PoseRetargeter.Status.PREVIEW_READY,source,Set.of(),"fixture");
            assertThrows(IllegalArgumentException.class,()->PreviewPoseClip.prepareCorrected(rig,wrong,result));
            assertFalse(result.curve().matches(source));
            assertThrows(UnsupportedOperationException.class,()->result.curve().nodes().clear());
        }
    }
    @Test void fixedMaterialPointRetainsOriginalHorizontalPlacementButEliminatesSlide(){
        var rig=rig();var s=surface(rig,region("sole",v(0,0,0),"limb"));
        var source=still(rig);var target=clip(rig,v(3,0,2),v(3.3f,0,2));
        var result=run(rig,source,s,target,s,ground(),List.of(anchor("sole")),limits(.5,List.of()));
        assertTrue(result.previewReady(),result.reason());
        assertEquals(0,result.curve().at(0).rootOffset().x(),1e-6);
        assertEquals(-.3,result.curve().at(1).rootOffset().x(),1e-5);
        assertTrue(result.after().segments().stream().allMatch(x->x.contact()==Contact.STATIONARY));
        assertEquals(3,result.after().segments().get(0).contactStart().x(),1e-5);
        assertEquals(2,result.after().segments().get(0).contactStart().z(),1e-5);
    }
    @Test void blendIsZeroInFlightCarriedAndUnknownNotForcedOntoFloor(){
        var rig=rig();var s=surface(rig,region("sole",v(0,0,0),"limb"));
        var source=still(rig);var target=clip(rig,v(0,.2f,0),v(0,.2f,0));
        var o=options(List.of(new Window(0,.2,Phase.AIRBORNE),new Window(.3,.7,Phase.GROUND_ALLOWED),new Window(.8,1,Phase.CARRIED)));
        var result=run(rig,source,s,target,s,o,List.of(anchor("sole")),limits(.3,List.of()));
        assertTrue(result.previewReady(),result.reason());
        for(double time:new double[]{0,.1,.25,.3,.7,.75,.9,1})
            assertEquals(0,result.curve().at(time).rootOffset().y(),1e-6);
        assertEquals(-.2,result.curve().at(.5).rootOffset().y(),1e-5);
        assertTrue(result.after().segments().stream().filter(x->x.start()>=.4&&x.end()<=.6)
                .allMatch(x->x.contact()==Contact.STATIONARY));
        var unknown=run(rig,source,s,target,s,options(List.of()),List.of(anchor("sole")),limits(.3,List.of()));
        assertEquals(Outcome.NO_TRUSTED_SUPPORT,unknown.outcome());assertNull(unknown.curve());
    }
    @Test void independentHingeSolvesConflictingSupportsWithinDeclaredLimits(){
        var rig=rig();var source=still(rig);var target=still(rig);
        var sourceSurface=surface(rig,region("base",v(0,0,0),"root"),region("tip",v(1,0,0),"limb"));
        var targetSurface=surface(rig,region("base",v(0,0,0),"root"),region("tip",v(1,.2f,0),"limb"));
        var anchors=List.of(anchor("base"),anchor("tip"));
        var impossible=run(rig,source,sourceSurface,target,targetSurface,ground(),anchors,limits(.05,List.of()));
        assertEquals(Outcome.CONSTRAINT_CONFLICT,impossible.outcome());assertNull(impossible.curve());
        var corrected=run(rig,source,sourceSurface,target,targetSurface,ground(),anchors,
                limits(.05,List.of(new Hinge("limb",v(0,0,1),.3))));
        assertTrue(corrected.previewReady(),corrected.reason());
        double angle=corrected.curve().at(.5).angles().get("limb");
        assertTrue(angle<-.15&&angle>=-.3);
        var converted = new PoseRetargeter.Result(PoseRetargeter.Status.PREVIEW_READY,target,Set.of(),"fixture");
        var preview = PreviewPoseClip.prepareCorrected(rig,converted,corrected);
        var rotation = preview.sample(.5f).getJointTransformData().get("limb").rotation();
        assertEquals(-Math.sin(angle*.5),rotation.z(),1e-5);
        assertEquals(Math.cos(angle*.5),rotation.w(),1e-5);
        assertTrue(corrected.after().segments().stream().allMatch(x->x.contact()==Contact.STATIONARY&&!x.penetrating()));
        assertTrue(corrected.maxResidual()<=.02);
    }
    @Test void unrelatedGeometryPenetrationAndExcessiveSpeedRejectEntireOverlay(){
        var rig=rig();var source=still(rig);var s=surface(rig,region("sole",v(0,0,0),"limb"));
        var targetSurface=surface(rig,region("sole",v(0,.2f,0),"limb"),region("body",v(0,0,0),"root"));
        var bad=run(rig,source,s,source,targetSurface,ground(),List.of(anchor("sole")),limits(.3,List.of()));
        assertEquals(Outcome.POST_VALIDATION_FAILED,bad.outcome());assertNull(bad.curve());
        var target=clip(rig,v(0,.2f,0),v(0,.2f,0));
        var o=options(List.of(new Window(.2,.8,Phase.GROUND_ALLOWED)));
        var fast=run(rig,source,s,target,s,o,List.of(anchor("sole")),new Limits(.3,.1,5,.02,.025,.1,List.of()));
        assertEquals(Outcome.CONSTRAINT_CONFLICT,fast.outcome());assertNull(fast.curve());
    }
    @Test void eightLegSupportsUseSameRootSolutionWithoutHumanoidAssumptions(){
        List<SkeletonProfile.Bone> bones=new ArrayList<>();bones.add(bone(0,"root",null,0,0,0));
        List<Region> regions=new ArrayList<>();List<Anchor> anchors=new ArrayList<>();
        for(int i=0;i<8;i++){
            String name="limb"+i;float x=(float)Math.cos(i*Math.PI/4),z=(float)Math.sin(i*Math.PI/4);
            bones.add(bone(i+1,name,"root",x,0,z));regions.add(region(name,v(x,0,z),name));anchors.add(anchor(name));
        }
        var rig=SkeletonProfile.of(bones);var surface=new Surface(rig.fingerprint(),regions);
        var result=run(rig,still(rig),surface,clip(rig,v(0,.1f,0),v(0,.1f,0)),surface,ground(),anchors,limits(.2,List.of()));
        assertTrue(result.previewReady(),result.reason());assertEquals(8,result.trustedSpans());
        assertEquals(-.1,result.curve().at(.5).rootOffset().y(),1e-5);
        assertTrue(result.after().segments().stream().allMatch(s->s.contact()==Contact.STATIONARY));
    }
    @Test void supportTransfersFromFootToBackWithoutLockingAirborneFoot(){
        var rig=SkeletonProfile.of(List.of(bone(0,"root",null,0,1,0),bone(1,"leg","root",0,-1,0),bone(2,"body","root",0,1,0)));
        var surface=surface(rig,region("foot",v(0,0,0),"leg"),region("back",v(0,2,0),"body"));
        var q=new SkeletonQuat(0,0,1,0);var one=v(1,1,1);
        var a=new ArrayList<PoseRetargeter.Key>();var b=new ArrayList<PoseRetargeter.Key>();
        for(float time:new float[]{0,.25f,.75f,1}){
            var rotation=time<=.25?SkeletonQuat.IDENTITY:q;
            a.add(new PoseRetargeter.Key(time,SkeletonVec3.ZERO,rotation,one));
            b.add(new PoseRetargeter.Key(time,v(0,.1f,0),rotation,one));
        }
        var source=new PoseRetargeter.Clip(rig.fingerprint(),1,Map.of("root",a));
        var target=new PoseRetargeter.Clip(rig.fingerprint(),1,Map.of("root",b));
        var result=run(rig,source,surface,target,surface,ground(),List.of(anchor("foot"),anchor("back")),
                new Limits(.2,5,5,.02,.025,.075,List.of()));
        assertTrue(result.previewReady(),result.reason());
        assertEquals(-.1,result.curve().at(.1).rootOffset().y(),1e-5);
        assertEquals(0,result.curve().at(.5).rootOffset().y(),1e-5);
        assertEquals(-.1,result.curve().at(.9).rootOffset().y(),1e-5);
        assertEquals(2,result.trustedSpans());
    }
    @Test void midpointVerificationBudgetRejectsInsteadOfSkippingSurfaceChecks(){
        var rig=rig();var s=surface(rig,region("sole",v(0,0,0),"limb"));
        var source=new PoseRetargeter.Clip(rig.fingerprint(),20,Map.of("root",List.of(key(0,SkeletonVec3.ZERO),key(20,SkeletonVec3.ZERO))));
        var target=new PoseRetargeter.Clip(rig.fingerprint(),20,Map.of("root",List.of(key(0,v(0,.1f,0)),key(20,v(0,.1f,0)))));
        var o=new Options(new Plane(v(0,1,0),0),120,.025,.08,.12,.1,List.of(new Window(0,20,Phase.GROUND_ALLOWED)));
        var result=run(rig,source,s,target,s,o,List.of(anchor("sole")),limits(.2,List.of()));
        assertEquals(Outcome.BUDGET_EXCEEDED,result.outcome());assertNull(result.curve());
    }
    @Test void cumulativeSourceDriftAndProxyEvidenceFailClosed(){
        var rig=rig();var s=surface(rig,region("sole",v(0,0,0),"limb"));
        var slow=clip(rig,SkeletonVec3.ZERO,v(.09f,0,0));
        var drift=run(rig,slow,s,still(rig),s,ground(),List.of(anchor("sole")),limits(.3,List.of()));
        assertEquals(Outcome.NO_TRUSTED_SUPPORT,drift.outcome());assertNull(drift.curve());
        var proxy=surface(rig,new Region("sole",Evidence.JOINT_PROXY,s.regions().get(0).points()));
        var invalid=run(rig,still(rig),proxy,still(rig),s,ground(),List.of(anchor("sole")),limits(.3,List.of()));
        assertEquals(Outcome.INVALID_INPUT,invalid.outcome());assertNull(invalid.curve());
    }
}
