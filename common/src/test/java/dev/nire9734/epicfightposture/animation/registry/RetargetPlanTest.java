package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.RetargetPlan.BuildStatus.*;
import static dev.nire9734.epicfightposture.animation.registry.RetargetPlan.TranslationStatus.*;

class RetargetPlanTest {
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y,float z) {
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,z,1f));
    }
    private static SkeletonProfile rig(float torso,float arm,float leg,boolean helper,boolean extra) {
        var bones=new ArrayList<>(List.of(bone(0,"root",null,0,0,0),bone(1,"torso","root",0,torso,0),
                bone(2,"arm","torso",arm,0,0),bone(3,"leg","root",0,-leg,0)));
        if(helper)bones.add(bone(bones.size(),"helper","torso",0,0,0));
        if(extra)bones.add(bone(bones.size(),"tail","root",0,0,1));
        return SkeletonProfile.of(bones);
    }
    private static RetargetPlan plan(SkeletonProfile source,SkeletonProfile target) {
        var result=RetargetPlan.prepare(source,target);
        assertTrue(result.ready(),result.reason());
        return result.plan();
    }
    @Test void differentBodyPartsReceiveDifferentScaleAndPreserveBindPose() {
        var source=rig(1,1,1,false,false);var target=rig(1,3,2,false,true);
        var original=source.bones();var targetBefore=target.bones();
        var p=plan(source,target);
        assertEquals(1,p.bindings().get("torso").lengthRatio(),1e-6);
        assertEquals(3,p.bindings().get("arm").lengthRatio(),1e-6);
        assertEquals(2,p.bindings().get("leg").lengthRatio(),1e-6);
        assertEquals(2,p.rootScaleHint(),1e-6);
        assertEquals(Set.of("tail"),p.extraTargetJoints());
        var input=new SkeletonVec3(.1f,.2f,0);
        var arm=p.compensateTranslation("arm",input);
        var leg=p.compensateTranslation("leg",input);
        assertEquals(APPLIED,arm.status());
        assertEquals(.3,arm.delta().x(),1e-6);
        assertEquals(.6,arm.delta().y(),1e-6);
        assertEquals(.2,leg.delta().x(),1e-6);
        assertEquals(.4,leg.delta().y(),1e-6);
        assertEquals(SkeletonVec3.ZERO,p.compensateTranslation("arm",SkeletonVec3.ZERO).delta());
        assertEquals(original,source.bones());
        assertEquals(targetBefore,target.bones());
        assertThrows(UnsupportedOperationException.class,()->p.bindings().clear());
    }

    @Test void worldBasisCompensationAvoidsDoubleScalingWhenBindIsAlreadyScaled() {
        var source=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"child","root",1,0,0)));
        var targetRoot=new SkeletonProfile.Bone(0,"root",null,List.of(0f,2f,0f,0f,-2f,0f,0f,0f,0f,0f,2f,0f,100f,200f,300f,1f));
        var target=SkeletonProfile.of(List.of(targetRoot,bone(1,"child","root",1,0,0)));
        var p=plan(source,target);
        assertEquals(2,p.bindings().get("child").lengthRatio(),1e-6);
        var converted=p.compensateTranslation("child",new SkeletonVec3(.5f,0,0));
        assertEquals(APPLIED,converted.status());
        // Source model delta +X .5 -> scaled model +X 1 -> target local -Y .5.
        assertEquals(0,converted.delta().x(),1e-6);
        assertEquals(-.5,converted.delta().y(),1e-6);
        assertEquals(0,converted.delta().z(),1e-6);
    }

    @Test void rootAndColocatedHelperRemainDeferredAndUnknownTracksFail() {
        var p=plan(rig(1,1,1,true,false),rig(1,2,2,true,false));
        var d=new SkeletonVec3(1,0,0);
        assertEquals(ROOT_DEFERRED,p.compensateTranslation("root",d).status());
        assertNull(p.compensateTranslation("root",d).delta());
        assertEquals(HELPER_DEFERRED,p.compensateTranslation("helper",d).status());
        assertEquals(APPLIED,p.compensateTranslation("helper",SkeletonVec3.ZERO).status());
        assertEquals(UNKNOWN_JOINT,p.compensateTranslation("tail",d).status());
        assertEquals(UNKNOWN_JOINT,p.compensateTranslation(null,d).status());
        assertEquals(INVALID_DELTA,p.compensateTranslation("arm",new SkeletonVec3(Float.MAX_VALUE,0,0)).status());
        var tracks=p.checkTracks(Set.of("root","helper","arm"));
        assertTrue(tracks.complete());
        assertEquals(Set.of("root"),tracks.deferredRoot());
        assertEquals(Set.of("helper"),tracks.deferredHelpers());
        assertFalse(p.checkTracks(Set.of("arm","missing")).complete());
        assertEquals(Set.of("missing"),p.checkTracks(Set.of("arm","missing")).missing());
        assertFalse(p.checkTracks(Set.of()).complete());
    }

    @Test void missingSourceAndAmbiguousStructuralMappingAreRejected() {
        assertEquals(STRUCTURE_UNSUPPORTED,RetargetPlan.prepare(rig(1,1,1,false,true),rig(1,1,1,false,false)).status());
        var source=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"left","root",-1,0,0),bone(2,"right","root",1,0,0)));
        var target=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"a","root",-1,0,0),bone(2,"b","root",1,0,0)));
        assertEquals(STRUCTURE_UNSUPPORTED,RetargetPlan.prepare(source,target).status());
    }

    @Test void shearReflectionNonUniformAndCollapsedSegmentFailClosed() {
        var source=rig(1,1,1,false,false);
        for(var matrix:List.of(
                List.of(1f,0f,0f,0f,.2f,1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f),
                List.of(-1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f),
                List.of(2f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f))) {
            var bones=new ArrayList<>(source.bones());
            bones.removeIf(b->b.name().equals("root"));
            bones.add(new SkeletonProfile.Bone(0,"root",null,matrix));
            var target=SkeletonProfile.of(bones);
            assertEquals(GEOMETRY_UNSUPPORTED,RetargetPlan.prepare(target,target).status());
        }
        assertEquals(GEOMETRY_UNSUPPORTED,RetargetPlan.prepare(source,rig(1,0,1,false,false)).status());
        assertEquals(DIMENSIONS_UNSUPPORTED,RetargetPlan.prepare(source,rig(10,10,10,false,false)).status());
    }

    @Test void uniqueRenamedStructureKeepsExplicitSourceAndTargetIds() {
        var source=SkeletonProfile.of(List.of(bone(0,"r",null,0,0,0),bone(1,"arm","r",1,0,0),
                bone(2,"tip","arm",1,0,0)));
        var target=SkeletonProfile.of(List.of(bone(2,"root",null,0,0,0),bone(0,"limb","root",2,0,0),
                bone(1,"end","limb",2,0,0)));
        var p=plan(source,target);
        var binding=p.bindings().get("arm");
        assertEquals("limb",binding.targetJoint());
        assertEquals(1,binding.sourceId());
        assertEquals(0,binding.targetId());
        assertTrue(binding.semanticReviewRequired());
        assertEquals("limb",p.compensateTranslation("arm",new SkeletonVec3(0,.1f,0)).targetJoint());
    }

    @Test void candidateDiscoverySharesOnePlanAndRejectsExtremeDimensionDifferences() {
        var source=rig(1,1,1,false,false);var target=rig(1,2,2,false,false);
        var inventory=new AnimationAssetRegistry(1);
        for(var id:List.of("mod_b:a","mod_b:b")) {
            assertTrue(inventory.addAsset(new AnimationAssetRegistry.Asset(id,source.fingerprint(),"fixture"),source));
            assertTrue(inventory.addGuardBreak(id,AnimationAssetRegistry.Evidence.EF_DECLARED,null));
        }
        var index=new AnimationCandidateIndex(inventory.snapshot(),asset->ClipRequirements.available(Set.of("root","arm"),2));
        var result=index.search(target,null,null);
        var candidates=result.candidates(AnimationAssetRegistry.Action.GUARD_BREAK);
        assertEquals(2,candidates.size());
        assertSame(candidates.get(0).dimensionPlan(),candidates.get(1).dimensionPlan());
        assertEquals(Set.of("root"),candidates.get(0).dimensionTracks().deferredRoot());
        var reject=index.search(rig(10,10,10,false,false),null,null);
        assertTrue(reject.candidates(AnimationAssetRegistry.Action.GUARD_BREAK).isEmpty());
        assertEquals(AnimationCandidateIndex.Status.RETARGET_PLAN_DEFERRED,
                reject.byAction().get(AnimationAssetRegistry.Action.GUARD_BREAK).get(0).status());
        var exact=index.search(source,null,null);
        assertEquals(AnimationCandidateIndex.Status.EXACT_BIND,exact.candidates(AnimationAssetRegistry.Action.GUARD_BREAK).get(0).status());
        assertNull(exact.candidates(AnimationAssetRegistry.Action.GUARD_BREAK).get(0).dimensionPlan());
    }

    @Test void translationTrackPreservesKeyTimesAndNeverReturnsPartialTrack() {
        var p=plan(rig(1,1,1,true,false),rig(1,2,2,true,false));
        var keys=List.of(new RetargetPlan.TranslationKey(0,SkeletonVec3.ZERO),
                new RetargetPlan.TranslationKey(.25f,new SkeletonVec3(.1f,0,0)),
                new RetargetPlan.TranslationKey(.5f,new SkeletonVec3(.2f,0,0)));
        var result=p.compensateTrack("arm",keys);
        assertTrue(result.applied());
        assertEquals(keys.stream().map(RetargetPlan.TranslationKey::time).toList(),
                result.keys().stream().map(RetargetPlan.TranslationKey::time).toList());
        assertEquals(.4,result.keys().get(2).delta().x(),1e-6);
        assertEquals(.2,keys.get(2).delta().x(),1e-6);
        assertEquals(HELPER_DEFERRED,p.compensateTrack("helper",keys).status());
        assertTrue(p.compensateTrack("helper",keys).keys().isEmpty());
        assertEquals(ROOT_DEFERRED,p.compensateTrack("root",keys).status());
        assertTrue(p.compensateTrack("arm",List.of(keys.get(2),keys.get(1))).keys().isEmpty());
    }

    @Test void actualBipedToEndermanDimensionsUseDifferentSegmentRatios() throws Exception {
        var source=EpicFightSkeletonMatchTest.read("biped");var target=EpicFightSkeletonMatchTest.read("enderman");
        var p=plan(source,target);
        assertEquals(Set.of("Head_Top"),p.extraTargetJoints());
        var hand=p.bindings().get("Hand_R").lengthRatio();var thigh=p.bindings().get("Thigh_R").lengthRatio();
        assertTrue(hand>2.5, "actual hand segment");
        assertTrue(thigh>1 && thigh<1.3,"actual thigh segment");
        assertTrue(hand>thigh*2);
        assertEquals(APPLIED,p.compensateTranslation("Hand_R",new SkeletonVec3(.1f,0,0)).status());
        assertEquals(ROOT_DEFERRED,p.compensateTranslation("Root",new SkeletonVec3(0,.1f,0)).status());
    }
}
