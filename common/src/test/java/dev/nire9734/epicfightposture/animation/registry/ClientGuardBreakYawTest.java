package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import static org.junit.jupiter.api.Assertions.*;

class ClientGuardBreakYawTest {
    private static OpenMatrix4f matrix(float partial,float previous,float yaw,float scale){
        return MathUtils.getModelMatrixIntegral(0,0,0,0,0,0,0,0,previous,yaw,partial,scale,scale,scale);
    }

    @Test void bodyOscillationUsesEntityYawAndKeepsBabyScale(){
        for(float scale:new float[]{1F,.5F}){
            var original=matrix(.5F,99.84375F,122.625F,scale);
            var result=ClientGuardBreakYaw.matrix(original,.5F,99.84375F,122.625F,
                    99.84375F,99.84375F,scale);
            var expected=matrix(.5F,99.84375F,99.84375F,scale);
            assertNotSame(original,result);
            assertEquals(expected.m00,result.m00,1e-6F);
            assertEquals(expected.m02,result.m02,1e-6F);
            assertEquals(expected.m20,result.m20,1e-6F);
            assertEquals(expected.m22,result.m22,1e-6F);
            assertEquals(scale,result.m11,1e-6F);
            assertEquals(matrix(.5F,99.84375F,122.625F,scale).m00,original.m00,1e-6F);
        }
    }

    @Test void wrapAroundAndForeignMatrixAreHandledWithoutMutation(){
        var body=matrix(.5F,0,90,1);
        var actual=ClientGuardBreakYaw.matrix(body,.5F,0,90,179,-179,1);
        assertEquals(matrix(.5F,179,-179,1).m00,actual.m00,1e-6F);
        body.m30=2F;
        assertSame(body,ClientGuardBreakYaw.matrix(body,.5F,0,90,179,-179,1));
        assertSame(body,ClientGuardBreakYaw.matrix(body,Float.NaN,0,90,179,-179,1));
        var stable=matrix(.5F,10,20,1);
        assertSame(stable,ClientGuardBreakYaw.matrix(stable,.5F,10,20,10,20,1));
    }
}
