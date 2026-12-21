package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.animation.GolemAnimations;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.*;

/** Read-only server inventory. No clip loading, patch replacement, probing playback or CE callbacks. */
public final class RuntimeAnimationRegistry {
    private static long generation;
    private static AnimationAssetRegistry registry = new AnimationAssetRegistry(0);
    private static final Map<Armature, SkeletonProfile> skeletonCache = new WeakHashMap<>();
    private static final Set<LivingEntityPatch<?>> observed = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean active;

    private RuntimeAnimationRegistry() {}

    public static synchronized AnimationAssetRegistry.Snapshot snapshot() { return registry.snapshot(); }

    public static synchronized void clear() {
        active = false;
        registry = new AnimationAssetRegistry(++generation);
        skeletonCache.clear();
        observed.clear();
    }

    /** Called after EF and CE server loading / datapack reload. */
    public static synchronized void rebuild() {
        clear();
        active = true;
        boolean complete = true;
        try {
            for (var entry : AnimationManager.getInstance().getAnimations(a -> true).entrySet()) {
                try {
                    if (!collect(entry.getValue())) registry.reject();
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            // Known EF-declared roles, not inferred from a filename or animation class.
            for (var guard : Arrays.<AssetAccessor<? extends StaticAnimation>>asList(Animations.BIPED_COMMON_NEUTRALIZED, Animations.ENDERMAN_NEUTRALIZED,
                    Animations.VEX_NEUTRALIZED, Animations.SPIDER_NEUTRALIZED, Animations.DRAGON_NEUTRALIZED,
                    Animations.WITHER_NEUTRALIZED)) {
                try {
                    if (!collect(guard) || !registry.addGuardBreak(guard.registryName().toString(),
                            AnimationAssetRegistry.Evidence.EF_DECLARED, null)) registry.reject();
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            var golem = GolemAnimations.GOLEM_NEUTRALIZED;
            if (collect(golem)) registry.addGuardBreak(golem.registryName().toString(),
                    AnimationAssetRegistry.Evidence.EFPI_DECLARED, null);
            else registry.reject();
        } catch (RuntimeException | LinkageError failure) { registry.reject(); complete = false; }

        try {
            var assassinationIds = ExecutionTypeManager.getAssassinationTypeKeys();
            for (var id : assassinationIds) {
                try {
                    collectPair(id.toString(), AnimationAssetRegistry.Action.ASSASSINATION,
                            ExecutionTypeManager.getAssassinationType(id));
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
            // CE's normal key list also includes assassination keys. Exclude ambiguous overlap
            // rather than relabeling a rear assassination as a normal execution.
            for (var id : ExecutionTypeManager.getExecutionTypeKeys()) {
                if (assassinationIds.contains(id)) continue;
                try {
                    collectPair(id.toString(), AnimationAssetRegistry.Action.EXECUTION,
                            ExecutionTypeManager.getExecutionType(id));
                } catch (RuntimeException | LinkageError failure) { registry.reject(); }
            }
        } catch (RuntimeException | LinkageError failure) { registry.reject(); complete = false; }
        registry.finishInventory(complete);
    }

    private static void collectPair(String id, AnimationAssetRegistry.Action action, ExecutionTypeManager.Type type) {
        if (type == null || !collect(type.executionAnimation()) || !collect(type.executedAnimation())) {
            registry.reject();
            return;
        }
        var offset = type.offset();
        if (offset == null || !registry.addPair(new AnimationAssetRegistry.Pair(id, action,
                type.executionAnimation().registryName().toString(), type.executedAnimation().registryName().toString(),
                offset.x, offset.y, offset.z, type.rotationOffset(), type.totalTick()))) registry.reject();
    }

    private static boolean collect(AssetAccessor<? extends StaticAnimation> accessor) {
        if (accessor == null || accessor.isEmpty() || accessor.registryName() == null) return false;
        var animation = accessor.get();
        if (animation == null || animation.isInvalid()) return false;
        var armature = animation.getArmature();
        if (armature == null || armature.isEmpty()) return false;
        var profile = profile(armature.get());
        return registry.addAsset(new AnimationAssetRegistry.Asset(accessor.registryName().toString(),
                profile.fingerprint(), animation.getClass().getName()), profile);
    }

    /** Observe a native patch's distinct neutralize, before EFPI's fallback is installed.
     * A source observation is not a guarantee that the patch author owns its animation.
     * No source entity ID is used as a candidate lookup restriction.
     */
    public static synchronized void observePatch(LivingEntityPatch<?> patch, boolean initialized, String entityId) {
        if (!active || !initialized || patch == null || entityId == null) return;
        try {
            if (patch.getOriginal() == null || patch.getOriginal().level().isClientSide
                    || !observed.add(patch)) return;
            if (patch.getClass().getName().startsWith("dev.nire9734.epicfightposture.")) return;
            var shape = profile(patch.getArmature());
            registry.addSkeleton(shape);
            if (!PostureExecutionEligibility.hasDistinctNeutralize(patch)) return;
            var guard = patch.getHitAnimation(StunType.NEUTRALIZE);
            if (!collect(guard) || !registry.addGuardBreak(guard.registryName().toString(),
                    AnimationAssetRegistry.Evidence.PATCH_OBSERVED,
                    new AnimationAssetRegistry.Source(entityId, patch.getClass().getName(), shape.fingerprint())))
                registry.reject();
        } catch (RuntimeException | LinkageError failure) { registry.reject(); }
    }

    private static SkeletonProfile profile(Armature armature) {
        if (armature == null) throw new IllegalArgumentException("missing armature");
        var cached = skeletonCache.get(armature);
        if (cached != null) return cached;
        int count = armature.getJointNumber();
        if (count <= 0 || count > 512) throw new IllegalArgumentException("joint count");
        List<SkeletonProfile.Bone> bones = new ArrayList<>();
        Set<Joint> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        capture(armature.rootJoint, null, bones, seen, count);
        if (bones.size() != count) throw new IllegalArgumentException("incomplete armature");
        var result = SkeletonProfile.of(bones);
        skeletonCache.put(armature, result);
        return result;
    }

    private static void capture(Joint joint, String parent, List<SkeletonProfile.Bone> bones,
                                Set<Joint> seen, int count) {
        if (joint == null || !seen.add(joint) || seen.size() > count)
            throw new IllegalArgumentException("malformed hierarchy");
        var m = joint.getLocalTransform();
        if (m == null) throw new IllegalArgumentException("missing transform");
        bones.add(new SkeletonProfile.Bone(joint.getId(), joint.getName(), parent,
                List.of(m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13,
                        m.m20, m.m21, m.m22, m.m23, m.m30, m.m31, m.m32, m.m33)));
        for (Joint child : joint.getSubJoints()) capture(child, joint.getName(), bones, seen, count);
    }
}
