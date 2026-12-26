package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionExecutorTailPolicyTest {
    @Test void noReleaseUntilExactCompletionAndSingleRemoval(){
        var p=new ExecutionExecutorTailPolicy(100,112);
        assertFalse(p.observe(176,36,true,true));
        p.complete();
        assertTrue(p.observe(177,35,true,true));
        p.released();
        assertTrue(p.isReleased());
        assertFalse(p.observe(178,34,true,true));
    }
    @Test void interruptionOrUnknownEndDoesNotRelease(){
        var p=new ExecutionExecutorTailPolicy(0,100);
        assertFalse(p.observe(70,30,true,true));
        assertFalse(p.observe(99,1,true,true));
        assertFalse(p.observe(100,0,false,false));
        p.complete();
        assertFalse(p.observe(101,1,true,true));
    }
    @Test void effectRenewalOrReplacementCannotBeRemoved(){
        var p=new ExecutionExecutorTailPolicy(0,112);
        assertFalse(p.observe(75,37,true,true));
        p.complete();
        assertFalse(p.observe(76,50,true,true));
        assertTrue(p.invalid());
        var replacement=new ExecutionExecutorTailPolicy(0,112);
        replacement.complete();
        assertFalse(replacement.observe(76,36,false,true));
        var amplifier=new ExecutionExecutorTailPolicy(0,112);
        amplifier.complete();
        assertFalse(amplifier.observe(76,36,true,false));
    }
    @Test void clockAndDurationBudgetFailClosed(){
        var p=new ExecutionExecutorTailPolicy(100,112);
        p.complete();
        assertFalse(p.observe(99,112,true,true));
        var stalled=new ExecutionExecutorTailPolicy(0,112);
        stalled.complete();
        assertFalse(stalled.observe(77,100,true,true));
        var ordering=new ExecutionExecutorTailPolicy(0,112);
        ordering.complete();
        assertTrue(ordering.observe(77,36,true,true)); // one tick ordering difference
    }
}
