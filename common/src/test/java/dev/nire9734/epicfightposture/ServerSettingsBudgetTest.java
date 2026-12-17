package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ServerSettingsBudgetTest {
    @Test void exactUtfAndVarintAndFixedFields() {
        assertEquals(16, ServerSettingsBudget.validate(Set.of(), Set.of(), Set.of(), 0, 16));
        assertEquals(3, ServerSettingsBudget.utfSize("é", 1));
        assertEquals(128, ServerSettingsBudget.utfSize("a".repeat(127), 128));
        assertEquals(130, ServerSettingsBudget.utfSize("a".repeat(128), 128));
        assertEquals(20, ServerSettingsBudget.validate(Set.of("a:b"), Set.of(), Set.of(), 1, 20));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.validate(Set.of("a:b"), Set.of(), Set.of(), 1, 19));
    }

    @Test void aggregateLimitIsDistinctFromCountAndStringLimit() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 5000; i++) ids.add("mod:" + "x".repeat(250) + i);
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.validate(ids, Set.of(), Set.of(), 1, ServerSettingsBudget.FORGE_LIMIT));
        assertTrue(ServerSettingsBudget.validate(ids, Set.of(), Set.of(), 1, ServerSettingsBudget.NEOFORGE_LIMIT) > 1_048_576);
    }

    @Test void namespaceCountLengthSyntaxAndNonfiniteReject() {
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.namespaces(List.of("valid", "Bad"), "allow"));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.namespaces(List.of("a".repeat(129)), "allow"));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.namespaces(Collections.nCopies(2049, "a"), "allow"));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.validate(Set.of(), Set.of(), Set.of(), Double.NaN, 100));
        assertEquals(Set.of("a"), ServerSettingsBudget.namespaces(List.of(" a ", "a"), "allow"));
    }

    @Test void invalidScalarAndOversizeIdentifierReject() {
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.finite("pvp", Double.POSITIVE_INFINITY, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.utfSize("a".repeat(32768), 32767));
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.entityId("minecraft:", "override"));
        ServerSettingsBudget.entityId("minecraft:some/path", "override");
        assertThrows(IllegalArgumentException.class, () -> ServerSettingsBudget.validate(Collections.nCopies(8193, "a:b"), Set.of(), Set.of(), 1, Integer.MAX_VALUE));
    }
}
