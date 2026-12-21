package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;

class TerrainPathValidatorTest {
    static final Box BODY=new Box(-.3,0,-.3,.3,1.8,.3);
    static final Box FLOOR=new Box(-10,-1,-10,10,0,10);
    static final Limits LIMITS=new Limits(.15);
    static final Span GROUND=new Span(Phase.GROUNDED,0);
    static Knot k(double t,double x,double y,double z){return new Knot(t,new Point(x,y,z));}
    static Trace path(Box body,Knot a,Knot b,Span span){return new Trace("synthetic motion",body,List.of(a,b),List.of(span));}
    static Trace move(){return path(BODY,k(0,0,0,0),k(1,2,0,0),GROUND);}
    static Trace stationary(){return path(BODY,k(0,0,0,3),k(1,0,0,3),GROUND);}
    static WorldProbe world(List<Box> b,List<Box> f,List<Box> o){return (actor,q)->new Region(Availability.AVAILABLE,b,f,o);}
    static Result check(Trace a,Trace b,List<Box> boxes){
        return validate(a,b,LIMITS,world(boxes,List.of(),List.of()));
    }
    @Test void flatGroundAndAdjacentShapeUnion(){
        var left=new Box(-10,-1,-10,1,0,10);
        var right=new Box(1,-1,-10,10,0,10);
        assertTrue(check(move(),stationary(),List.of(left,right)).safeSnapshot());
    }
    @Test void cliffAtEndAndVictimCliffDetected(){
        var floor=new Box(-10,-1,-10,1,0,10);
        var r=check(move(),stationary(),List.of(floor));
        assertEquals(Status.UNSUPPORTED,r.status());assertEquals(Actor.ATTACKER,r.actor());
        r=check(stationary(),move(),List.of(floor));
        assertEquals(Status.UNSUPPORTED,r.status());assertEquals(Actor.VICTIM,r.actor());
    }
    @Test void midPathHoleEvenWhenBothEndpointsSupported(){
        var left=new Box(-10,-1,-10,.8,0,10);
        var right=new Box(1.2,-1,-10,10,0,10);
        assertEquals(Status.UNSUPPORTED,check(move(),stationary(),List.of(left,right)).status());
    }
    @Test void narrowWallAndLowCeilingBetweenKnots(){
        for(var obstacle:List.of(new Box(.95,0,-1,1.05,2,1),new Box(.9,1.5,-1,1.1,2,1))){
            assertEquals(Status.COLLISION,check(move(),stationary(),List.of(FLOOR,obstacle)).status());
        }
    }
    @Test void halfSlabTopAndFullFootprintForLargeMob(){
        var slab=new Box(-10,-1,-10,10,-.5,10);
        var a=path(BODY,k(0,0,-.5,0),k(1,2,-.5,0),GROUND);
        var b=path(BODY,k(0,0,-.5,3),k(1,0,-.5,3),GROUND);
        assertTrue(check(a,b,List.of(slab)).safeSnapshot());
        var ledge=new Box(-10,-1,-.6,10,0,.6);
        var large=path(new Box(-1,0,-1,1,3,1),k(0,0,0,0),k(1,2,0,0),GROUND);
        assertEquals(Status.UNSUPPORTED,check(large,move(),List.of(ledge)).status());
    }
    @Test void fluidsAndThirdEntitiesAreNotGroundSupport(){
        var e=new Box(.9,0,-.4,1.1,1,.4);
        assertEquals(Status.FLUID,validate(move(),stationary(),LIMITS,world(List.of(FLOOR),List.of(e),List.of())).status());
        assertEquals(Status.OBSTRUCTED,validate(move(),stationary(),LIMITS,world(List.of(FLOOR),List.of(),List.of(e))).status());
    }
    @Test void airborneMayCrossHoleButStillRequiresSafeLandingAndClearBody(){
        var air=path(BODY,k(0,0,0,0),k(1,2,0,0),new Span(Phase.AIRBORNE,0));
        var left=new Box(-10,-1,-10,.8,0,10);var right=new Box(1.2,-1,-10,10,0,10);
        assertTrue(check(air,stationary(),List.of(left,right)).safeSnapshot());
        assertEquals(Status.UNSUPPORTED,check(air,stationary(),List.of(left)).status());
        assertEquals(Status.COLLISION,check(air,stationary(),List.of(left,right,new Box(.9,0,-1,1.1,2,1))).status());
    }
    @Test void unknownUnavailableAndChangedWorldFailClosed(){
        var unknown=path(BODY,k(0,0,0,0),k(1,2,0,0),new Span(Phase.UNKNOWN,0));
        assertEquals(Status.UNKNOWN_TRAJECTORY,check(unknown,stationary(),List.of(FLOOR)).status());
        assertEquals(Status.UNAVAILABLE_WORLD,validate(move(),stationary(),LIMITS,(a,q)->Region.unavailable(Availability.UNLOADED)).status());
        assertEquals(Status.OUTSIDE_WORLD,validate(move(),stationary(),LIMITS,(a,q)->Region.unavailable(Availability.OUTSIDE)).status());
        assertEquals(Status.UNAVAILABLE_WORLD,validate(move(),stationary(),LIMITS,(a,q)->{throw new IllegalStateException();}).status());
        assertTrue(check(move(),stationary(),List.of(FLOOR)).safeSnapshot());
        assertEquals(Status.UNSUPPORTED,check(move(),stationary(),List.of()).status());
    }
    @Test void boundAndDurationMismatchRejected(){
        var padding=path(BODY,k(0,0,0,0),k(1,2,0,0),new Span(Phase.GROUNDED,.1));
        assertEquals(Status.COLLISION,check(padding,stationary(),List.of(FLOOR)).status());
        var longer=path(BODY,k(0,0,0,0),k(2,0,0,0),GROUND);
        assertEquals(Status.UNKNOWN_TRAJECTORY,check(move(),longer,List.of(FLOOR)).status());
        assertEquals(Status.BUDGET_EXCEEDED,check(move(),stationary(),Collections.nCopies(257,FLOOR)).status());
    }
    @Test void stairHeightAndSupportDropNotIgnored(){
        var lower=new Box(-10,-1,-10,1,0,10);
        var upper=new Box(1,-1,-10,10,.5,10);
        assertEquals(Status.COLLISION,check(move(),stationary(),List.of(lower,upper)).status());
        var raised=path(BODY,k(0,0,.3,0),k(1,2,.3,0),GROUND);
        assertEquals(Status.UNSUPPORTED,check(raised,stationary(),List.of(FLOOR)).status());
    }
}
