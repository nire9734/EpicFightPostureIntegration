package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.TerrainPathValidator.Status;

/** Pure decision policy: a raw motion hint is not a physical trajectory certificate. */
final class NativeTerrainChoice {
    record Check(Status placement, Status preview){
        boolean placementSafe(){return placement==Status.SAFE_SNAPSHOT;}
        boolean preferred(){return placementSafe()&&preview==Status.SAFE_SNAPSHOT;}
        boolean provenUnsafe(){
            return switch(placement){
                case COLLISION, FLUID, OBSTRUCTED, UNSUPPORTED, OUTSIDE_WORLD -> true;
                default -> false;
            };
        }
    }
    enum Outcome { NATIVE, ALTERNATIVE, REJECTED, NATIVE_UNVERIFIED }
    record Decision(Outcome outcome,int index){}
    // Candidate 0 is the existing native result. Alternatives are in
    // increasing angular displacement order. Negative index means no choice.
    static Decision select(Check nativeCheck,List<Check> alternatives){
        if(nativeCheck!=null && nativeCheck.placementSafe()
                && (nativeCheck.preview()==null||nativeCheck.preferred()))
            return new Decision(Outcome.NATIVE,0);
        for(int i=0;i<alternatives.size();i++)if(alternatives.get(i).preferred())
            return new Decision(Outcome.ALTERNATIVE,i+1);
        // A safe actual placement is a useful fallback only if the original
        // placement cannot be used. Never replace solely with a worse hint.
        if(nativeCheck!=null&&!nativeCheck.provenUnsafe()&&nativeCheck.placementSafe())
            return new Decision(Outcome.NATIVE_UNVERIFIED,0);
        for(int i=0;i<alternatives.size();i++)if(alternatives.get(i).placementSafe())
            return new Decision(Outcome.ALTERNATIVE,i+1);
        if(nativeCheck!=null&&!nativeCheck.provenUnsafe())
            return new Decision(Outcome.NATIVE_UNVERIFIED,0);
        return new Decision(Outcome.REJECTED,-1);
    }
    private NativeTerrainChoice(){}
}
