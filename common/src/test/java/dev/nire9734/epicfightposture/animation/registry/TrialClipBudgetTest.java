package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrialClipBudgetTest {
    @Test void boundsDistinctAttemptsEvenWithoutKeys(){
        var budget=new TrialClipBudget();
        for(int i=0;i<8;i++)assertTrue(budget.beginClip());
        assertFalse(budget.beginClip());
    }
    @Test void cumulativeWorkAndExactBoundary(){
        var budget=new TrialClipBudget();
        assertTrue(budget.beginClip());
        assertTrue(budget.consumeKeys(100_000));
        assertTrue(budget.beginClip());
        assertTrue(budget.consumeKeys(100_000));
        assertFalse(budget.beginClip());
        assertFalse(budget.consumeKeys(1));
    }
    @Test void excessAndInvalidFailClosed(){
        var budget=new TrialClipBudget();
        assertTrue(budget.beginClip());
        assertFalse(budget.consumeKeys(Long.MAX_VALUE));
        assertFalse(budget.beginClip());
        var invalid=new TrialClipBudget();
        assertFalse(invalid.consumeKeys(-1));
        assertFalse(invalid.beginClip());
    }
}
