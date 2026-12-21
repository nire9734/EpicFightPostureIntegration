package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.PoseRetargeter.*;

class PoseRetargeterTest {
    static SkeletonProfile rig(double angle,float size) {
        float c=(float)Math.cos(angle)*size,s=(float)Math.sin(angle)*size;
        return SkeletonProfile.of(List.of(
                new SkeletonProfile.Bone(0,"root",null,List.of(c,s,0f,0f,-s,c,0f,0f,0f,0f,size,0f,0f,0f,0f,1f)),
                new SkeletonProfile.Bone(1,"arm","root",List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,1f,0f,0f,1f))));
    }
    static RetargetPlan plan(double angle,float size) {
        var build=RetargetPlan.prepare(rig(0,1),rig(angle,size));
        assertTrue(build.ready(),build.reason());
        return build.plan();
    }
    private static Key key(float time,SkeletonVec3 p,SkeletonQuat q,SkeletonVec3 s){return new Key(time,p,q,s);}
    private static final SkeletonVec3 ONE=new SkeletonVec3(1,1,1);
    private static void vector(SkeletonVec3 v,double x,double y,double z){
        assertEquals(x,v.x(),1e-5);assertEquals(y,v.y(),1e-5);assertEquals(z,v.z(),1e-5);
    }
    @Test void rotatedBasisConjugatesRotationAndPermutesScaleWithoutChangingTiming() {
        var p=plan(Math.PI/2,2);
        float h=(float)Math.sqrt(.5);
        var q=new SkeletonQuat(h,0,0,h);var opposite=new SkeletonQuat(-h,0,0,-h);
        var input=new Clip(p.sourceFingerprint(),2,Map.of(
                "arm",List.of(key(0,new SkeletonVec3(1,0,0),q,new SkeletonVec3(2,3,4)),
                        key(2,SkeletonVec3.ZERO,opposite,ONE)),
                "root",List.of(key(0,new SkeletonVec3(1,0,0),SkeletonQuat.IDENTITY,ONE))));
        var result=convert(p,input);
        assertTrue(result.previewReady(),result.reason());
        assertEquals(p.targetFingerprint(),result.clip().skeleton());
        assertEquals(2f,result.clip().seconds());
        var arm=result.clip().tracks().get("arm");var root=result.clip().tracks().get("root");
        vector(arm.get(0).translation(),0,-1,0);
        vector(root.get(0).translation(),0,-.5,0);
        vector(arm.get(0).rotation().rotate(new SkeletonVec3(0,0,1)),-1,0,0);
        vector(arm.get(0).scale(),3,2,4);
        var a=arm.get(0).rotation();var b=arm.get(1).rotation();
        assertEquals(1,a.x()*b.x()+a.y()*b.y()+a.z()*b.z()+a.w()*b.w(),1e-5);
        assertEquals(List.of(0f,2f),arm.stream().map(Key::time).toList());
        assertTrue(result.reviews().containsAll(Set.of(Review.ROOT_MOTION,Review.BIND_AXIS_DIFFERENCE,
                Review.JOINT_LIMITS,Review.PLAYBACK_AND_EVENTS,Review.CONTACT_AND_PAIR)));
        vector(input.tracks().get("arm").get(0).translation(),1,0,0);
        assertThrows(UnsupportedOperationException.class,()->result.clip().tracks().clear());
        assertThrows(UnsupportedOperationException.class,()->arm.clear());
    }
    @Test void unsupportedShearAndUnmappedTracksReturnNoPartialPreview() {
        var p=plan(Math.PI/4,1);
        var ok=key(0,SkeletonVec3.ZERO,SkeletonQuat.IDENTITY,ONE);
        var shear=key(1,SkeletonVec3.ZERO,SkeletonQuat.IDENTITY,new SkeletonVec3(2,1,1));
        var result=convert(p,new Clip(p.sourceFingerprint(),2,Map.of("root",List.of(ok),"arm",List.of(ok,shear))));
        assertEquals(Status.UNSUPPORTED_SCALE,result.status());assertNull(result.clip());
        var unknown=convert(p,new Clip(p.sourceFingerprint(),2,Map.of("unknown",List.of(ok))));
        assertEquals(Status.UNMAPPED_TRACK,unknown.status());assertNull(unknown.clip());
        var nonpositive=convert(p,new Clip(p.sourceFingerprint(),2,Map.of("arm",List.of(key(0,
                SkeletonVec3.ZERO,SkeletonQuat.IDENTITY,new SkeletonVec3(1,0,1))))));
        assertEquals(Status.UNSUPPORTED_SCALE,nonpositive.status());assertNull(nonpositive.clip());
        assertTrue(convert(p,new Clip(p.sourceFingerprint(),2,Map.of("arm",List.of(ok)))).previewReady());
        assertThrows(IllegalArgumentException.class,()->checkedRotation(0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Clip(p.sourceFingerprint(),2,Map.of("arm",List.of(shear,ok))));
    }
}
