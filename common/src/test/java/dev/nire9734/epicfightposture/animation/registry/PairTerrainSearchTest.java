package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.*;
import static dev.nire9734.epicfightposture.animation.registry.PairTerrainSearch.*;

class PairTerrainSearchTest {
    static final Box BODY=new Box(-.1,0,-.1,.1,1.8,.1);
    static final Box FLOOR=new Box(-10,-1,-10,10,0,10);
    static final Limits LIMITS=new Limits(.15);
    static final Reviewer OK=c->new Review(true,"synthetic reviewed");
    static final Start START=new Start(new Point(0,0,0),new Point(0,0,.1));
    static final Event EVENT=new Event("hit",.337);
    static Policy policy(double shift,double yaw,double warp,int attempts){return new Policy(shift,yaw,2,2,warp,4,attempts,5000);}
    static Trace trace(double z,double end){
        var k=new ArrayList<Knot>();var s=new ArrayList<Span>();
        for(int i=0;i<=4;i++){k.add(new Knot(i/4.,new Point(i*end/4,0,z)));if(i>0)s.add(new Span(Phase.GROUNDED,0));}
        return new Trace("synthetic",BODY,k,s);
    }
    static Plan plan(String id,double end,double yaw){return new Plan(id,Action.EXECUTION,yaw,trace(0,end),trace(.1,end),List.of(EVENT));}
    static ProbeFactory world(Box... boxes){return ()->(a,q)->new Region(Availability.AVAILABLE,List.of(boxes),List.of(),List.of());}
    static PairTerrainSearch.Result run(Plan p,List<Plan> alt,Policy policy,Reviewer reviewer,Box... boxes){
        return search(p,alt,START,policy,LIMITS,world(boxes),reviewer);
    }
    @Test void originalPreferredAndEventsUnchanged(){
        var r=run(plan("base",2,0),List.of(),policy(1,Math.PI,1,128),OK,FLOOR);
        assertTrue(r.found());assertEquals(Kind.ORIGINAL,r.candidate().proposal().kind());
        assertEquals(1,r.attempts().size());assertEquals(List.of(EVENT),r.candidate().motion().events());
        assertEquals(1.0,r.candidate().motion().attacker().knots().get(4).elapsed(),1e-7);
        assertEquals(2.0,r.candidate().attackerTerrain().knots().get(5).elapsed(),1e-7);
    }
    @Test void boundedShiftAvoidsCliff(){
        var cliff=new Box(-10,-1,-10,1.85,0,10);
        var r=run(plan("base",2,0),List.of(),policy(.8,0,0,128),OK,cliff);
        assertTrue(r.found());assertEquals(Kind.SHIFT,r.candidate().proposal().kind());
        assertEquals(START.attacker(),r.candidate().attackerTerrain().knots().get(0).origin());
    }
    @Test void rotationAvoidsCliffAndKeepsRelativeDistance(){
        var cliff=new Box(-10,-1,-10,.8,0,10);
        var r=run(plan("base",2,0),List.of(),policy(0,Math.PI,0,128),OK,cliff);
        assertTrue(r.found());assertEquals(Kind.ROTATE,r.candidate().proposal().kind());
        var a=r.candidate().motion().attacker().knots().get(4).origin();
        var v=r.candidate().motion().victim().knots().get(4).origin();
        assertEquals(.1,Math.hypot(a.x()-v.x(),a.z()-v.z()),1e-7);
    }
    @Test void shorteningUsesCommonCorrectionWithoutRetiming(){
        var r=run(plan("base",2,0),List.of(),policy(0,0,1.5,128),OK,new Box(-10,-1,-10,1.2,0,10));
        assertTrue(r.found());assertEquals(Kind.SHORTEN,r.candidate().proposal().kind());
        var m=r.candidate().motion();assertEquals(List.of(EVENT),m.events());
        assertEquals(m.attacker().knots().get(4).origin().x(),m.victim().knots().get(4).origin().x(),1e-7);
        assertEquals(.1,m.victim().knots().get(4).origin().z()-m.attacker().knots().get(4).origin().z(),1e-7);
        assertEquals(1.0,m.attacker().knots().get(4).elapsed(),1e-7);
    }
    @Test void bendCanAvoidObstacleAndReturnsToOriginalEndpoint(){
        var p=plan("base",2,Math.PI/2);
        var wall=new Box(.94,0,-.05,1.06,2,.18);
        // Only the bend is approved by this synthetic contact reviewer.
        var r=run(p,List.of(),policy(0,0,1.5,128),
                c->new Review(c.proposal().kind()==Kind.BEND,"synthetic bend policy"),FLOOR,wall);
        assertTrue(r.found());assertEquals(Kind.BEND,r.candidate().proposal().kind());
        assertEquals(p.attacker().knots().get(4).origin(),r.candidate().motion().attacker().knots().get(4).origin());
    }
    @Test void alternativeUsesOwnClockAndEventsWhenPrimaryFails(){
        var alt=new Plan("alt",Action.EXECUTION,0,trace(0,.4),trace(.1,.4),List.of(new Event("alt-hit",.7)));
        var r=run(plan("base",2,0),List.of(alt),policy(1,Math.PI,1,2),OK,new Box(-10,-1,-10,.7,0,10));
        assertTrue(r.found());assertEquals("alt",r.candidate().motion().id());
        assertEquals(alt.events(),r.candidate().motion().events());assertEquals(Kind.ALTERNATIVE,r.candidate().proposal().kind());
    }
    @Test void noUnreviewedWarpOrAlternativeCanPass(){
        var r=run(plan("base",2,0),List.of(plan("alt",.4,0)),policy(0,0,1.5,128),
                c->new Review(false,"contact or foot lock not verified"),FLOOR);
        assertTrue(!r.found());
        assertTrue(r.attempts().stream().noneMatch(Attempt::reviewed));
    }
    @Test void noTeleportThroughWallAndTravelBound(){
        var wall=new Box(.4,0,-1,.6,2,1);
        var shifted=new Plan("base",Action.EXECUTION,0,
                new Trace("synth",BODY,List.of(new Knot(0,new Point(1,0,0)),new Knot(1,new Point(1,0,0))),List.of(new Span(Phase.GROUNDED,0))),
                trace(.1,0),List.of(EVENT));
        var r=run(shifted,List.of(),policy(0,0,0,128),OK,FLOOR,wall);
        assertTrue(!r.found());assertEquals(Status.COLLISION,r.attempts().get(0).terrain());
        var limited=new Policy(0,0,.2,.2,0,0,10,100);
        r=run(shifted,List.of(),limited,OK,FLOOR);assertTrue(!r.found());
    }
    @Test void queryBudgetAndInvalidAlternativeFailClosed(){
        var r=run(plan("base",2,0),List.of(),new Policy(1,Math.PI,2,2,1,4,128,1),OK,FLOOR);
        assertEquals(Outcome.BUDGET,r.outcome());assertTrue(!r.found());
        var wrong=new Plan("alt",Action.ASSASSINATION,0,trace(0,0),trace(.1,0),List.of(EVENT));
        r=run(plan("base",2,0),List.of(wrong),policy(1,Math.PI,1,128),OK,FLOOR);
        assertEquals(Outcome.INVALID_INPUT,r.outcome());
    }
    @Test void warpSpeedLimitAndReviewerFailureAreSafe(){
        var r=run(plan("base",2,0),List.of(),new Policy(0,0,2,2,1.5,.01,128,5000),OK,new Box(-10,-1,-10,1.2,0,10));
        assertTrue(!r.found());
        r=run(plan("base",2,0),List.of(),policy(0,0,0,128),c->{throw new IllegalStateException();},FLOOR);
        assertTrue(!r.found());
    }
    @Test void continuousSubspansAvoidFalseDiagonalHullRejection(){
        var diagonal=new Trace("synthetic",BODY,List.of(new Knot(0,new Point(0,0,0)),
                new Knot(1,new Point(2,0,2))),List.of(new Span(Phase.GROUNDED,0)));
        var p=new Plan("diagonal",Action.EXECUTION,0,diagonal,trace(.1,0),List.of(EVENT));
        var isolated=new Box(.1,0,1.5,.3,2,1.7);
        var r=run(p,List.of(),policy(0,0,0,128),OK,FLOOR,isolated);
        assertTrue(r.found());assertEquals(Kind.ORIGINAL,r.candidate().proposal().kind());
        // The same continuous subdivision cannot skip a thin obstacle on the path.
        var thin=new Box(.99,0,.99,1.01,2,1.01);
        assertTrue(!run(p,List.of(),policy(0,0,0,128),OK,FLOOR,thin).found());
    }
    @Test void mergedClockKeepsBothPhaseBoundaries(){
        var v=new Trace("synthetic",BODY,List.of(new Knot(0,new Point(0,0,.1)),
                new Knot(.337,new Point(.674,0,.1)),new Knot(1,new Point(2,0,.1))),
                List.of(new Span(Phase.GROUNDED,0),new Span(Phase.CARRIED,0)));
        var p=new Plan("phase",Action.EXECUTION,0,trace(0,2),v,List.of(EVENT));
        var r=run(p,List.of(),policy(0,0,0,128),OK,FLOOR);
        assertTrue(r.found());
        var m=r.candidate().motion().victim();
        int i=0;while(m.knots().get(i).elapsed()!=.337)i++;
        assertEquals(Phase.GROUNDED,m.spans().get(i-1).phase());
        assertEquals(Phase.CARRIED,m.spans().get(i).phase());
        assertEquals(List.of(EVENT),r.candidate().motion().events());
    }
}
