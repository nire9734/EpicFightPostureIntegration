package dev.nire9734.epicfightposture.animation.registry;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonMatcher.Status.*;

/** Read the installed EF dependency's bind JSON; do not vendor its assets.
 * This is a raw model fixture test, not the live EF loader or playback pipeline.
 */
class EpicFightSkeletonMatchTest {
    private static SkeletonProfile read(String model) throws Exception {
        String path="/assets/epicfight/animmodels/entity/"+model+".json";
        try(var stream=EpicFightSkeletonMatchTest.class.getResourceAsStream(path)) {
            assertNotNull(stream,path);
            var armature=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("armature");
            List<String> ids=new ArrayList<>();
            armature.getAsJsonArray("joints").forEach(j->ids.add(j.getAsString()));
            List<SkeletonProfile.Bone> bones=new ArrayList<>();
            capture(armature.getAsJsonArray("hierarchy").get(0).getAsJsonObject(),null,ids,bones);
            assertEquals(ids.size(),bones.size(),model);
            return SkeletonProfile.of(bones);
        }
    }
    private static void capture(JsonObject joint,String parent,List<String> ids,List<SkeletonProfile.Bone> bones) {
        var raw=joint.getAsJsonArray("transform");
        assertEquals(16,raw.size());
        // JSON rows -> EF matrix field order. The actual loader also changes the root
        // coordinate basis; these raw-fixture comparisons use the shared source basis.
        List<Float> local=new ArrayList<>();
        for(int column=0;column<4;column++)for(int row=0;row<4;row++)
            local.add(raw.get(row*4+column).getAsFloat());
        String name=joint.get("name").getAsString();
        bones.add(new SkeletonProfile.Bone(ids.indexOf(name),name,parent,local));
        if(joint.has("children"))joint.getAsJsonArray("children").forEach(child->
                capture(child.getAsJsonObject(),name,ids,bones));
    }
    private static SkeletonMatcher.Match compare(SkeletonProfile a,SkeletonProfile b) {
        return SkeletonMatcher.compare(SkeletonFeatures.of(a),SkeletonFeatures.of(b));
    }
    @Test void actualReferenceRigsHaveDistinctStructuralSignatures() throws Exception {
        Map<String,Integer> expected=Map.of("biped",20,"enderman",21,"vex",17,"iron_golem",15,"spider",11,"dragon",38);
        Set<String> signatures=new HashSet<>();
        for(var entry:expected.entrySet()) {
            var profile=read(entry.getKey());var features=SkeletonFeatures.of(profile);
            assertEquals(entry.getValue().intValue(),features.jointCount(),entry.getKey());
            assertTrue(features.geometryValid(),entry.getKey());
            assertTrue(signatures.add(features.topology()),entry.getKey());
            assertEquals(EXACT_BIND,compare(profile,profile).status(),entry.getKey());
        }
        assertEquals(STRUCTURE_MISMATCH,compare(read("biped"),read("vex")).status());
        assertEquals(STRUCTURE_MISMATCH,compare(read("biped"),read("spider")).status());
        assertEquals(STRUCTURE_MISMATCH,compare(read("spider"),read("dragon")).status());
        var forward=compare(read("biped"),read("enderman"));
        assertEquals(EXTRA_TARGET_JOINTS,forward.status());
        assertEquals(1,forward.unmatchedTarget());
        assertEquals(MISSING_SOURCE_JOINTS,compare(read("enderman"),read("biped")).status());
    }
    @Test void endermanReferenceRanksAboveBipedForEndermanProportions() throws Exception {
        var biped=read("biped");var enderman=read("enderman");
        List<SkeletonProfile.Bone> altered=new ArrayList<>();
        for(var bone:enderman.bones()) {
            var m=new ArrayList<>(bone.bindLocal());
            for(int i=12;i<=14;i++)m.set(i,m.get(i)*1.2f);
            altered.add(new SkeletonProfile.Bone(bone.id(),bone.name(),bone.parent(),m));
        }
        var target=SkeletonProfile.of(altered);
        assertNotEquals(enderman.fingerprint(),target.fingerprint());
        var a=compare(enderman,target);var b=compare(biped,target);
        assertEquals(FULL_TOPOLOGY,a.status());
        assertEquals(EXTRA_TARGET_JOINTS,b.status());
        assertTrue(a.score()>b.score());
    }
}
