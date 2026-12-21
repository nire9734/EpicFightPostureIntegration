package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;
import static dev.nire9734.epicfightposture.animation.registry.PairExecutionSession.*;

class PairExecutionSessionTest {
    static final Box BODY=new Box(-.1,0,-.1,.1,1.8,.1);
    static final Box FLOOR=new Box(-10,-1,-10,10,0,10);
    static final Limits LIMITS=new Limits(.15);
    static final Policy POLICY=new Policy(.3,.25,.05,100);
    static final WorldProbe WORLD=world(FLOOR);
    static final Identity ID=id();
    static Identity id(){return new Identity(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"test:world","test:a","test:v",1);}
    static WorldProbe world(Box... boxes){return (a,q)->new Region(Availability.AVAILABLE,List.of(boxes),List.of(),List.of());}
    static Point p(double time,double z,boolean air){return new Point(time*2,air?1-Math.abs(2*time-1):0,z);}
    static Trace trace(double z,boolean air){
        return new Trace("reviewed synthetic",BODY,List.of(new Knot(0,p(0,z,air)),new Knot(.5,p(.5,z,air)),new Knot(1,p(1,z,air))),
                List.of(new Span(air?Phase.AIRBORNE:Phase.GROUNDED,0),new Span(air?Phase.AIRBORNE:Phase.GROUNDED,0)));
    }
    static PairTerrainSearch.Result search(boolean air){
        var plan=new PairTerrainSearch.Plan("test:pair",PairTerrainSearch.Action.EXECUTION,0,trace(0,air),trace(.3,air),
                List.of(new PairTerrainSearch.Event("hit",.337)));
        return PairTerrainSearch.search(plan,List.of(),new PairTerrainSearch.Start(p(0,0,air),p(0,.3,air)),
                new PairTerrainSearch.Policy(0,0,1,1,0,0,8,1000),LIMITS,()->WORLD,c->new PairTerrainSearch.Review(true,"synthetic proof"));
    }
    static ExecutionHeading.Track heading(double yaw,double rotation){
        return new ExecutionHeading.Track(yaw,List.of(new ExecutionHeading.Key(0,0),new ExecutionHeading.Key(1,rotation)));
    }
    static PreStart pre(){return new PreStart(p(0,0,false),p(0,.3,false),BODY,BODY);}
    static PairExecutionSession session(boolean air){
        return prepare(ID,search(air),heading(170,360),heading(-90,-90),POLICY,LIMITS,10,pre(),WORLD).orElseThrow();
    }
    static Frame frame(Identity id,long tick,double time,boolean air,boolean finished){
        return new Frame(id,tick,time,true,true,true,finished,p(time,0,air),p(time,.3,air),BODY,BODY,170,-90);
    }
    @Test void authoredExternalTurnsAndNormalRelease(){
        var s=session(false);
        var a=s.advance(frame(ID,10,0,false,false),WORLD);
        assertEquals(Decision.PROCEED,a.decision());assertEquals(170,a.heading().attacker(),1e-7);
        a=s.advance(frame(ID,11,.25,false,false),WORLD);
        assertEquals(260,a.heading().attacker(),1e-7);assertEquals(170,a.heading().previousAttacker(),1e-7);
        assertEquals(-112.5,a.heading().victim(),1e-7);
        assertEquals(Decision.PROCEED,s.advance(frame(ID,12,.5,false,false),WORLD).decision());
        assertEquals(Decision.PROCEED,s.advance(frame(ID,13,.75,false,false),WORLD).decision());
        a=s.advance(frame(ID,14,1,false,true),WORLD);
        assertEquals(Decision.RELEASE,a.decision());assertEquals(State.FINISHED,a.state());
        assertTrue(a.heading()==null);
        assertEquals(Decision.IGNORED,s.interrupt(ID,"duplicate").decision());
    }
    @Test void newlyOpenedHoleStopsPriorToNextMotion(){
        var s=session(false);assertEquals(Decision.PROCEED,s.advance(frame(ID,10,0,false,false),WORLD).decision());
        var r=s.advance(frame(ID,11,.25,false,false),world(new Box(-10,-1,-10,.8,0,10)));
        assertEquals(Decision.ABORT_AND_RELEASE,r.decision());assertEquals(Status.UNSUPPORTED,r.terrain());
        assertTrue(r.heading()==null);
    }
    @Test void dynamicWallAndFluidFailClosed(){
        var s=session(false);s.advance(frame(ID,10,0,false,false),WORLD);
        var r=s.advance(frame(ID,11,.25,false,false),world(FLOOR,new Box(.8,0,-1,.85,2,1)));
        assertEquals(Status.COLLISION,r.terrain());
        s=session(false);s.advance(frame(ID,10,0,false,false),WORLD);
        r=s.advance(frame(ID,11,.25,false,false),(actor,q)->new Region(Availability.AVAILABLE,List.of(FLOOR),
                List.of(new Box(.8,0,-1,.85,1,1)),List.of()));
        assertEquals(Status.FLUID,r.terrain());
    }
    @Test void deliberateAirborneLookaheadDoesNotFixFeetToFloor(){
        var s=session(true);
        assertEquals(Decision.PROCEED,s.advance(frame(ID,10,0,true,false),WORLD).decision());
        assertEquals(Decision.PROCEED,s.advance(frame(ID,11,.25,true,false),WORLD).decision());
        assertEquals(Decision.PROCEED,s.advance(frame(ID,12,.5,true,false),WORLD).decision());
        assertEquals(Decision.PROCEED,s.advance(frame(ID,13,.75,true,false),WORLD).decision());
        assertEquals(Decision.RELEASE,s.advance(frame(ID,14,1,true,true),WORLD).decision());
    }
    @Test void staleAndDuplicateUpdatesCannotReleaseCurrent(){
        var s=session(false);s.advance(frame(ID,10,0,false,false),WORLD);
        var old=id();
        assertEquals(Decision.IGNORED,s.interrupt(old,"old task").decision());
        assertEquals(Decision.IGNORED,s.advance(frame(old,11,.25,false,false),WORLD).decision());
        assertEquals(Decision.IGNORED,s.advance(frame(ID,10,0,false,false),WORLD).decision());
        assertEquals(State.RUNNING,s.state());
        assertEquals(Decision.PROCEED,s.advance(frame(ID,11,.25,false,false),WORLD).decision());
    }
    @Test void taskReplacementDisconnectAndClockJumpAbort(){
        var s=session(false);
        var f=new Frame(ID,10,0,false,true,true,false,p(0,0,false),p(0,.3,false),BODY,BODY,170,-90);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(f,WORLD).decision());
        s=session(false);
        f=new Frame(ID,10,0,true,true,false,false,p(0,0,false),p(0,.3,false),BODY,BODY,170,-90);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(f,WORLD).decision());
        s=session(false);s.advance(frame(ID,10,0,false,false),WORLD);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(frame(ID,12,.25,false,false),WORLD).decision());
    }
    @Test void liveBodyExpansionAndPositionDriftAbort(){
        var s=session(false);
        var f=new Frame(ID,10,0,true,true,true,false,p(0,0,false),p(0,.3,false),new Box(-.2,0,-.2,.2,2,.2),BODY,170,-90);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(f,WORLD).decision());
        s=session(false);
        f=new Frame(ID,10,0,true,true,true,false,new Point(.5,0,0),p(0,.3,false),BODY,BODY,170,-90);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(f,WORLD).decision());
    }
    @Test void preStartRevalidatesAndRejectsChangedActor(){
        var result=search(false);
        assertTrue(prepare(ID,result,heading(0,0),heading(0,0),POLICY,LIMITS,10,pre(),world()).isEmpty());
        var bad=new PreStart(new Point(1,0,0),p(0,.3,false),BODY,BODY);
        assertTrue(prepare(ID,result,heading(0,0),heading(0,0),POLICY,LIMITS,10,bad,WORLD).isEmpty());
    }
    @Test void earlyFinishAndExpiredSessionAbort(){
        var s=session(false);assertEquals(Decision.ABORT_AND_RELEASE,s.advance(frame(ID,10,0,false,true),WORLD).decision());
        s=session(false);assertEquals(Decision.ABORT_AND_RELEASE,s.advance(frame(ID,12,0,false,false),WORLD).decision());
    }
    @Test void mirrorUsesUnwrappedHeadingAndRejectsStaleSequence(){
        var s=session(false);var mirror=new ExecutionHeadingMirror();
        assertTrue(mirror.begin(5,ID));
        var first=s.advance(frame(ID,10,0,false,false),WORLD);var second=s.advance(frame(ID,11,.25,false,false),WORLD);
        assertTrue(mirror.apply(5,second));assertTrue(!mirror.apply(5,first));
        assertEquals(215,mirror.view(.5).orElseThrow().attacker(),1e-7);
        var release=s.interrupt(ID,"test");assertTrue(mirror.apply(5,release));assertTrue(mirror.view(.5).isEmpty());
        assertTrue(!mirror.apply(5,second));assertTrue(!mirror.begin(4,id()));assertTrue(mirror.begin(6,id()));
        assertTrue(!mirror.apply(5,release));
    }
    @Test void unknownWorldFailsAndNoFrameReuseAfterAbort(){
        var s=session(false);
        var r=s.advance(frame(ID,10,0,false,false),(a,b)->Region.unavailable(Availability.UNLOADED));
        assertEquals(Decision.ABORT_AND_RELEASE,r.decision());
        assertEquals(Decision.IGNORED,s.advance(frame(ID,11,.25,false,false),WORLD).decision());
    }
    @Test void minorHorizontalDriftDoesNotInventVerticalPenetration(){
        var s=session(false);
        var f=new Frame(ID,10,0,true,true,true,false,new Point(.001,0,0),p(0,.3,false),BODY,BODY,170,-90);
        assertEquals(Decision.PROCEED,s.advance(f,WORLD).decision());
        s=session(false);
        f=new Frame(ID,10,0,true,true,true,false,p(0,0,false),p(0,.3,false),BODY,BODY,0,-90);
        assertEquals(Decision.ABORT_AND_RELEASE,s.advance(f,WORLD).decision());
    }
}
