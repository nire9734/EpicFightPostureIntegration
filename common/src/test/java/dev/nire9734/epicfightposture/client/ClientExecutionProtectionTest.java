package dev.nire9734.epicfightposture.client;

import java.util.UUID;
import dev.nire9734.epicfightposture.animation.registry.ExecutionVisualBinding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClientExecutionProtectionTest {
    private final UUID identity = new UUID(1, 2);
    private final UUID replacement = new UUID(3, 4);
    @BeforeEach void clear() { ClientExecutionProtection.clear(); }

    @Test void identityAndExpiry() {
        ClientExecutionProtection.receive(42, identity, true, 100);
        assertTrue(ClientExecutionProtection.active(42, identity, 101));
        assertFalse(ClientExecutionProtection.active(42, replacement, 101));
        assertFalse(ClientExecutionProtection.active(42, identity, 100 + ClientExecutionProtection.TTL_NANOS));
        assertFalse(ClientExecutionProtection.hasAny());
    }
    @Test void heartbeatAndRelease() {
        ClientExecutionProtection.receive(42, identity, true, 0);
        ClientExecutionProtection.receive(42, identity, true, 1_000_000_000L);
        assertTrue(ClientExecutionProtection.active(42, identity, 2_100_000_000L));
        assertTrue(ClientExecutionProtection.markReported(42, identity, 64));
        assertFalse(ClientExecutionProtection.markReported(42, identity, 64));
        ClientExecutionProtection.receive(42, identity, true, 2_100_000_001L);
        assertFalse(ClientExecutionProtection.markReported(42, identity, 64));
        ClientExecutionProtection.receive(42, replacement, true, 2_200_000_000L);
        ClientExecutionProtection.remove(42, identity);
        assertTrue(ClientExecutionProtection.active(42, replacement, 2_200_000_001L));
        ClientExecutionProtection.receive(42, replacement, false, 2_300_000_000L);
        assertFalse(ClientExecutionProtection.active(42, replacement, 2_300_000_001L));
    }
    @Test void visualProofIsScopedToCurrentHeartbeatAndIdentity() {
        var base=new ExecutionVisualBinding("addon:attack","addon:victim","a".repeat(64));
        var proof=base.withExecutor(7,new UUID(5,6),"b".repeat(64));
        ClientExecutionProtection.receive(42,identity,true,proof,100);
        assertEquals(proof,ClientExecutionProtection.visualBinding(42,identity,101));
        assertNull(ClientExecutionProtection.visualBinding(42,replacement,101));
        assertNull(ClientExecutionProtection.visualBinding(42,identity,100+ClientExecutionProtection.TTL_NANOS));
        ClientExecutionProtection.receive(42,identity,true,proof,200);
        ClientExecutionProtection.receive(42,identity,true,base,201);
        assertNull(ClientExecutionProtection.visualBinding(42,identity,202).executor());
        ClientExecutionProtection.receive(42,identity,true,201);
        assertNull(ClientExecutionProtection.visualBinding(42,identity,202));
        assertTrue(ClientExecutionProtection.active(42,identity,202));
        ClientExecutionProtection.receive(42,identity,true,proof,203);
        ClientExecutionProtection.receive(42,replacement,true,204);
        assertNull(ClientExecutionProtection.visualBinding(42,replacement,205));
        ClientExecutionProtection.receive(42,replacement,true,proof,206);
        ClientExecutionProtection.receive(42,replacement,false,207);
        assertNull(ClientExecutionProtection.visualBinding(42,replacement,208));
    }
}
