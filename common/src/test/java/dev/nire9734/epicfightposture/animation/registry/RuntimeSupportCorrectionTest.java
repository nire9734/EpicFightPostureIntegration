package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.*;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeSupportCorrectionTest {
    private static Segment segment(double start,double end,String point,Phase phase,boolean penetrating){
        return new Segment(start,end,"Knee",Evidence.MESH_SURFACE,phase,Contact.UNCONFIRMED,0,0,.05,
                point,null,null,null,null,penetrating);
    }
    private static Result evidence(List<Segment> segments){
        return new Result(Status.ANALYZED,"test",1,new Options(new Plane(new SkeletonVec3(0,1,0),0),
                20,.035,.12,.20,.10,List.of()),segments,List.of(),"test");
    }
    @Test void onlyContinuousSameMaterialPointIsCandidate(){
        var result=RuntimeSupportCorrection.candidates(evidence(List.of(
                segment(0,.05,"a",Phase.UNKNOWN,false),segment(.05,.15,"a",Phase.UNKNOWN,false),
                segment(.15,.20,"b",Phase.UNKNOWN,false),segment(.20,.25,"b",Phase.CARRIED,false),
                segment(.25,.40,"a",Phase.AIRBORNE,false),segment(.40,.60,"a",Phase.UNKNOWN,true))));
        assertEquals(1,result.size());
        assertEquals("Knee",result.get(0).region());
        assertEquals(0,result.get(0).start(),1e-9);
        assertEquals(.15,result.get(0).end(),1e-9);
        assertEquals(0,result.get(0).weight(.15),1e-9);
    }
    @Test void guardCanLowerButCannotIntroducePenetration(){
        var support=List.of(new RuntimeSupportCorrection.Candidate("Back","a",0,1));
        assertEquals(-.06,RuntimeSupportCorrection.offset(support,.5,Map.of("Back",.06),.06,false,1),1e-9);
        assertEquals(-.01,RuntimeSupportCorrection.offset(support,.5,Map.of("Back",.06),.01,false,1),1e-9);
        assertEquals(0,RuntimeSupportCorrection.offset(support,.5,Map.of("Back",.06),-.01,false,1),1e-9);
        assertEquals(.03,RuntimeSupportCorrection.offset(support,.5,Map.of("Back",-.03),-.03,false,1),1e-9);
    }
    @Test void pairedNeverLowersAndRejectsLargeCorrections(){
        var support=List.of(new RuntimeSupportCorrection.Candidate("Hand","a",0,1));
        assertEquals(0,RuntimeSupportCorrection.offset(support,.5,Map.of("Hand",.03),.03,true,1),1e-9);
        assertEquals(.02,RuntimeSupportCorrection.offset(support,.5,Map.of("Hand",-.02),-.02,true,1),1e-9);
        assertEquals(0,RuntimeSupportCorrection.offset(support,.5,Map.of("Hand",-.06),-.06,true,1),1e-9);
        assertEquals(0,RuntimeSupportCorrection.offset(support,.5,Map.of("Foot",-.02),-.02,true,1),1e-9);
        assertEquals(0,RuntimeSupportCorrection.offset(support,0,Map.of("Hand",-.02),-.02,true,1),1e-9);
        assertEquals(0,RuntimeSupportCorrection.offset(support,.5,Map.of("Hand",-.02),Double.NaN,true,1),1e-9);
    }
}
