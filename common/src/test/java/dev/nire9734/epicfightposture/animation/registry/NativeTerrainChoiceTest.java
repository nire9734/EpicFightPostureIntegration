package dev.nire9734.epicfightposture.animation.registry;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.Status.*;
import static dev.nire9734.epicfightposture.animation.registry.NativeTerrainChoice.Outcome.*;

class NativeTerrainChoiceTest {
    private static final NativeTerrainChoice.Check SAFE=new NativeTerrainChoice.Check(SAFE_SNAPSHOT,SAFE_SNAPSHOT);
    private static final NativeTerrainChoice.Check CLIFF=new NativeTerrainChoice.Check(UNSUPPORTED,null);
    private static final NativeTerrainChoice.Check RISK=new NativeTerrainChoice.Check(SAFE_SNAPSHOT,UNSUPPORTED);
    private static final NativeTerrainChoice.Check UNKNOWN=new NativeTerrainChoice.Check(UNKNOWN_TRAJECTORY,null);
    @Test void keepsSafeNative(){
        assertEquals(new NativeTerrainChoice.Decision(NATIVE,0),NativeTerrainChoice.select(SAFE,List.of(SAFE)));
    }
    @Test void slidesToSafeNativeApprovedCandidate(){
        assertEquals(new NativeTerrainChoice.Decision(ALTERNATIVE,2),NativeTerrainChoice.select(CLIFF,List.of(CLIFF,SAFE)));
    }
    @Test void prioritizesBetterRootHintBeforeOtherCandidates(){
        assertEquals(new NativeTerrainChoice.Decision(ALTERNATIVE,2),NativeTerrainChoice.select(RISK,List.of(RISK,SAFE)));
    }
    @Test void doesNotRejectOrMoveBasedOnUnverifiedHintAlone(){
        assertEquals(new NativeTerrainChoice.Decision(NATIVE_UNVERIFIED,0),NativeTerrainChoice.select(RISK,List.of(RISK)));
    }
    @Test void refusesProvenUnsafeWhenNoSafePlacement(){
        assertEquals(new NativeTerrainChoice.Decision(REJECTED,-1),NativeTerrainChoice.select(CLIFF,List.of(CLIFF,UNKNOWN)));
    }
    @Test void unavailableOriginalIsNotCertified(){
        assertEquals(new NativeTerrainChoice.Decision(NATIVE_UNVERIFIED,0),NativeTerrainChoice.select(UNKNOWN,List.of(CLIFF)));
    }
    @Test void canRecoverNativeNullOnlyWithSafeAlternative(){
        assertEquals(new NativeTerrainChoice.Decision(ALTERNATIVE,1),NativeTerrainChoice.select(null,List.of(SAFE)));
        assertEquals(new NativeTerrainChoice.Decision(REJECTED,-1),NativeTerrainChoice.select(null,List.of(UNKNOWN)));
    }
    @Test void noRootHintKeepsSafePlacement(){
        var noHint=new NativeTerrainChoice.Check(SAFE_SNAPSHOT,null);
        assertEquals(new NativeTerrainChoice.Decision(NATIVE,0),NativeTerrainChoice.select(noHint,List.of(SAFE)));
    }
}
