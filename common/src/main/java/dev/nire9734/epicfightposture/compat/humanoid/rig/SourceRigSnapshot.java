package dev.nire9734.epicfightposture.compat.humanoid.rig;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Library-independent raw bind-rig snapshot produced by a framework adapter.
 *
 * <p>This is intentionally less semantic than HumanoidSkeletonDescriptor. Gecko,
 * Lionfish, Citadel, and vanilla adapters should stop at this representation;
 * humanoid interpretation happens in a separate analyzer/resolver layer.</p>
 */
public final class SourceRigSnapshot {
    private final SkeletonKey key;
    private final Map<String, SourceNodeSnapshot> nodes;
    private final List<SourceNodeSnapshot> roots;
    private final Map<String, List<SourceNodeSnapshot>> childrenByParent;
    private final BodyBounds bounds;
    private final boolean hadNonUniformBindScale;

    public SourceRigSnapshot(
            SkeletonKey key,
            Map<String, SourceNodeSnapshot> nodes,
            BodyBounds bounds,
            boolean hadNonUniformBindScale) {
        this.key = Objects.requireNonNull(key, "key");
        Objects.requireNonNull(nodes, "nodes");
        this.bounds = Objects.requireNonNull(bounds, "bounds");
        this.hadNonUniformBindScale = hadNonUniformBindScale;

        LinkedHashMap<String, SourceNodeSnapshot> copy = new LinkedHashMap<>();
        nodes.forEach((id, node) -> {
            Objects.requireNonNull(id, "source node map key");
            Objects.requireNonNull(node, "source node");
            if (!id.equals(node.id())) {
                throw new IllegalArgumentException("Source node map key does not match node id: " + id);
            }
            copy.put(id, node);
        });
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("Source rig snapshot must contain at least one node");
        }

        for (SourceNodeSnapshot node : copy.values()) {
            node.parentId().ifPresent(parentId -> {
                if (!copy.containsKey(parentId)) {
                    throw new IllegalArgumentException(
                            "Source node " + node.id() + " references missing parent " + parentId);
                }
            });
        }
        validateAcyclic(copy);
        this.nodes = Map.copyOf(copy);

        // Use the published map's iteration order, just as the previous
        // roots/children queries did. Preserve tie-breaking in semantic analysis.
        List<SourceNodeSnapshot> roots = new ArrayList<>();
        Map<String, List<SourceNodeSnapshot>> children = new LinkedHashMap<>();
        for (SourceNodeSnapshot node : this.nodes.values()) {
            String parent = node.parentId().orElse(null);
            if (parent == null) roots.add(node);
            else children.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(node);
        }
        children.replaceAll((parent, list) -> List.copyOf(list));
        this.childrenByParent = Map.copyOf(children);
        this.roots = List.copyOf(roots);
    }

    /** Iterative parent walks; each successfully validated node is visited once. */
    private static void validateAcyclic(Map<String, SourceNodeSnapshot> nodes) {
        Set<String> validated = new HashSet<>();
        for (String start : nodes.keySet()) {
            if (validated.contains(start)) continue;
            // A fresh set per walk avoids repeatedly scanning a retained large hash table.
            Set<String> visiting = new HashSet<>();
            String cursor = start;
            while (cursor != null && !validated.contains(cursor)) {
                if (!visiting.add(cursor)) {
                    throw new IllegalArgumentException("Cycle in source rig at node " + cursor);
                }
                cursor = nodes.get(cursor).parentId().orElse(null);
            }
            validated.addAll(visiting);
        }
    }

    public SkeletonKey key() {
        return key;
    }

    public Map<String, SourceNodeSnapshot> nodes() {
        return nodes;
    }

    public SourceNodeSnapshot node(String id) {
        SourceNodeSnapshot node = nodes.get(id);
        if (node == null) {
            throw new IllegalArgumentException("Unknown source node " + id);
        }
        return node;
    }

    public BodyBounds bounds() {
        return bounds;
    }

    public boolean hadNonUniformBindScale() {
        return hadNonUniformBindScale;
    }

    public List<SourceNodeSnapshot> roots() {
        return roots;
    }

    public List<SourceNodeSnapshot> childrenOf(String parentId) {
        Objects.requireNonNull(parentId, "parentId");
        return childrenByParent.getOrDefault(parentId, List.of());
    }

    public int depth(String nodeId) {
        int depth = 0;
        SourceNodeSnapshot cursor = node(nodeId);
        while (cursor.parentId().isPresent()) {
            depth++;
            cursor = node(cursor.parentId().orElseThrow());
        }
        return depth;
    }

    public boolean isAncestor(String ancestorId, String descendantId) {
        SourceNodeSnapshot cursor = node(descendantId);
        while (cursor.parentId().isPresent()) {
            String parentId = cursor.parentId().orElseThrow();
            if (ancestorId.equals(parentId)) {
                return true;
            }
            cursor = node(parentId);
        }
        return false;
    }
}
