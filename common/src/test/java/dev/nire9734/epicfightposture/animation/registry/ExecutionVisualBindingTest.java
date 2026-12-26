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
    @Test void actorProofIsSeparateAndExact(){
        var uuid=java.util.UUID.randomUUID();
        var base=new ExecutionVisualBinding("addon:attack","other:victim","a".repeat(64));
        assertFalse(base.matchesExecutor(7,uuid,"addon:attack","b".repeat(64)));
        var binding=base.withExecutor(7,uuid,"b".repeat(64));
        assertTrue(binding.matchesExecutor(7,uuid,"addon:attack","b".repeat(64)));
        assertTrue(binding.matchesVictim("other:victim","a".repeat(64)));
        assertFalse(binding.matchesExecutor(8,uuid,"addon:attack","b".repeat(64)));
        assertFalse(binding.matchesExecutor(7,java.util.UUID.randomUUID(),"addon:attack","b".repeat(64)));
        assertFalse(binding.matchesExecutor(7,uuid,"addon:different","b".repeat(64)));
        assertFalse(binding.matchesExecutor(7,uuid,"addon:attack","c".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->base.withExecutor(-1,uuid,"b".repeat(64)));
    }
    @Test void rejectsInvalidOrUnboundedEvidence(){
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:attack","a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("unqualified","addon:victim","a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:"+"a".repeat(256),"a".repeat(64)));
        assertThrows(IllegalArgumentException.class,()->new ExecutionVisualBinding("addon:attack","addon:victim","x".repeat(64)));
    }
}
