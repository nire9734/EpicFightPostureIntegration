package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationCandidateIndex.Status.*;

class AnimationCandidateIndexTest {
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y) {
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,0f,1f));
    }
    private static SkeletonProfile shape(float limb,boolean extra) {
        List<SkeletonProfile.Bone> list=new ArrayList<>(List.of(bone(0,"root",null,0,0),
                bone(1,"torso","root",0,1),bone(2,"armL","torso",-limb,0),bone(3,"armR","torso",limb,0)));
        if(extra)list.add(bone(4,"head","torso",0,1));
        return SkeletonProfile.of(list);
    }
    private static void asset(AnimationAssetRegistry inventory,String id,SkeletonProfile profile) {
        assertTrue(inventory.addAsset(new Asset(id,profile.fingerprint(),"fixture"),profile));
    }
    private static Source source(String entity,String patch,SkeletonProfile profile) {
        return new Source(entity,patch,profile.fingerprint());
    }
    private static Pair pair(String id,Action action,String attacker,String victim) {
        return new Pair(id,action,attacker,victim,1,.2,0,45,80);
    }
    private static ClipRequirements facts(Asset ignored) {
        return ClipRequirements.available(Set.of("root","torso","armL","armR"),4);
    }

    @Test void independentlySelectMixedReferenceAssetsAcrossMods() {
        var human=shape(1,false);var longArms=shape(2,true);
        var registry=new AnimationAssetRegistry(5);
        asset(registry,"mod_b:long_guard",longArms);
        asset(registry,"ef:human_guard",human);
        asset(registry,"ce:attacker",human);
        asset(registry,"ce:executed",human);
        asset(registry,"addon:rear",longArms);
        assertTrue(registry.addGuardBreak("mod_b:long_guard",Evidence.PATCH_OBSERVED,
                source("mod_a:mob1","mod_b.Patch",longArms)));
        assertTrue(registry.addGuardBreak("ef:human_guard",Evidence.EF_DECLARED,null));
        assertTrue(registry.addPair(pair("ce:normal",Action.EXECUTION,"ce:attacker","ce:executed")));
        assertTrue(registry.addPair(pair("addon:rear",Action.ASSASSINATION,"ce:attacker","addon:rear")));
        var index=new AnimationCandidateIndex(registry.snapshot(),AnimationCandidateIndexTest::facts);
        var result=index.search(longArms,human,source("mod_c:mob2","mod_c.Patch",longArms));
        assertEquals("mod_b:long_guard",result.candidates(Action.GUARD_BREAK).get(0).victim().id());
        assertFalse(result.candidates(Action.GUARD_BREAK).get(0).nativeHint());
        var normal=result.candidates(Action.EXECUTION).get(0);
        assertEquals(RETARGET_REQUIRED,normal.status());
        assertEquals("ce:attacker",normal.attacker().id());
        assertEquals(4,normal.attackerClip().seconds(),1e-6);
        assertEquals(80,normal.registeredPair().ticks());
        assertEquals(45,normal.registeredPair().yaw(),1e-6);
        assertEquals(.2,normal.registeredPair().y(),1e-6);
        assertEquals(EXACT_BIND,result.candidates(Action.ASSASSINATION).get(0).status());
        assertTrue(result.allThreePreliminary());
        assertThrows(UnsupportedOperationException.class,()->result.byAction().clear());
    }

    @Test void guardObservationDoesNotCreateExecutionOrAssassinationAndNativeHintWinsExactTie() {
        var shape=shape(1,false);var registry=new AnimationAssetRegistry(1);
        for(String id:List.of("a:guard","z:native","b:unknown"))asset(registry,id,shape);
        var identity=source("mod_a:mob1","mod_b.Patch",shape);
        registry.addGuardBreak("z:native",Evidence.PATCH_OBSERVED,identity);
        registry.addGuardBreak("a:guard",Evidence.EF_DECLARED,null);
        var index=new AnimationCandidateIndex(registry.snapshot(),AnimationCandidateIndexTest::facts);
        var result=index.search(shape,shape,identity);
        assertEquals("z:native",result.candidates(Action.GUARD_BREAK).get(0).victim().id());
        assertTrue(result.candidates(Action.GUARD_BREAK).get(0).nativeHint());
        assertEquals(2,result.candidates(Action.GUARD_BREAK).size());
        assertTrue(result.candidates(Action.EXECUTION).isEmpty());
        assertTrue(result.candidates(Action.ASSASSINATION).isEmpty());
        assertFalse(result.allThreePreliminary());
    }

    @Test void pairNeedsVerifiedAttackerAndBothClipTrackSets() {
        var human=shape(1,false);var target=shape(2,true);
        var registry=new AnimationAssetRegistry(2);
        asset(registry,"ce:attack",human);asset(registry,"ce:victim",human);
        registry.addPair(pair("ce:normal",Action.EXECUTION,"ce:attack","ce:victim"));
        var snap=registry.snapshot();
        var index=new AnimationCandidateIndex(snap,AnimationCandidateIndexTest::facts);
        assertEquals(ATTACKER_UNVERIFIED,index.search(target,null,null).byAction().get(Action.EXECUTION).get(0).status());
        assertEquals(ATTACKER_UNVERIFIED,index.search(target,target,null).byAction().get(Action.EXECUTION).get(0).status());
        var noAttackerClip=new AnimationCandidateIndex(snap,a->a.id().equals("ce:attack")
                ?ClipRequirements.unavailable("missing"):facts(a));
        assertEquals(CLIP_UNAVAILABLE,noAttackerClip.search(target,human,null).byAction().get(Action.EXECUTION).get(0).status());
        var unknownJoint=new AnimationCandidateIndex(snap,a->ClipRequirements.available(Set.of("missing_joint"),4));
        assertEquals(MISSING_TRACKS,unknownJoint.search(target,human,null).byAction().get(Action.EXECUTION).get(0).status());
        assertTrue(unknownJoint.search(target,human,null).candidates(Action.EXECUTION).isEmpty());
    }

    @Test void dynamicPairsRemainObservationsAndDoNotConflateActionRoles() {
        var human=shape(1,false);var registry=new AnimationAssetRegistry(4);
        asset(registry,"mod_b:attack",human);asset(registry,"mod_b:victim",human);
        var p=new ObservedPair(Action.ASSASSINATION,"mod_b:attack","mod_b:victim",1,0,0,0,80,
                source("minecraft:player","player.Patch",human),source("mod_a:mob1","mod_b.Patch",human));
        var before=registry.snapshot();
        assertTrue(registry.addObservedPair(p));
        long revision=registry.revision();
        assertTrue(registry.addObservedPair(p));
        assertEquals(revision,registry.revision());
        assertTrue(before.observedPairs().isEmpty());
        var result=new AnimationCandidateIndex(registry.snapshot(),AnimationCandidateIndexTest::facts)
                .search(human,human,source("mod_c:mob2","mod_c.Patch",human));
        assertTrue(result.byAction().get(Action.EXECUTION).isEmpty());
        var rear=result.byAction().get(Action.ASSASSINATION).get(0);
        assertEquals(OBSERVATION_ONLY,rear.status());
        assertNull(rear.registeredPair());
        assertEquals("mod_a:mob1",rear.observedPair().victimSource().entityId());
        assertTrue(result.candidates(Action.ASSASSINATION).isEmpty());
        assertFalse(result.allThreePreliminary());
    }

    @Test void clipReadingIsLazyDeduplicatedAndDistinctPairsArePreserved() {
        var shape=shape(1,false);var registry=new AnimationAssetRegistry(3);
        for(String id:List.of("ce:attack","ce:victim","unused:clip"))asset(registry,id,shape);
        assertTrue(registry.addPair(pair("ce:one",Action.EXECUTION,"ce:attack","ce:victim")));
        assertTrue(registry.addPair(new Pair("ce:two",Action.EXECUTION,"ce:attack","ce:victim",2,0,0,0,60)));
        assertFalse(registry.addPair(new Pair("ce:one",Action.EXECUTION,"ce:attack","ce:victim",3,0,0,0,60)));
        assertTrue(registry.addPair(pair("ce:rear",Action.ASSASSINATION,"ce:attack","ce:victim")));
        Map<String,Integer> calls=new HashMap<>();
        var index=new AnimationCandidateIndex(registry.snapshot(),a->{calls.merge(a.id(),1,Integer::sum);return facts(a);});
        assertTrue(calls.isEmpty());
        var result=index.search(shape,shape,null);
        assertEquals(2,result.candidates(Action.EXECUTION).size());
        assertEquals(1,result.candidates(Action.ASSASSINATION).size());
        assertEquals(result,index.search(shape,shape,null));
        assertEquals(Map.of("ce:attack",1,"ce:victim",1),calls);
    }

    @Test void anObservedNativeBindingIsOnlyAHintForAnIdenticalRegisteredPair() {
        var shape=shape(1,false);var registry=new AnimationAssetRegistry(7);
        asset(registry,"ce:attack",shape);asset(registry,"ce:victim",shape);
        var nativeSource=source("mod_a:mob1","mod_b.Patch",shape);
        registry.addPair(new Pair("ce:a_other",Action.EXECUTION,"ce:attack","ce:victim",2,0,0,0,80));
        registry.addPair(new Pair("ce:z_native",Action.EXECUTION,"ce:attack","ce:victim",1,0,0,0,80));
        registry.addObservedPair(new ObservedPair(Action.EXECUTION,"ce:attack","ce:victim",1,0,0,0,80,
                source("minecraft:player","player.Patch",shape),nativeSource));
        var index=new AnimationCandidateIndex(registry.snapshot(),AnimationCandidateIndexTest::facts);
        var result=index.search(shape,shape,nativeSource);
        assertEquals("ce:z_native",result.candidates(Action.EXECUTION).get(0).registeredPair().typeId());
        assertTrue(result.candidates(Action.EXECUTION).get(0).nativeHint());
        assertEquals(2,result.candidates(Action.EXECUTION).size());
        assertEquals("ce:a_other",index.search(shape,shape,source("mod_c:mob2","mod_c.Patch",shape))
                .candidates(Action.EXECUTION).get(0).registeredPair().typeId());
    }

    @Test void missingSourceJointRemainsDeferredEvenWhenClipHasFewerTracks() {
        var a=shape(1,true);var b=shape(1,false);
        var registry=new AnimationAssetRegistry(1);asset(registry,"mod_b:guard",a);
        registry.addGuardBreak("mod_b:guard",Evidence.EF_DECLARED,null);
        var result=new AnimationCandidateIndex(registry.snapshot(),AnimationCandidateIndexTest::facts).search(b,null,null);
        assertTrue(result.candidates(Action.GUARD_BREAK).isEmpty());
        assertEquals(SkeletonMatcher.Status.MISSING_SOURCE_JOINTS,result.skeletonAssessments().get(0).status());
    }
}
