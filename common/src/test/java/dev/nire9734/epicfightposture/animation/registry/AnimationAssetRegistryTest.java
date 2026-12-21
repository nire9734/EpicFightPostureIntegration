package dev.nire9734.epicfightposture.animation.registry;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AnimationAssetRegistryTest {
    private static final List<Float> IDENTITY = List.of(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f);

    private static SkeletonProfile.Bone bone(int id, String name, String parent) {
        return new SkeletonProfile.Bone(id, name, parent, IDENTITY);
    }
    private static SkeletonProfile shape() {
        return SkeletonProfile.of(List.of(bone(0,"Body",null), bone(1,"Wing","Body"), bone(2,"Tail","Body")));
    }

    @Test void stableStructuralIdentityIndependentOfTraversalAndMob() {
        var shape = shape();
        assertEquals(shape, SkeletonProfile.of(List.of(bone(2,"Tail","Body"), bone(0,"Body",null), bone(1,"Wing","Body"))));
        assertNotEquals(shape.fingerprint(), SkeletonProfile.of(List.of(bone(0,"Body",null),
                bone(1,"Wing","Body"), bone(2,"Tail","Wing"))).fingerprint());
        assertThrows(IllegalArgumentException.class, () -> SkeletonProfile.of(List.of(
                bone(0,"Body",null), bone(1,"Wing","Tail"), bone(2,"Tail","Wing"))));
        assertThrows(IllegalArgumentException.class, () -> SkeletonProfile.of(List.of(
                bone(0,"Body",null), bone(1,"Wing","Missing"))));
    }

    @Test void thirdPartyPatchAssetsCanBeDiscoveredWithoutSourceEntityRestriction() {
        var registry = new AnimationAssetRegistry(1);
        var original = shape();
        var target = SkeletonProfile.of(List.of(bone(2,"Tail","Body"), bone(0,"Body",null), bone(1,"Wing","Body")));
        String id = "mod_b:guard";
        assertTrue(registry.addAsset(new AnimationAssetRegistry.Asset(id, original.fingerprint(), "mod_b.Guard"), original));
        assertTrue(registry.addGuardBreak(id, AnimationAssetRegistry.Evidence.PATCH_OBSERVED,
                new AnimationAssetRegistry.Source("mod_a:mob1", "mod_b.Mob1Patch", original.fingerprint())));
        registry.addSkeleton(target);
        var result = registry.snapshot().candidates(AnimationAssetRegistry.Action.GUARD_BREAK, target.fingerprint());
        assertEquals(1, result.size()); // mod_c:mob2 can query by skeleton, not the source mob ID.
        assertEquals("mod_a:mob1", result.get(0).source().entityId());
        assertEquals("mod_b:guard", result.get(0).assetId());
        assertTrue(registry.snapshot().candidates(AnimationAssetRegistry.Action.EXECUTION, target.fingerprint()).isEmpty());
    }

    @Test void unknownAssetsAndUnpairedExecutionsDoNotBecomeCandidates() {
        var registry = new AnimationAssetRegistry(1);
        var shape = shape();
        for (String id : List.of("mod_b:unknown", "mod_b:attacker", "mod_b:victim"))
            assertTrue(registry.addAsset(new AnimationAssetRegistry.Asset(id, shape.fingerprint(), "Animation"), shape));
        assertTrue(registry.snapshot().roles().isEmpty());
        assertFalse(registry.addPair(new AnimationAssetRegistry.Pair("mod_b:missing", AnimationAssetRegistry.Action.EXECUTION,
                "mod_b:attacker", "mod_b:missing", 1, 0, 0, 0, 30)));
        assertTrue(registry.addPair(new AnimationAssetRegistry.Pair("mod_b:rear", AnimationAssetRegistry.Action.ASSASSINATION,
                "mod_b:attacker", "mod_b:victim", 1, 0, 0, 0, 30)));
        assertEquals(1, registry.snapshot().candidates(AnimationAssetRegistry.Action.ASSASSINATION, shape.fingerprint()).size());
        assertTrue(registry.snapshot().candidates(AnimationAssetRegistry.Action.EXECUTION, shape.fingerprint()).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new AnimationAssetRegistry.Pair("bad",
                AnimationAssetRegistry.Action.EXECUTION, "a", "b", Double.NaN,0,0,0,30));
    }

    @Test void incompatibleSourceAndConflictingIdAreRejectedAndSnapshotsDoNotChange() {
        var registry = new AnimationAssetRegistry(1);
        var first = shape();
        var other = SkeletonProfile.of(List.of(bone(0,"Body",null)));
        registry.addSkeleton(other);
        assertTrue(registry.addAsset(new AnimationAssetRegistry.Asset("mod_b:guard",first.fingerprint(),"Guard"),first));
        assertFalse(registry.addAsset(new AnimationAssetRegistry.Asset("mod_b:guard",other.fingerprint(),"Guard"),other));
        assertFalse(registry.addGuardBreak("mod_b:guard", AnimationAssetRegistry.Evidence.PATCH_OBSERVED,
                new AnimationAssetRegistry.Source("mod_a:mob1","mod_b.Patch",other.fingerprint())));
        var before = registry.snapshot();
        registry.finishInventory(true);
        assertFalse(before.inventoryComplete());
        assertTrue(registry.snapshot().inventoryComplete());
        assertThrows(UnsupportedOperationException.class, () -> before.assets().clear());
    }
}
