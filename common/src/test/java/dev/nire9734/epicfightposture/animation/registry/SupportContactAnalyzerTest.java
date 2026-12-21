package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

class SupportContactAnalyzerTest {
    private static SkeletonVec3 v(float x,float y,float z){return new SkeletonVec3(x,y,z);}
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float x,float y,float z){
        return new SkeletonProfile.Bone(id,name,parent,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,y,z,1f));
    }
    private static SkeletonProfile rig(){
        return SkeletonProfile.of(List.of(bone(0,"root",null,0,1,0),bone(1,"foot","root",0,-1,0),
                bone(2,"hand","root",1,0,0),bone(3,"body","root",0,.25f,0)));
    }
    private static PoseRetargeter.Key key(float time,SkeletonVec3 delta){
        return new PoseRetargeter.Key(time,delta,SkeletonQuat.IDENTITY,v(1,1,1));
    }
    private static PoseRetargeter.Key rotate(float time,SkeletonQuat q){
        return new PoseRetargeter.Key(time,SkeletonVec3.ZERO,q,v(1,1,1));
    }
    private static PoseRetargeter.Clip clip(SkeletonProfile rig,Map<String,List<PoseRetargeter.Key>> tracks){
        return new PoseRetargeter.Clip(rig.fingerprint(),1,tracks);
    }
    private static Point point(String id,SkeletonVec3 position,String joint){
        return new Point(id,position,Map.of(joint,1d));
    }
    private static Region region(String id,Point... points){return new Region(id,Evidence.MESH_SURFACE,List.of(points));}
    private static Options options(List<Window> phases){
        return new Options(new Plane(v(0,1,0),0),20,.025,.05,.1,.1,phases);
    }
    private static Options ground(){return options(List.of(new Window(0,1,Phase.GROUND_ALLOWED)));}
    private static Surface surface(SkeletonProfile rig,Region... regions){return new Surface(rig.fingerprint(),List.of(regions));}
    @Test void bindRootAndWeightedSurfaceNotJointPivotAreUsed() {
        var rig=rig();var clip=clip(rig,Map.of("foot",List.of(key(0,SkeletonVec3.ZERO),key(1,v(0,1,0)))));
        var mixed=new Point("mixed",v(0,0,0),Map.of("root",.75,"foot",.25));
        var sole=point("sole",v(0,0,0),"foot");
        var hand=point("hand",v(1,1,0),"hand");
        var report=analyze(rig,clip,surface(rig,region("mixed",mixed),region("foot",sole),region("hand",hand)),ground());
        assertTrue(report.analyzed(),report.reason());
        var last=report.segments().stream().filter(s->s.region().equals("mixed")&&s.end()==1).findFirst().orElseThrow();
        assertEquals(.25,last.maximumLowestHeight(),1e-6);
        assertEquals(0,report.segments().get(0).minimumHeight(),1e-6);
        assertTrue(report.segments().stream().filter(s->s.region().equals("hand")).allMatch(s->s.contact()==Contact.CLEAR));
        var fk=new ContactPoseSampler(rig,clip);
        assertEquals(1,fk.binds().get("root").position().y(),1e-6);
        assertEquals(0,fk.binds().get("foot").position().y(),1e-6);
    }
    @Test void nativeQuaternionDirectionRotatesChildAndSurfaceClockwise() {
        var rig=rig();float h=(float)Math.sqrt(.5);
        var clip=clip(rig,Map.of("root",List.of(rotate(0,SkeletonQuat.IDENTITY),
                new PoseRetargeter.Key(1,SkeletonVec3.ZERO,new SkeletonQuat(0,0,h,h),v(2,1,1)))));
        var fk=new ContactPoseSampler(rig,clip);
        var half=fk.sample(.5).get("hand").position();
        assertEquals(1.5*Math.sqrt(.5),half.x(),1e-5);
        assertEquals(1-1.5*Math.sqrt(.5),half.y(),1e-5);
        var end=fk.sample(1).get("hand").position();
        assertEquals(0,end.x(),1e-5);assertEquals(-1,end.y(),1e-5);
        var report=analyze(rig,clip,surface(rig,region("hand",point("tip",v(1,1,0),"hand"))),ground());
        assertTrue(report.analyzed(),report.reason());
        var last=report.segments().get(report.segments().size()-1);
        assertEquals(-1,last.lowestEnd().y(),1e-5);
        assertTrue(last.penetrating());
    }
    @Test void parentRotationCanMoveContactFromFootToBodyAndHand() {
        var rig=rig();var q=new SkeletonQuat(0,0,1,0);
        var clip=clip(rig,Map.of("root",List.of(rotate(0,SkeletonQuat.IDENTITY),rotate(.5f,q),rotate(1,q))));
        var surface=surface(rig,region("foot",point("sole",v(0,0,0),"foot")),
                region("back",point("back",v(0,2,0),"body")),region("hand",point("hand",v(0,2,0),"hand")));
        var report=analyze(rig,clip,surface,ground());
        assertTrue(report.analyzed(),report.reason());
        assertTrue(report.intervals().stream().anyMatch(i->i.region().equals("back")&&i.start()>=.49&&i.end()==1));
        assertTrue(report.intervals().stream().anyMatch(i->i.region().equals("hand")&&i.end()==1));
        assertTrue(report.segments().stream().filter(s->s.region().equals("foot")&&s.start()>=.5).allMatch(s->s.contact()==Contact.CLEAR));
    }
    @Test void airborneCarriedUnknownAndProxyNeverProduceLockableSupport() {
        var rig=rig();var clip=clip(rig,Map.of("root",List.of(key(0,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO))));
        var p=point("sole",v(0,0,0),"foot");
        var s=surface(rig,region("foot",p),new Region("proxy",Evidence.JOINT_PROXY,List.of(p)));
        var report=analyze(rig,clip,s,options(List.of(new Window(0,.25,Phase.AIRBORNE),
                new Window(.25,.5,Phase.CARRIED),new Window(.75,1,Phase.GROUND_ALLOWED))));
        assertTrue(report.analyzed(),report.reason());
        assertTrue(report.segments().stream().filter(x->x.start()<.5).allMatch(x->x.contact()==Contact.EXCLUDED));
        assertTrue(report.segments().stream().filter(x->x.start()>=.5&&x.end()<=.75).allMatch(x->x.contact()==Contact.UNCONFIRMED));
        assertEquals(List.of(new Interval("foot",Contact.STATIONARY,.75,1)),report.intervals());
    }
    @Test void sourceStationaryVersusTargetSlideFloatAndPenetration() {
        var rig=rig();var s=surface(rig,region("foot",point("sole",v(0,0,0),"foot")));
        var original=analyze(rig,clip(rig,Map.of("root",List.of(key(0,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO)))),s,ground());
        assertEquals(List.of(new Interval("foot",Contact.STATIONARY,0,1)),original.intervals());
        for(var entry:Map.of(Difference.TARGET_SLIDE,v(1,0,0),Difference.TARGET_CLEARANCE,v(0,.25f,0),
                Difference.TARGET_PENETRATION,v(0,-.25f,0)).entrySet()){
            var start=entry.getKey()==Difference.TARGET_SLIDE?SkeletonVec3.ZERO:entry.getValue();
            var target=analyze(rig,clip(rig,Map.of("root",List.of(key(0,start),key(1,entry.getValue())))),s,ground());
            var comparison=compare(original,target,Map.of("foot","foot"));
            assertTrue(comparison.comparable(),comparison.reason());
            assertFalse(comparison.mismatches().isEmpty());
            assertTrue(comparison.mismatches().stream().allMatch(m->m.difference()==entry.getKey()));
        }
        assertFalse(compare(original,original,Map.of("foot","unknown")).comparable());
    }
    @Test void changingLowestVertexDoesNotInventContactAndPenetrationBlocksIntervals() {
        var rig=rig();
        var changing=clip(rig,Map.of(
                "foot",List.of(key(0,SkeletonVec3.ZERO),key(.05f,v(0,1,0)),key(1,v(0,1,0))),
                "hand",List.of(key(0,v(0,1,0)),key(.05f,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO))));
        var s=surface(rig,region("support",point("a",v(0,0,0),"foot"),point("b",v(0,0,0),"hand")));
        var report=analyze(rig,changing,s,ground());
        assertTrue(report.analyzed(),report.reason());
        assertEquals(Contact.TRANSITION,report.segments().get(0).contact());
        assertNull(report.segments().get(0).contactPoint());
        assertEquals(0,report.segments().get(0).minimumHeight(),1e-5);
        assertTrue(report.intervals().stream().noneMatch(i->i.start()==0));
        var staticClip=clip(rig,Map.of("root",List.of(key(0,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO))));
        var penetration=surface(rig,region("support",point("a",v(0,0,0),"foot"),point("b",v(0,-.1f,0),"foot")));
        var bad=analyze(rig,staticClip,penetration,ground());
        assertTrue(bad.segments().stream().allMatch(Segment::penetrating));
        assertTrue(bad.intervals().isEmpty());
    }
    @Test void genericManyLimbsAndMalformedGeometryAreBoundedAndFailClosed() {
        var bones=new ArrayList<SkeletonProfile.Bone>();bones.add(bone(0,"root",null,0,0,0));
        var vertices=new ArrayList<Point>();
        for(int i=0;i<8;i++){
            bones.add(bone(i+1,"limb"+i,"root",i,0,0));
            vertices.add(point("v"+i,v(i,0,0),"limb"+i));
        }
        var rig=SkeletonProfile.of(bones);
        var clip=clip(rig,Map.of("root",List.of(key(0,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO))));
        var surface=Surface.byDominantJoint(rig.fingerprint(),vertices);
        assertEquals(8,analyze(rig,clip,surface,ground()).intervals().size());
        var wrong=surface(rig,region("bad",point("bad",v(0,0,0),"missing")));
        assertEquals(Status.INVALID_INPUT,analyze(rig,clip,wrong,ground()).status());
        var oversized=new PoseRetargeter.Clip(rig.fingerprint(),1000,Map.of("root",List.of(key(0,SkeletonVec3.ZERO))));
        assertEquals(Status.BUDGET_EXCEEDED,analyze(rig,oversized,surface,ground()).status());
        assertThrows(IllegalArgumentException.class,()->new Point("bad",v(0,0,0),Map.of("root",.5)));
        assertThrows(IllegalArgumentException.class,()->options(List.of(new Window(0,.6,Phase.CARRIED),new Window(.5,1,Phase.GROUND_ALLOWED))));
        var incomplete=clip(rig,Map.of("root",List.of(key(.25f,SkeletonVec3.ZERO),key(1,SkeletonVec3.ZERO))));
        assertEquals(Status.INVALID_INPUT,analyze(rig,incomplete,surface,ground()).status());
    }
}
