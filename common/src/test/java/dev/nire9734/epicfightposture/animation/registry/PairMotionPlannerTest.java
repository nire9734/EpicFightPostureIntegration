package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.PairMotionPlanner.*;

class PairMotionPlannerTest {
    static SkeletonVec3 v(float x,float y,float z){return new SkeletonVec3(x,y,z);}
    static SkeletonProfile rig(float x,float y){
        return SkeletonProfile.of(List.of(new SkeletonProfile.Bone(0,"root",null,
                List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,0f,1f))));
    }
    static Actor actor(String id,SkeletonProfile rig,float originX,float endX,double yaw,double endClock){
        var key=new PoseRetargeter.Key(0,v(0,0,0),SkeletonQuat.IDENTITY,v(1,1,1));
        var clip=new PoseRetargeter.Clip(rig.fingerprint(),1,Map.of("root",List.of(key)));
        return new Actor(id,rig,clip,null,List.of(new Knot(0,0,v(originX,0,0),yaw),
                new Knot(1,endClock,v(endX,0,0),yaw)));
    }
    static final JointPoint ROOT=new JointPoint("root",v(0,0,0));
    static final Limits LIMITS=new Limits(20,.01,.015,.5,.5,.25);
    static final DamageEvent HIT=new DamageEvent("damage",.337);
    static final SkeletonProfile BASE=rig(0,0);
    static final Actor A=actor("test:a",BASE,0,0,0,1);
    static final Actor V=actor("test:v",BASE,0,0,0,1);
    static final AnimationAssetRegistry.Pair PAIR=new AnimationAssetRegistry.Pair("test:pair",
            AnimationAssetRegistry.Action.EXECUTION,"test:a","test:v",0,0,0,0,20);
    static AnimationAssetRegistry.Snapshot inventory(){
        var registry=new AnimationAssetRegistry(1);
        registry.addAsset(new AnimationAssetRegistry.Asset("test:a",BASE.fingerprint(),"test"),BASE);
        registry.addAsset(new AnimationAssetRegistry.Asset("test:v",BASE.fingerprint(),"test"),BASE);
        registry.addPair(PAIR);
        return registry.snapshot();
    }
    static Contact hit(Anchor target){return new Contact("damage",Kind.IMPACT,.337,.337,ROOT,ROOT,ROOT,target);}
    static Contact grip(){return new Contact("grip",Kind.GRIP,.1,.8,ROOT,ROOT,ROOT,ROOT);}
    static Request req(Actor a,Actor b,List<DamageEvent> events,List<Contact> contacts){
        return new Request(PAIR,"synthetic provider timeline",A,V,a,b,events,contacts);
    }
    @Test void staticCorrectionSplitsAndPreservesEventAndGroundHeight(){
        var r=plan(inventory(),req(A,actor("test:v",rig(.4f,0),0,0,0,1),List.of(HIT),List.of(grip(),hit(ROOT))),LIMITS);
        assertTrue(r.previewReady(),r.reason());
        assertEquals(.1,r.attackerShift().x(),1e-6);
        assertEquals(-.3,r.victimShift().x(),1e-6);
        assertEquals(0,r.attackerShift().y(),1e-6);
        assertEquals(List.of(HIT),r.events());
        assertTrue(r.path().stream().anyMatch(p->p.elapsed()==.337));
        assertTrue(r.observations().stream().allMatch(o->o.after()<1e-6));
        assertEquals(r.path().get(0).victimRoot().x(),r.path().get(r.path().size()-1).victimRoot().x(),1e-6);
    }
    @Test void verticalMismatchNeverMovesGroundedActorUp(){
        var r=plan(inventory(),req(A,actor("test:v",rig(0,.3f),0,0,0,1),List.of(HIT),List.of(hit(ROOT))),LIMITS);
        assertEquals(Status.CONTACT_CONFLICT,r.status());
        assertTrue(r.path().isEmpty());
    }
    @Test void changingRelativeTrajectoryCannotBeFixedByStaticPlacement(){
        var r=plan(inventory(),req(A,actor("test:v",BASE,0,.4f,0,1),List.of(HIT),List.of(grip(),hit(ROOT))),LIMITS);
        assertEquals(Status.CONTACT_CONFLICT,r.status());
    }
    @Test void missingEventOrChangedClockRejected(){
        assertEquals(Status.UNVERIFIED_PAIR,plan(inventory(),req(A,V,List.of(HIT),List.of(grip())),LIMITS).status());
        assertEquals(Status.UNVERIFIED_PAIR,plan(inventory(),req(A,actor("test:v",BASE,0,0,0,.9),List.of(HIT),List.of(hit(ROOT))),LIMITS).status());
    }
    @Test void registryAndSourceGapAndPlacementLimits(){
        assertEquals(Status.UNVERIFIED_PAIR,plan(new AnimationAssetRegistry(2).snapshot(),req(A,V,List.of(HIT),List.of(hit(ROOT))),LIMITS).status());
        var bad=new Request(PAIR,"test",A,actor("test:v",BASE,.2f,.2f,0,1),A,V,List.of(HIT),List.of(hit(ROOT)));
        assertEquals(Status.REFERENCE_MISMATCH,plan(inventory(),bad,LIMITS).status());
        assertEquals(Status.PLACEMENT_LIMIT,plan(inventory(),req(A,actor("test:v",rig(.4f,0),0,0,0,1),List.of(HIT),List.of(hit(ROOT))),
                new Limits(20,.01,.015,.01,.01,.25)).status());
    }
    @Test void meshPointUsesBindInverseAndNoUnnecessaryAdjustment(){
        var m=new MeshPoint(new SupportContactAnalyzer.Point("surface",v(0,0,0),Map.of("root",1.0)));
        var r=plan(inventory(),req(A,V,List.of(HIT),List.of(hit(m))),LIMITS);
        assertTrue(r.previewReady(),r.reason());
        assertEquals(0,r.victimShift().x(),1e-6);
    }
    @Test void reversedYawAndExplicitTailHoldAreNotInvented(){
        var changed=actor("test:v",BASE,0,0,Math.PI,1);
        assertEquals(Status.UNVERIFIED_PAIR,plan(inventory(),req(A,changed,List.of(HIT),List.of(hit(ROOT))),LIMITS).status());
        var held=actor("test:v",BASE,0,0,0,.7);
        var r=new Request(PAIR,"verified synthetic clock",A,held,A,held,List.of(HIT),List.of(hit(ROOT)));
        assertTrue(plan(inventory(),r,LIMITS).previewReady());
    }
    @Test void authoredOffGridKeyIsCheckedEvenBetweenRegularSamples(){
        var a=new PoseRetargeter.Key(0,v(0,0,0),SkeletonQuat.IDENTITY,v(1,1,1));
        var spike=new PoseRetargeter.Key(.123f,v(0,.4f,0),SkeletonQuat.IDENTITY,v(1,1,1));
        var end=new PoseRetargeter.Key(1,v(0,0,0),SkeletonQuat.IDENTITY,v(1,1,1));
        var clip=new PoseRetargeter.Clip(BASE.fingerprint(),1,Map.of("root",List.of(a,spike,end)));
        var target=new Actor("test:v",BASE,clip,null,V.trajectory());
        var r=plan(inventory(),req(A,target,List.of(HIT),List.of(grip(),hit(ROOT))),LIMITS);
        assertEquals(Status.CONTACT_CONFLICT,r.status());
    }
    @Test void sharedPairFrameRotatesLocalEquipmentAnchor(){
        var rotated=actor("test:a",BASE,0,0,Math.PI/2,1);
        var joint=new JointPoint("root",v(1,0,0));
        var victim=new JointPoint("root",v(0,0,-1));
        var c=new Contact("damage",Kind.IMPACT,.337,.337,joint,victim,joint,victim);
        var r=new Request(PAIR,"synthetic yaw",rotated,V,rotated,V,List.of(HIT),List.of(c));
        assertTrue(plan(inventory(),r,LIMITS).previewReady());
    }
}
