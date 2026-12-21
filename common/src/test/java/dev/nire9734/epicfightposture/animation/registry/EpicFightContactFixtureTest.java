package dev.nire9734.epicfightposture.animation.registry;

import com.google.gson.JsonParser;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Installed EF raw mesh/bind/animation fixtures only; no redistribution and no live terrain. */
class EpicFightContactFixtureTest {
    private static Surface readSurface(String model,SkeletonProfile skeleton) throws Exception {
        try(var stream=EpicFightContactFixtureTest.class.getResourceAsStream("/assets/epicfight/animmodels/entity/"+model+".json")){
            assertNotNull(stream);
            var data=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            var mesh=data.getAsJsonObject("vertices");
            var positions=mesh.getAsJsonObject("positions").getAsJsonArray("array");
            var counts=mesh.getAsJsonObject("vcounts").getAsJsonArray("array");
            var weights=mesh.getAsJsonObject("weights").getAsJsonArray("array");
            var indices=mesh.getAsJsonObject("vindices").getAsJsonArray("array");
            var joints=data.getAsJsonObject("armature").getAsJsonArray("joints");
            assertEquals(counts.size()*3,positions.size());
            List<Point> points=new ArrayList<>();int cursor=0;
            for(int i=0;i<counts.size();i++){
                Map<String,Double> ws=new TreeMap<>();
                int count=counts.get(i).getAsInt();
                for(int k=0;k<count;k++){
                    var joint=joints.get(indices.get(cursor++).getAsInt()).getAsString();
                    double weight=weights.get(indices.get(cursor++).getAsInt()).getAsDouble();
                    if(weight>0)ws.merge(joint,weight,Double::sum);
                }
                points.add(new Point("v"+i,new SkeletonVec3(positions.get(i*3).getAsFloat(),
                        positions.get(i*3+1).getAsFloat(),positions.get(i*3+2).getAsFloat()),ws));
            }
            assertEquals(indices.size(),cursor);
            return Surface.byDominantJoint(skeleton.fingerprint(),points);
        }
    }
    @Test void actualMeshSurfacesCanBeAnalyzedForBipedAndEndermanWithUnknownIntent() throws Exception {
        var source=EpicFightSkeletonMatchTest.read("biped");var target=EpicFightSkeletonMatchTest.read("enderman");
        var raw=EpicFightClipAdapterTest.loadRawBipedGuardBreak(source);
        var inspected=EpicFightClipAdapter.inspect(source.fingerprint(),raw);
        assertTrue(inspected.available(),inspected.reason());
        var build=RetargetPlan.prepare(source,target);
        assertTrue(build.ready(),build.reason());
        var converted=PoseRetargeter.convert(build.plan(),inspected.clip());
        assertTrue(converted.previewReady(),converted.reason());
        var a=readSurface("biped",source);var b=readSurface("enderman",target);
        assertEquals(260,a.regions().stream().mapToInt(r->r.points().size()).sum());
        assertEquals(138,b.regions().stream().mapToInt(r->r.points().size()).sum());
        // Raw fixture uses Z-up. Ground intent not supplied by an authoritative source.
        var options=new Options(new Plane(new SkeletonVec3(0,0,1),0),60,.025,.1,.1,.1,List.of());
        var ra=analyze(source,inspected.clip(),a,options);var rb=analyze(target,converted.clip(),b,options);
        assertTrue(ra.analyzed(),ra.reason());assertTrue(rb.analyzed(),rb.reason());
        assertTrue(ra.intervals().isEmpty());assertTrue(rb.intervals().isEmpty());
        assertTrue(ra.segments().stream().allMatch(s->s.contact()==Contact.UNCONFIRMED));
        assertTrue(rb.segments().stream().allMatch(s->s.contact()==Contact.UNCONFIRMED));
        assertTrue(ra.segments().stream().allMatch(s->Double.isFinite(s.minimumHeight())));
        assertTrue(rb.segments().stream().allMatch(s->Double.isFinite(s.minimumHeight())));
        Map<String,String> corresponding=new TreeMap<>();
        for(var r:a.regions()){
            var binding=build.plan().bindings().get(r.id());
            if(binding!=null&&b.regions().stream().anyMatch(t->t.id().equals(binding.targetJoint())))
                corresponding.put(r.id(),binding.targetJoint());
        }
        assertFalse(corresponding.isEmpty());
        var comparison=compare(ra,rb,corresponding);
        assertTrue(comparison.comparable(),comparison.reason());assertTrue(comparison.mismatches().isEmpty());
        // Actual raw assets lack authoritative contact intent and semantic point
        // mapping. A proposed mesh point correspondence alone must not authorize
        // even a detached correction.
        var selected=corresponding.entrySet().iterator().next();
        var ar=a.regions().stream().filter(r->r.id().equals(selected.getKey())).findFirst().orElseThrow();
        var br=b.regions().stream().filter(r->r.id().equals(selected.getValue())).findFirst().orElseThrow();
        var anchor=new ContactCorrection.Anchor(ar.id(),ar.points().get(0).id(),br.id(),br.points().get(0).id());
        var correction=ContactCorrection.correct(source,inspected.clip(),a,target,converted.clip(),b,options,
                List.of(anchor),new ContactCorrection.Limits(.3,3,3,.02,.025,.1,List.of()));
        assertEquals(ContactCorrection.Outcome.NO_TRUSTED_SUPPORT,correction.outcome());
        assertNull(correction.curve());
    }
    @Test void plainForwardKinematicsMatchesNativeEfAtInterpolatedTime() {
        var skeleton=SkeletonProfile.of(List.of(
                new SkeletonProfile.Bone(0,"root",null,List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,2f,0f,1f)),
                new SkeletonProfile.Bone(1,"tip","root",List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,1f,0f,0f,1f))));
        var nativeClip=new yesman.epicfight.api.animation.AnimationClip();
        for(String name:List.of("root","tip")){
            var a=yesman.epicfight.api.animation.JointTransform.fromPrimitives(0,0,0,0,0,0,1,1,1,1);
            float h=(float)Math.sqrt(.5);
            var b=yesman.epicfight.api.animation.JointTransform.fromPrimitives(1,.2f,0,0,0,h,h,1.2f,1,1);
            nativeClip.addJointTransform(name,new yesman.epicfight.api.animation.TransformSheet(List.of(
                    new yesman.epicfight.api.animation.Keyframe(0,a),new yesman.epicfight.api.animation.Keyframe(1,b))));
        }
        nativeClip.setClipTime(1);
        var inspection=EpicFightClipAdapter.inspect(skeleton.fingerprint(),nativeClip);
        assertTrue(inspection.available(),inspection.reason());
        float time=.35f;
        var sampled=new ContactPoseSampler(skeleton,inspection.clip()).sample(time);
        Map<String,yesman.epicfight.api.utils.math.OpenMatrix4f> actual=new HashMap<>();
        var ordered=skeleton.bones().stream().sorted(Comparator.comparingInt(SkeletonProfile.Bone::id)).toList();
        for(var bone:ordered) {
            float[] arr=new float[16];for(int i=0;i<16;i++)arr[i]=bone.bindLocal().get(i);
            var bind=yesman.epicfight.api.utils.math.OpenMatrix4f.load(new yesman.epicfight.api.utils.math.OpenMatrix4f(),arr);
            var joint=new yesman.epicfight.api.animation.Joint(bone.name(),bone.id(),bind);
            var parent=bone.parent()==null?new yesman.epicfight.api.utils.math.OpenMatrix4f():actual.get(bone.parent());
            var m=nativeClip.getJointTransforms().get(bone.name()).getInterpolatedTransform(time).getAnimationBoundMatrix(joint,parent);
            actual.put(bone.name(),m);
            var f=sampled.get(bone.name());
            assertEquals(m.m30,f.position().x(),1e-5);assertEquals(m.m31,f.position().y(),1e-5);assertEquals(m.m32,f.position().z(),1e-5);
            assertEquals(m.m00,f.basis().x().x(),1e-5);assertEquals(m.m01,f.basis().x().y(),1e-5);assertEquals(m.m02,f.basis().x().z(),1e-5);
            assertEquals(m.m10,f.basis().y().x(),1e-5);assertEquals(m.m11,f.basis().y().y(),1e-5);assertEquals(m.m12,f.basis().y().z(),1e-5);
            assertEquals(m.m20,f.basis().z().x(),1e-5);assertEquals(m.m21,f.basis().z().y(),1e-5);assertEquals(m.m22,f.basis().z().z(),1e-5);
        }
    }
    @Test void actualSpiderAndDragonSurfaceInventoryNeedsNoHumanoidRule() throws Exception {
        for(var model:List.of("spider","dragon")){
            var skeleton=EpicFightSkeletonMatchTest.read(model);var surface=readSurface(model,skeleton);
            assertEquals(model.equals("spider")?88:520,surface.regions().stream().mapToInt(r->r.points().size()).sum());
            assertTrue(surface.regions().size()>4);
        }
    }
}

