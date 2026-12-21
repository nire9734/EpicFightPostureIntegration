package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PreviewPoseClipTest {
    @Test void registeredAssetFixtureProducesRealEpicFightPosesWithoutMutatingSource() throws Exception {
        var source = EpicFightSkeletonMatchTest.read("biped");
        var target = EpicFightSkeletonMatchTest.read("enderman");
        var raw = EpicFightClipAdapterTest.loadRawBipedGuardBreak(source);
        var initial = EpicFightClipAdapter.inspect(source.fingerprint(), raw).clip();
        var adapted = PreviewPoseClip.prepare(source,target,raw,true);
        var original = PreviewPoseClip.prepare(source,target,raw,false);
        assertEquals(target.fingerprint(),adapted.fingerprint());
        assertEquals(raw.getClipTime(),adapted.seconds());
        assertEquals(20,adapted.sample(.5f).getJointTransformData().size());
        assertEquals(20,original.sample(.5f).getJointTransformData().size());
        assertNotSame(adapted.sample(.5f),adapted.sample(.5f));
        assertEquals(initial,EpicFightClipAdapter.inspect(source.fingerprint(),raw).clip());
        assertThrows(IllegalArgumentException.class,()->adapted.sample(Float.NaN));
        assertThrows(IllegalArgumentException.class,()->adapted.sample(adapted.seconds()+1));
    }
}
