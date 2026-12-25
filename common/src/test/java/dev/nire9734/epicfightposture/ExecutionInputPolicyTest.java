package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.ExecutionInputPolicy.*;

class ExecutionInputPolicyTest {
    @Test void nonSharedOrGuiAlwaysOriginal(){
        assertEquals(Route.ORIGINAL,decide(false,true,true,true,true,true));
        assertEquals(Route.ORIGINAL,decide(true,false,true,true,true,true));
    }
    @Test void ordinaryClickAndUnknownTargetStayOriginal(){
        assertEquals(Route.ORIGINAL,decide(true,true,false,true,false,false));
        assertEquals(Route.ORIGINAL,decide(true,true,false,false,true,true));
    }
    @Test void nativeOrderAndActiveExecution(){
        assertEquals(Route.EXECUTION,decide(true,true,false,true,true,false));
        assertEquals(Route.ASSASSINATION,decide(true,true,false,true,true,true));
        assertEquals(Route.ACTIVE_EXECUTION,decide(true,true,true,false,false,false));
    }
    @Test void replyRequiresIdentityFreshnessAndPositiveResult(){
        assertTrue(freshReply(116,100,true,true,true));
        assertFalse(freshReply(117,100,true,true,true));
        assertFalse(freshReply(99,100,true,true,true));
        assertFalse(freshReply(100,100,false,true,true));
        assertFalse(freshReply(100,100,true,false,true));
        assertFalse(freshReply(100,100,true,true,false));
    }
}
