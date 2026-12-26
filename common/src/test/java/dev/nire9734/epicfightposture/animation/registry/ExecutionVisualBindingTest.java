package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionVisualBindingTest {
    @Test void exactVictimAndDigestRequired(){
        var binding=new ExecutionVisualBinding("addon:attack","other:victim","a".repeat(64));
        assertTrue(binding.matchesVictim("other:victim","a".repeat(64)));
        assertFalse(binding.matchesVictim("other:different","a".repeat(64)));
        assertFalse(binding.matchesVictim("other:victim","b".repeat(64)));
        assertFalse(binding.matchesVictim("other:victim",null));
    }
    @Test void rejectsInvalidOrUnboundedEvidence(){
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:attack","a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("unqualified","addon:victim","a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:"+"a".repeat(256),"a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:victim","x".repeat(64)));
    }
}
