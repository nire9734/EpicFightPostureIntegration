package dev.nire9734.epicfightposture.animation.registry;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EpicFightClipAdapterTest {
    private static JointTransform identity(){return JointTransform.fromPrimitives(0,0,0,0,0,0,1,1,1,1);}
    private static AnimationClip one(JointTransform transform) {
        var clip=new AnimationClip();
        clip.addJointTransform("arm",new TransformSheet(List.of(new Keyframe(0,transform),new Keyframe(1,identity()))));
        clip.setClipTime(1);
        return clip;
    }
    @Test void nativeClipPreviewIsDetachedAndRejectsAuxiliaryEntries() {
        var plan=PoseRetargeterTest.plan(Math.PI/2,1);
        var original=one(JointTransform.fromPrimitives(1,0,0,0,0,0,1,1,1,1));
        var inspected=EpicFightClipAdapter.inspect(plan.sourceFingerprint(),original);
        assertTrue(inspected.available(),inspected.reason());
        assertEquals(1f,inspected.clip().tracks().get("arm").get(0).translation().x());
        var result=EpicFightClipAdapter.convert(plan,plan.sourceFingerprint(),original);
        assertTrue(result.previewReady(),result.reason());
        var preview=EpicFightClipAdapter.materializePreview(result);
        assertNotSame(original,preview);
        assertEquals(1f,preview.getClipTime());
        var keys=preview.getJointTransforms().get("arm").getKeyframes();
        assertEquals(2,keys.length);assertEquals(1f,keys[1].time());
        assertEquals(-1f,keys[0].transform().translation().y,1e-5);
        assertEquals(1f,original.getJointTransforms().get("arm").getKeyframes()[0].transform().translation().x,1e-5);
        var auxiliary=identity();
        auxiliary.jointLocal(identity(),OpenMatrix4f::mul);
        var rejected=EpicFightClipAdapter.convert(plan,plan.sourceFingerprint(),one(auxiliary));
        assertFalse(EpicFightClipAdapter.inspect(plan.sourceFingerprint(),one(auxiliary)).available());
        assertEquals(PoseRetargeter.Status.UNSUPPORTED_TRANSFORM,rejected.status());
        assertNull(rejected.clip());
        assertThrows(IllegalArgumentException.class,()->EpicFightClipAdapter.materializePreview(rejected));
    }
    @Test void installedBipedGuardBreakCanProduceAnEndermanPreview() throws Exception {
        var source=EpicFightSkeletonMatchTest.read("biped");var target=EpicFightSkeletonMatchTest.read("enderman");
        var build=RetargetPlan.prepare(source,target);
        assertTrue(build.ready(),build.reason());
        var clip=loadRawBipedGuardBreak(source);float duration=clip.getClipTime();
        var result=EpicFightClipAdapter.convert(build.plan(),source.fingerprint(),clip);
        assertTrue(result.previewReady(),result.reason());
        assertEquals(target.fingerprint(),result.clip().skeleton());
        assertEquals(20,result.clip().tracks().size());
        assertEquals(154,result.clip().tracks().values().stream().mapToInt(List::size).sum());
        assertFalse(result.clip().tracks().containsKey("Head_Top"));
        assertTrue(result.reviews().contains(PoseRetargeter.Review.ROOT_MOTION));
        assertEquals(duration,EpicFightClipAdapter.materializePreview(result).getClipTime());
    }
    static AnimationClip loadRawBipedGuardBreak(SkeletonProfile source) throws Exception {
        Map<String,OpenMatrix4f> inverse=new HashMap<>();
        for(var b:source.bones()) {
            float[] flat=new float[16];
            for(int i=0;i<16;i++)flat[i]=b.bindLocal().get(i);
            inverse.put(b.name(),OpenMatrix4f.invert(OpenMatrix4f.load(new OpenMatrix4f(),flat),null));
        }
        var clip=new AnimationClip();float duration=0;int count=0;
        try(var stream=EpicFightClipAdapterTest.class.getResourceAsStream("/assets/epicfight/animmodels/animations/biped/skill/guard_break1.json")) {
            assertNotNull(stream);
            var tracks=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("animation");
            for(var raw:tracks) {
                var track=raw.getAsJsonObject();String name=track.get("name").getAsString();
                var times=track.getAsJsonArray("time");var matrices=track.getAsJsonArray("transform");
                assertEquals(times.size(),matrices.size());assertNotNull(inverse.get(name));
                List<Keyframe> keys=new ArrayList<>();
                for(int i=0;i<times.size();i++) {
                    var matrix=matrices.get(i).getAsJsonArray();
                    float[] rows=new float[16];
                    for(int k=0;k<16;k++)rows[k]=matrix.get(k).getAsFloat();
                    // Raw fixture: same coordinate basis for bind and animation; the
                    // loader's shared root-coordinate change cancels in inverse(bind)*key.
                    var local=OpenMatrix4f.load(new OpenMatrix4f(),rows).transpose();
                    var delta=OpenMatrix4f.mul(inverse.get(name),local,null);
                    float t=times.get(i).getAsFloat();duration=Math.max(duration,t);
                    keys.add(new Keyframe(t,JointTransform.fromMatrix(delta)));count++;
                }
                clip.addJointTransform(name,new TransformSheet(keys));
            }
        }
        clip.setClipTime(duration);
        assertEquals(20,clip.getJointTransforms().size());assertEquals(154,count);assertEquals(2f,duration);
        return clip;
    }
}
