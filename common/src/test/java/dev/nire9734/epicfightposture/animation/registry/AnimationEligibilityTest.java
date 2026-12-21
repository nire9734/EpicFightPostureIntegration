package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationEligibility.*;

class AnimationEligibilityTest {
    static String hash(String s){return new AnimationEvidenceDigest().put(s).finish();}
    static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y){
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,0f,1f));
    }
    static SkeletonProfile shape(float size){
        return SkeletonProfile.of(List.of(bone(0,"root",null,0,0),bone(1,"torso","root",0,1),
                bone(2,"armL","torso",-size,0),bone(3,"armR","torso",size,0)));
    }
    static final SkeletonProfile HUMAN=shape(1),LONG=shape(2);
    static final Source TARGET=new Source("mod_c:mob2","mod_c.Patch",LONG.fingerprint()),
            EXECUTOR=new Source("minecraft:player","player.Patch",HUMAN.fingerprint());
    static final Context CONTEXT=new Context(TARGET,EXECUTOR,hash("target"),hash("player"),hash("providers"),Policy.REVIEWED_COMPLEMENT);
    static AnimationCandidateIndex.Search search(boolean complete){
        var r=new AnimationAssetRegistry(1);
        for(String id:List.of("mod_b:guard","mod_b:native","addon:rear"))r.addAsset(new Asset(id,LONG.fingerprint(),"fixture"),LONG);
        for(String id:List.of("ce:attack","ce:normal"))r.addAsset(new Asset(id,HUMAN.fingerprint(),"fixture"),HUMAN);
        r.addGuardBreak("mod_b:guard",Evidence.PATCH_OBSERVED,new Source("mod_a:mob1","mod_b.Patch",LONG.fingerprint()));
        r.addGuardBreak("mod_b:native",Evidence.PATCH_OBSERVED,TARGET);
        r.addPair(new Pair("ce:normal",Action.EXECUTION,"ce:attack","ce:normal",1,0,0,0,80));
        r.addPair(new Pair("addon:rear",Action.ASSASSINATION,"ce:attack","addon:rear",1,0,0,0,80));
        r.finishInventory(complete);
        return new AnimationCandidateIndex(r.snapshot(),a->ClipRequirements.available(Set.of("root","torso","armL","armR"),4)).search(LONG,HUMAN,TARGET);
    }
    static final AnimationCandidateIndex.Search SEARCH=search(true);
    static final Stamp STAMP=new Stamp(SEARCH.generation(),SEARCH.revision());
    static Proof proof(AnimationCandidateIndex.Candidate c,Mode mode,Set<Check> checks){
        return new Proof(mode,hash(c.victim().id()),c.attacker()==null?null:hash(c.attacker().id()),hash("review"),checks);
    }
    static Catalogue book(Context ctx,AnimationCandidateIndex.Search search,Set<Action> actions,boolean nativeGuard){
        Map<ProofKey,Proof> proofs=new HashMap<>();
        for(var action:actions)for(var c:search.candidates(action)){
            Mode mode=c.nativeHint()&&nativeGuard?Mode.NATIVE:c.status()==AnimationCandidateIndex.Status.RETARGET_REQUIRED?Mode.RETARGET:Mode.DIRECT;
            proofs.put(new ProofKey(ctx,Choice.of(c)),proof(c,mode,EnumSet.allOf(Check.class)));
        }
        return new Catalogue(1,proofs);
    }
    static Catalogue all(){return book(CONTEXT,SEARCH,EnumSet.allOf(Action.class),true);}
    static Result eval(Catalogue b){return evaluate(STAMP,CONTEXT,b,SEARCH,a->hash(a.id()));}
    @Test void mixedReferencesRequireAllThreeAndPreferNative(){
        var r=eval(all());assertTrue(r.eligible());
        assertEquals(Mode.NATIVE,r.actions().get(Action.GUARD_BREAK).selection().proof().mode());
        assertEquals(Mode.RETARGET,r.actions().get(Action.EXECUTION).selection().proof().mode());
        assertEquals("addon:rear",r.actions().get(Action.ASSASSINATION).selection().choice().victim().id());
    }
    @Test void preliminaryOrTwoActionsCannotEnable(){
        var r=eval(new Catalogue(1,Map.of()));assertTrue(!r.eligible());
        assertEquals(State.TRANSFORM_UNVERIFIED,r.actions().get(Action.EXECUTION).state());
        r=eval(book(CONTEXT,SEARCH,EnumSet.of(Action.GUARD_BREAK,Action.EXECUTION),true));
        assertTrue(!r.eligible());assertEquals(State.VERIFIED,r.actions().get(Action.EXECUTION).state());
    }
    @Test void exactAssetTransformNotPlaybackWithoutPairProof(){
        var map=new HashMap<>(all().proofs());
        var c=SEARCH.candidates(Action.EXECUTION).get(0);
        var checks=EnumSet.allOf(Check.class);checks.remove(Check.PAIR_CONTACT);
        map.put(new ProofKey(CONTEXT,Choice.of(c)),proof(c,Mode.RETARGET,checks));
        var r=eval(new Catalogue(2,map));assertTrue(!r.eligible());
        assertTrue(r.actions().get(Action.EXECUTION).transformVerified());
        assertEquals(State.PLAYBACK_UNVERIFIED,r.actions().get(Action.EXECUTION).state());
    }
    @Test void changedContentUnknownModelIncompleteAndStaleness(){
        var r=evaluate(STAMP,CONTEXT,all(),SEARCH,a->a.id().equals("ce:normal")?hash("changed"):hash(a.id()));
        assertTrue(!r.eligible());assertTrue(!r.actions().get(Action.EXECUTION).transformVerified());
        var unknown=new Context(TARGET,EXECUTOR,null,hash("player"),hash("providers"),Policy.MANAGED);
        assertEquals(Outcome.UNKNOWN_MODEL,evaluate(STAMP,unknown,all(),SEARCH,a->hash(a.id())).outcome());
        var incomplete=search(false);
        assertEquals(Outcome.INVENTORY_INCOMPLETE,evaluate(new Stamp(incomplete.generation(),incomplete.revision()),CONTEXT,
                book(CONTEXT,incomplete,EnumSet.allOf(Action.class),true),incomplete,a->hash(a.id())).outcome());
        assertEquals(Outcome.STALE,evaluate(new Stamp(2,0),CONTEXT,all(),SEARCH,a->hash(a.id())).outcome());
    }
    @Test void preservingNativeCannotBorrowUnreviewedReplacement(){
        var ctx=new Context(TARGET,EXECUTOR,hash("target"),hash("player"),hash("providers"),Policy.PRESERVE_NATIVE);
        var r=evaluate(STAMP,ctx,book(ctx,SEARCH,EnumSet.allOf(Action.class),true),SEARCH,a->hash(a.id()));
        assertTrue(!r.eligible());assertEquals(Mode.NATIVE,r.actions().get(Action.GUARD_BREAK).selection().proof().mode());
    }
    @Test void cachedModelOnlyAndInvalidatesCatalogueOrGeneration(){
        var cache=new AnimationEligibilityCache(2);var cat=all();var calls=new AtomicInteger();
        java.util.function.Supplier<AnimationCandidateIndex.Search> get=()->{calls.incrementAndGet();return SEARCH;};
        assertTrue(cache.get(STAMP,CONTEXT,cat,get,a->hash(a.id())).eligible());
        assertTrue(cache.get(STAMP,CONTEXT,cat,get,a->hash(a.id())).eligible());
        assertEquals(1,calls.get());assertEquals(1L,cache.stats().hits());
        var replacement=new Catalogue(1,Map.of());assertTrue(!cache.get(STAMP,CONTEXT,replacement,get,a->hash(a.id())).eligible());
        assertEquals(2,calls.get());
        var fresh=new Stamp(2,0);assertEquals(Outcome.STALE,cache.get(fresh,CONTEXT,replacement,get,a->hash(a.id())).outcome());
        assertEquals(Outcome.STALE,cache.get(STAMP,CONTEXT,cat,get,a->hash(a.id())).outcome());
    }
    @Test void unavailableDigestRetriedAndLruBounded(){
        var cache=new AnimationEligibilityCache(1);var cat=all();
        assertEquals(Outcome.EVIDENCE_UNAVAILABLE,cache.get(STAMP,CONTEXT,cat,()->SEARCH,a->null).outcome());
        assertTrue(cache.get(STAMP,CONTEXT,cat,()->SEARCH,a->hash(a.id())).eligible());
        var ctx=new Context(TARGET,EXECUTOR,hash("different mesh"),hash("player"),hash("providers"),Policy.MANAGED);
        assertTrue(!cache.get(STAMP,ctx,cat,()->SEARCH,a->hash(a.id())).eligible());
        assertEquals(1,cache.stats().size());assertEquals(1L,cache.stats().evictions());
    }
    @Test void stableWireAndLocalMismatchRemoves(){
        var stream=new AnimationEligibilitySync.Stream(UUID.randomUUID(),1,STAMP,1);
        var m=AnimationEligibilitySync.fromResult(stream,1,eval(all()));
        var encoded=AnimationEligibilitySync.encode(m);
        assertEquals(m,AnimationEligibilitySync.decode(encoded).orElseThrow());
        assertTrue(AnimationEligibilitySync.decode(Arrays.copyOf(encoded,encoded.length-1)).isEmpty());
        var mirror=new AnimationEligibilitySync.Mirror(stream.connection());
        assertTrue(mirror.begin(stream));assertTrue(mirror.apply(m,(ctx,ref)->true));
        assertTrue(mirror.get(CONTEXT).isPresent());
        var next=AnimationEligibilitySync.fromResult(stream,2,eval(all()));
        assertTrue(!mirror.apply(next,(ctx,ref)->false));assertTrue(mirror.get(CONTEXT).isEmpty());
        assertTrue(!mirror.apply(m,(ctx,ref)->true));
    }
    @Test void streamGapClearsAndRequiresNewEpoch(){
        var stream=new AnimationEligibilitySync.Stream(UUID.randomUUID(),1,STAMP,1);
        var mirror=new AnimationEligibilitySync.Mirror(stream.connection());assertTrue(mirror.begin(stream));
        assertTrue(mirror.apply(AnimationEligibilitySync.fromResult(stream,1,eval(all())),(ctx,ref)->true));
        assertTrue(!mirror.apply(AnimationEligibilitySync.fromResult(stream,3,eval(all())),(ctx,ref)->true));
        assertTrue(mirror.needsResync());assertTrue(mirror.get(CONTEXT).isEmpty());
        assertTrue(!mirror.begin(stream));
        var next=new AnimationEligibilitySync.Stream(stream.connection(),2,STAMP,1);
        assertTrue(mirror.begin(next));assertTrue(mirror.apply(AnimationEligibilitySync.fromResult(next,1,eval(all())),(ctx,ref)->true));
        assertTrue(mirror.apply(AnimationEligibilitySync.fromResult(next,2,eval(new Catalogue(1,Map.of()))),(ctx,ref)->true));
        assertTrue(mirror.get(CONTEXT).isEmpty());
    }
    @Test void plainClipDigestChangesWithMotionNotMapOrder(){
        var key=new PoseRetargeter.Key(0,new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(0,0,0),
                dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat.IDENTITY,
                new dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3(1,1,1));
        var a=new PoseRetargeter.Clip(HUMAN.fingerprint(),1,Map.of("root",List.of(key),"torso",List.of(key)));
        var b=new PoseRetargeter.Clip(HUMAN.fingerprint(),2,Map.of("torso",List.of(key),"root",List.of(key)));
        assertTrue(!AnimationEvidenceDigest.clip(a).equals(AnimationEvidenceDigest.clip(b)));
        assertEquals(AnimationEvidenceDigest.clip(a),AnimationEvidenceDigest.clip(new PoseRetargeter.Clip(HUMAN.fingerprint(),1,
                Map.of("torso",List.of(key),"root",List.of(key)))));
    }
    @Test void observedNativePairCannotTransferToLookalikeMob(){
        var r=new AnimationAssetRegistry(3);
        r.addAsset(new Asset("mod_b:att",HUMAN.fingerprint(),"fixture"),HUMAN);
        r.addAsset(new Asset("mod_b:vic",LONG.fingerprint(),"fixture"),LONG);
        r.addObservedPair(new ObservedPair(Action.EXECUTION,"mod_b:att","mod_b:vic",1,0,0,0,80,EXECUTOR,TARGET));
        r.finishInventory(true);
        var index=new AnimationCandidateIndex(r.snapshot(),a->ClipRequirements.available(Set.of("root","torso"),4));
        var search=index.search(LONG,HUMAN,TARGET);var c=search.byAction().get(Action.EXECUTION).get(0);
        var stamp=new Stamp(search.generation(),search.revision());
        var cat=new Catalogue(1,Map.of(new ProofKey(CONTEXT,Choice.of(c)),proof(c,Mode.NATIVE,EnumSet.allOf(Check.class))));
        assertEquals(State.VERIFIED,evaluate(stamp,CONTEXT,cat,search,a->hash(a.id())).actions().get(Action.EXECUTION).state());
        var other=new Context(new Source("mod_d:lookalike","mod_d.Patch",LONG.fingerprint()),EXECUTOR,
                hash("target"),hash("player"),hash("providers"),Policy.REVIEWED_COMPLEMENT);
        var otherSearch=index.search(LONG,HUMAN,other.target());
        var forged=new Catalogue(1,Map.of(new ProofKey(other,Choice.of(c)),proof(c,Mode.NATIVE,EnumSet.allOf(Check.class))));
        assertTrue(evaluate(stamp,other,forged,otherSearch,a->hash(a.id())).actions().get(Action.EXECUTION).state()!=State.VERIFIED);
    }
    @Test void candidateDiscoveryBudgetCannotCertifyPartialInventory(){
        var r=new AnimationAssetRegistry(4);
        for(int i=0;i<520;i++){
            String id="test:guard_"+i;r.addAsset(new Asset(id,LONG.fingerprint(),"fixture"),LONG);r.addGuardBreak(id,Evidence.EF_DECLARED,null);
        }
        r.finishInventory(true);var calls=new AtomicInteger();
        var search=new AnimationCandidateIndex(r.snapshot(),a->{calls.incrementAndGet();return ClipRequirements.available(Set.of("root"),4);})
                .search(LONG,HUMAN,TARGET);
        assertEquals(512,calls.get());assertTrue(!search.inventoryComplete());
        assertEquals(Outcome.INVENTORY_INCOMPLETE,evaluate(new Stamp(search.generation(),search.revision()),CONTEXT,
                new Catalogue(1,Map.of()),search,a->hash(a.id())).outcome());
    }
}
