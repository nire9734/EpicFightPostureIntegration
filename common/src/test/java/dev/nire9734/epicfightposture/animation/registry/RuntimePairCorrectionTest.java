package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.List;
import static dev.nire9734.epicfightposture.animation.registry.SkeletonFeatures.Vec;
import static org.junit.jupiter.api.Assertions.*;

class RuntimePairCorrectionTest {
    private static RuntimePairCorrection.Anchor a(String joint,double ref,double target,double dy){
        return new RuntimePairCorrection.Anchor(joint,new Vec(ref,0,0),new Vec(target,dy,0));
    }
    @Test void preservesReferenceSeparationWithBoundedHorizontalFit(){
        var chosen=RuntimePairCorrection.solve(List.of(a("Head",.03,.13,0)),1).orElseThrow();
        assertEquals("Head",chosen.joint());
        assertEquals(-.025,chosen.shift().x(),1e-9);
        assertEquals(0,chosen.shift().y(),0);
        assertEquals(0,chosen.shift().z(),0);
        assertTrue(Math.abs(.13+chosen.shift().x()-.03)<.10);
    }
    @Test void fallsBackForGoodFitDistantOrAmbiguousAnchor(){
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.035,0)),1).isEmpty());
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.30,.40,0)),1).isEmpty());
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.13,0),a("Hand_L",.04,.14,0)),1).isEmpty());
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.13,.3)),1).isEmpty());
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.03,.12)),1).isEmpty());
    }
    @Test void phaseAndClipWeightsNeverForceContactOutsideNativeWindow(){
        assertEquals(0,RuntimePairCorrection.phaseWeight(.2,.3,.5));
        assertEquals(0,RuntimePairCorrection.phaseWeight(.3,.3,.5));
        assertEquals(1,RuntimePairCorrection.phaseWeight(.4,.3,.5),1e-9);
        assertEquals(0,RuntimePairCorrection.phaseWeight(.5,.3,.5));
        assertEquals(0,RuntimePairCorrection.phaseWeight(.3,.3,.3));
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.13,0)),0).isEmpty());
        assertTrue(RuntimePairCorrection.solve(List.of(a("Head",.03,.13,0)),Double.NaN).isEmpty());
        assertEquals(-.0125,RuntimePairCorrection.solve(List.of(a("Head",.03,.13,0)),.5).orElseThrow().shift().x(),1e-9);
    }
}
