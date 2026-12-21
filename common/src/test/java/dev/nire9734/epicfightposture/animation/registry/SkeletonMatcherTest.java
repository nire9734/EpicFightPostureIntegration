package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonMatcher.Status.*;

class SkeletonMatcherTest {
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y,float z) {
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,z,1f));
    }
    private static SkeletonProfile rig(float body,float arm,float leg,boolean extra) {
        List<SkeletonProfile.Bone> bones=new ArrayList<>(List.of(
                bone(0,"root",null,0,0,0), bone(1,"chest","root",0,body,0),
                bone(2,"left_arm","chest",-arm,0,0),bone(3,"right_arm","chest",arm,0,0),
                bone(4,"left_leg","root",-.3f*body,-leg,0),bone(5,"right_leg","root",.3f*body,-leg,0)));
        if(extra)bones.add(bone(6,"head_top","chest",0,.2f*body,0));
        return SkeletonProfile.of(bones);
    }
    private static SkeletonMatcher.Match compare(SkeletonProfile a,SkeletonProfile b) {
        return SkeletonMatcher.compare(SkeletonFeatures.of(a),SkeletonFeatures.of(b));
    }

    @Test void uniformScaleAndRelativeProportionsAreSeparate() {
        var human=rig(1,1,1,false);
        var scaled=compare(human,rig(2,2,2,false));
        assertEquals(FULL_TOPOLOGY,scaled.status());
        assertEquals(2,scaled.scaleEstimate(),1e-6);
        assertEquals(1,scaled.proportionScore(),1e-6);
        assertEquals(1,scaled.layoutScore(),1e-6);
        var elongated=compare(human,rig(1,2,2,false));
        assertTrue(elongated.proportionScore()<scaled.proportionScore());
        assertTrue(elongated.maxRelativeSegmentStretch()>1.25);
        assertTrue(elongated.layoutScore()<scaled.layoutScore());
        assertEquals(EXACT_BIND,compare(human,human).status());
    }

    @Test void extraTargetBranchesAreDirectionalAndNotMissingSourceApproval() {
        var a=rig(1,1,1,false);var b=rig(1,2,2,true);
        var forward=compare(a,b);
        assertEquals(EXTRA_TARGET_JOINTS,forward.status());
        assertTrue(forward.fullSourceMapping());
        assertEquals(1,forward.unmatchedTarget());
        assertEquals(6,forward.correspondence().size());
        var backward=compare(b,a);
        assertEquals(MISSING_SOURCE_JOINTS,backward.status());
        assertEquals(1,backward.unmatchedSource());
        assertFalse(backward.fullSourceMapping());
    }

    @Test void cannotMatchByJointCountOrArbitrarySymmetricOrder() {
        var human=rig(1,1,1,false);
        var chain=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),
                bone(1,"a","root",0,1,0),bone(2,"b","a",0,1,0),bone(3,"c","b",0,1,0),
                bone(4,"d","c",0,1,0),bone(5,"e","d",0,1,0)));
        assertEquals(STRUCTURE_MISMATCH,compare(human,chain).status());
        var a=SkeletonProfile.of(List.of(bone(0,"r",null,0,0,0),bone(1,"l","r",-1,0,0),bone(2,"q","r",1,0,0)));
        var b=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"x","root",-1,0,0),bone(2,"y","root",1,0,0)));
        assertEquals(AMBIGUOUS_MAPPING,compare(a,b).status());
        assertFalse(compare(a,b).fullSourceMapping());
    }

    @Test void uniquelyShapedRenamedBranchesAndJointIdsAreIndependentOfEntity() {
        var a=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"wing","root",1,0,0),
                bone(2,"tail","root",0,0,1),bone(3,"tip","tail",0,0,1)));
        var b=SkeletonProfile.of(List.of(bone(3,"origin",null,0,0,0),bone(2,"fin","origin",2,0,0),
                bone(1,"chain","origin",0,0,2),bone(0,"end","chain",0,0,2)));
        var match=compare(a,b);
        assertEquals(FULL_TOPOLOGY,match.status());
        assertEquals("fin",match.correspondence().get("wing"));
        assertEquals("end",match.correspondence().get("tip"));
        assertEquals(1,match.proportionScore(),1e-6);
        assertNotEquals(a.fingerprint(),b.fingerprint());
        assertEquals(SkeletonFeatures.of(a).topology(),SkeletonFeatures.of(b).topology());
    }

    @Test void spiderAndDragonTopologiesDoNotRequireHumanoidNames() {
        List<SkeletonProfile.Bone> spider=new ArrayList<>(),dragon=new ArrayList<>();
        spider.add(bone(0,"body",null,0,0,0)); dragon.add(bone(0,"body",null,0,0,0));
        for(int i=1;i<=8;i++)spider.add(bone(i,"leg"+i,"body",i,0,1));
        dragon.add(bone(1,"neck","body",0,1,0));dragon.add(bone(2,"head","neck",0,1,0));
        dragon.add(bone(3,"tail","body",0,0,1));dragon.add(bone(4,"tail2","tail",0,0,1));
        dragon.add(bone(5,"wingL","body",-1,0,0));dragon.add(bone(6,"wingR","body",1,0,0));
        dragon.add(bone(7,"footL","body",-1,-1,0));dragon.add(bone(8,"footR","body",1,-1,0));
        var s=SkeletonProfile.of(spider);var d=SkeletonProfile.of(dragon);
        assertEquals(EXACT_BIND,compare(s,s).status());
        assertEquals(EXACT_BIND,compare(d,d).status());
        assertEquals(STRUCTURE_MISMATCH,compare(s,d).status());
    }

    @Test void invalidGeometryAndMirrorsAreNotSilentlyAcceptedAsExact() {
        var a=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),bone(1,"child","root",1,0,0)));
        var invalid=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),
                new SkeletonProfile.Bone(1,"child","root",List.of(0f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,1f,0f,0f,1f))));
        assertEquals(INVALID_GEOMETRY,compare(invalid,invalid).status());
        var mirror=SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0),
                new SkeletonProfile.Bone(1,"child","root",List.of(-1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,1f,0f,0f,1f))));
        var match=compare(a,mirror);
        assertTrue(match.handednessMismatch());
        assertTrue(match.geometryReviewRequired());
        assertEquals(INSUFFICIENT_DIMENSIONS,compare(SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0))),
                SkeletonProfile.of(List.of(bone(0,"root",null,0,0,0)))).status());
    }

    @Test void indexDeduplicatesAssetsAndIgnoresTargetOnlySkeletons() {
        var a=rig(1,1,1,false);var b=rig(1,2,2,true);var c=rig(1,3,3,false);
        var registry=new AnimationAssetRegistry(42);
        registry.addAsset(new AnimationAssetRegistry.Asset("mod_b:one",a.fingerprint(),"fixture"),a);
        registry.addAsset(new AnimationAssetRegistry.Asset("mod_b:two",a.fingerprint(),"fixture"),a);
        registry.addAsset(new AnimationAssetRegistry.Asset("mod_d:three",b.fingerprint(),"fixture"),b);
        registry.addSkeleton(c);
        var index=new SkeletonMatchIndex(registry.snapshot());var result=index.search(c);
        assertEquals(42,result.inventoryGeneration());
        assertEquals(2,result.indexedSkeletons());
        assertEquals(1,result.candidates().size());
        assertEquals(a.fingerprint(),result.candidates().get(0).source());
        assertFalse(result.assessments().stream().anyMatch(m->m.source().equals(c.fingerprint())));
        assertEquals(a.fingerprint(),index.search(a).candidates().get(0).source());
        assertEquals(result,index.search(c));
    }

    @Test void worldDimensionsRespectParentRotationAndScaleAndRootTranslationIsIgnored() {
        var root=new SkeletonProfile.Bone(0,"root",null,List.of(0f,2f,0f,0f,-2f,0f,0f,0f,0f,0f,2f,0f,100f,200f,300f,1f));
        var rotated=SkeletonProfile.of(List.of(root,bone(1,"child","root",1,0,0)));
        var features=SkeletonFeatures.of(rotated);
        assertEquals(2,features.extent(),1e-6);
        assertEquals(0,features.node("child").position().x(),1e-6);
        assertEquals(2,features.node("child").position().y(),1e-6);
        assertTrue(features.geometryValid());
    }
}
