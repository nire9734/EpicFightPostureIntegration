package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action.*;

class NativeActionCoverageTest {
    private static List<Float> bind(float y,boolean reversed){
        return List.of(reversed?-1f:1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,reversed?-1f:1f,0f,0f,y,0f,1f);
    }
    private static SkeletonProfile rig(float length,boolean reversed,String child){
        return SkeletonProfile.of(List.of(new SkeletonProfile.Bone(0,"Root",null,bind(0,false)),
                new SkeletonProfile.Bone(1,child,"Root",bind(length,reversed))));
    }
    private final SkeletonProfile biped=rig(1,false,"Arm");
    private NativeActionCoverage.Clip clip(String id,SkeletonProfile profile){
        return new NativeActionCoverage.Clip(id,profile,Set.of("Root","Arm"));
    }
    private final NativeActionCoverage.Candidate guard=new NativeActionCoverage.Candidate(GUARD_BREAK,"guard",null,clip("guard",biped));
    private final NativeActionCoverage.Candidate execution=new NativeActionCoverage.Candidate(EXECUTION,"normal",clip("player",biped),clip("victim",biped));
    private final NativeActionCoverage.Candidate rear=new NativeActionCoverage.Candidate(ASSASSINATION,"rear",clip("player",biped),clip("victim",biped));
    private final List<NativeActionCoverage.Candidate> all=List.of(guard,execution,rear);
    @Test void exactAndSameAxisDimensionVariantsAreAdmitted(){
        assertTrue(NativeActionCoverage.evaluate(biped,biped,"guard",all).supported());
        assertTrue(NativeActionCoverage.evaluate(rig(1.2f,false,"Arm"),biped,"guard",all).supported());
    }
    @Test void allThreeRolesAreIndependentlyRequired(){
        for(var missing:all){
            var candidates=all.stream().filter(c->c!=missing).toList();
            var result=NativeActionCoverage.evaluate(biped,biped,"guard",candidates);
            assertFalse(result.supported());
            assertEquals(Map.of(missing.action(),NativeActionCoverage.Failure.NO_REGISTERED_ASSET),result.missing());
        }
    }
    @Test void unrelatedGuardDoesNotCount(){
        assertEquals(NativeActionCoverage.Failure.NO_REGISTERED_ASSET,
                NativeActionCoverage.evaluate(biped,biped,"other",all).missing().get(GUARD_BREAK));
    }
    @Test void differentAxesAndMissingJointAreNotPromoted(){
        for(var target:List.of(rig(1,true,"Arm"),rig(1,false,"Leg"))){
            var decision=NativeActionCoverage.evaluate(target,biped,"guard",all);
            assertFalse(decision.supported());
            assertEquals(3,decision.missing().size());
        }
    }
    @Test void wrongActorRigCannotAdmitPairsButDoesNotInvalidateGuard(){
        var decision=NativeActionCoverage.evaluate(biped,rig(1,false,"Leg"),"guard",all);
        assertEquals(Set.of(EXECUTION,ASSASSINATION),decision.missing().keySet());
        assertEquals(Map.of(GUARD_BREAK,"guard"),decision.selected());
    }
    @Test void unknownTrackIsNotAnApplicableClip(){
        var bad=new NativeActionCoverage.Candidate(ASSASSINATION,"bad",clip("player",biped),
                new NativeActionCoverage.Clip("victim",biped,Set.of("Unknown")));
        var decision=NativeActionCoverage.evaluate(biped,biped,"guard",List.of(guard,execution,bad));
        assertEquals(NativeActionCoverage.Failure.INCOMPATIBLE_BIND,decision.missing().get(ASSASSINATION));
    }
    @Test void exactBindWinsIndependentlyOfCandidateOrder(){
        var close=new NativeActionCoverage.Candidate(EXECUTION,"a-close",clip("player",biped),
                clip("victim",rig(1.2f,false,"Arm")));
        var decision=NativeActionCoverage.evaluate(biped,biped,"guard",List.of(close,rear,execution,guard));
        assertEquals("normal",decision.selected().get(EXECUTION));
    }
}
