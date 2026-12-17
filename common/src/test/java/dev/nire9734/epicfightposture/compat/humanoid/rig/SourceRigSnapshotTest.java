package dev.nire9734.epicfightposture.compat.humanoid.rig;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigidTransform;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SourceRigSnapshotTest {
    private static SourceNodeSnapshot node(String id, String parent) {
        return new SourceNodeSnapshot(id, id, parent, RigidTransform.IDENTITY, null, false);
    }

    private static SourceRigSnapshot snapshot(Map<String, SourceNodeSnapshot> nodes) {
        return new SourceRigSnapshot(new SkeletonKey("test:rig", "snapshot"), nodes,
                new BodyBounds(SkeletonVec3.ZERO, new SkeletonVec3(1F, 1F, 1F)), false);
    }

    @Test void indexedQueriesMatchOriginalIterationOrderAndAreImmutable() {
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        nodes.put("tip", node("tip", "branch"));
        nodes.put("other", node("other", null));
        nodes.put("branch", node("branch", "root"));
        nodes.put("second", node("second", "root"));
        nodes.put("root", node("root", null));
        var rig = snapshot(nodes);
        assertEquals(rig.nodes().values().stream().filter(n -> n.parentId().isEmpty()).toList(), rig.roots());
        for (String id : rig.nodes().keySet()) {
            assertEquals(rig.nodes().values().stream()
                    .filter(n -> n.parentId().filter(id::equals).isPresent()).toList(), rig.childrenOf(id));
        }
        assertEquals(2, rig.depth("tip"));
        assertTrue(rig.isAncestor("root", "tip"));
        assertFalse(rig.isAncestor("other", "tip"));
        assertFalse(rig.isAncestor("tip", "tip"));
        assertEquals(List.of(), rig.childrenOf("missing"));
        assertThrows(UnsupportedOperationException.class, () -> rig.roots().clear());
        assertThrows(UnsupportedOperationException.class, () -> rig.childrenOf("root").clear());
        nodes.clear();
        assertEquals(5, rig.nodes().size());
        assertEquals(2, rig.childrenOf("root").size());
    }

    @Test void deepReverseOrderedChainDoesNotRequireRecursion() {
        int n = 20_000;
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        for (int i = n - 1; i >= 0; i--)
            nodes.put("n" + i, node("n" + i, i == 0 ? null : "n" + (i - 1)));
        var rig = snapshot(nodes);
        assertEquals(n - 1, rig.depth("n" + (n - 1)));
        assertTrue(rig.isAncestor("n0", "n" + (n - 1)));
        int count = 0;
        for (String id : rig.nodes().keySet()) count += rig.childrenOf(id).size();
        assertEquals(n - 1, count);
        assertEquals(List.of(rig.node("n0")), rig.roots());
    }

    @Test void longPathFollowedByManyShortBranches() {
        int length = 12_000;
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        for (int i = length - 1; i >= 0; i--)
            nodes.put("path" + i, node("path" + i, i == 0 ? null : "path" + (i - 1)));
        for (int i = 0; i < length; i++)
            nodes.put("leaf" + i, node("leaf" + i, "path0"));
        var rig = snapshot(nodes);
        assertEquals(length + 1, rig.childrenOf("path0").size());
        assertEquals(length - 1, rig.depth("path" + (length - 1)));
        assertEquals(1, rig.depth("leaf" + (length - 1)));
    }

    @Test void rejectsDisconnectedCycleAndMissingParent() {
        Map<String, SourceNodeSnapshot> cycle = new LinkedHashMap<>();
        cycle.put("root", node("root", null));
        cycle.put("a", node("a", "b"));
        cycle.put("b", node("b", "c"));
        cycle.put("c", node("c", "a"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> snapshot(cycle))
                .getMessage().startsWith("Cycle in source rig"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> snapshot(Map.of("a", node("a", "missing")))).getMessage().contains("missing parent"));
    }

    @Test void rejectsEmptyMismatchedAndSelfParentedNodes() {
        assertThrows(IllegalArgumentException.class, () -> snapshot(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> snapshot(Map.of("wrong", node("a", null))));
        assertThrows(IllegalArgumentException.class, () -> node("a", "a"));
    }
}
