package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.animation.GolemAnimations;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.gameasset.Animations;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;

/** Short-lived, local-only role inventory. No server registry, cache or proof mutations. */
final class ClientPreviewSelection {
    private static final int MAX_PAIRS = 64;
    private final AnimationAssetRegistry registry = new AnimationAssetRegistry(0);
    private final Map<String,StaticAnimation> animations = new HashMap<>();
    private final Map<String,SkeletonProfile> profiles = new HashMap<>();
    private long remainingKeys = 200_000; // total per explicit command, not per clip
    private int remainingReads = 64;

    static List<String> candidates(Action action, SkeletonProfile target, SkeletonProfile executor) {
        var local = new ClientPreviewSelection();
        if (action == Action.GUARD_BREAK) {
            for (var guard : Arrays.<AssetAccessor<? extends StaticAnimation>>asList(
                    Animations.BIPED_COMMON_NEUTRALIZED, Animations.ENDERMAN_NEUTRALIZED,
                    Animations.VEX_NEUTRALIZED, Animations.SPIDER_NEUTRALIZED,
                    Animations.DRAGON_NEUTRALIZED, Animations.WITHER_NEUTRALIZED, GolemAnimations.GOLEM_NEUTRALIZED)) {
                try {
                    if (local.collect(guard)) local.registry.addGuardBreak(guard.registryName().toString(),
                            guard == GolemAnimations.GOLEM_NEUTRALIZED ? Evidence.EFPI_DECLARED : Evidence.EF_DECLARED, null);
                } catch (RuntimeException | LinkageError ignored) { /* unavailable asset */ }
            }
        } else {
            var rear = ExecutionTypeManager.getAssassinationTypeKeys();
            var keys = action == Action.ASSASSINATION ? rear : ExecutionTypeManager.getExecutionTypeKeys();
            var relevant = keys.stream().filter(k -> action == Action.ASSASSINATION || !rear.contains(k)).toList();
            if (relevant.size() > MAX_PAIRS) throw new IllegalArgumentException("local preview pair budget exceeded; specify a clip ID");
            for (var key : relevant) {
                try {
                    var type = action == Action.ASSASSINATION ? ExecutionTypeManager.getAssassinationType(key)
                            : ExecutionTypeManager.getExecutionType(key);
                    if (type == null || !local.collect(type.executionAnimation()) || !local.collect(type.executedAnimation())) continue;
                    var off = type.offset();
                    local.registry.addPair(new Pair(key.toString(),action,type.executionAnimation().registryName().toString(),
                            type.executedAnimation().registryName().toString(),off.x,off.y,off.z,type.rotationOffset(),type.totalTick()));
                } catch (RuntimeException | LinkageError ignored) { /* unavailable/invalid pair */ }
            }
        }
        local.registry.finishInventory(false); // local role subset, never an eligibility inventory
        var index = new AnimationCandidateIndex(local.registry.snapshot(), local::read);
        return index.search(target,executor,null).candidates(action).stream().map(c -> c.victim().id()).distinct().limit(8).toList();
    }

    /** Only declared guard assets or registered CE victim sides, never executor clips. */
    static boolean isVictimRole(String id) { return victimRoles().contains(id); }

    /** Bounded role list assembled once at explicit trial start, never per render. */
    static Set<String> victimRoles() {
        Set<String> roles = new HashSet<>();
        for (var a : Arrays.<AssetAccessor<? extends StaticAnimation>>asList(
                Animations.BIPED_COMMON_NEUTRALIZED, Animations.ENDERMAN_NEUTRALIZED,
                Animations.VEX_NEUTRALIZED, Animations.SPIDER_NEUTRALIZED,
                Animations.DRAGON_NEUTRALIZED, Animations.WITHER_NEUTRALIZED, GolemAnimations.GOLEM_NEUTRALIZED)) {
            if (a != null && a.registryName() != null) roles.add(a.registryName().toString());
        }
        var execution = ExecutionTypeManager.getExecutionTypeKeys();
        var assassination = ExecutionTypeManager.getAssassinationTypeKeys();
        if (execution.size()+assassination.size()>MAX_PAIRS*2) return Set.copyOf(roles);
        for (var key : execution) {
            var type = ExecutionTypeManager.getExecutionType(key);
            if (type != null && type.executedAnimation() != null && type.executedAnimation().registryName()!=null)
                roles.add(type.executedAnimation().registryName().toString());
        }
        for (var key : assassination) {
            var type = ExecutionTypeManager.getAssassinationType(key);
            if (type != null && type.executedAnimation() != null && type.executedAnimation().registryName()!=null)
                roles.add(type.executedAnimation().registryName().toString());
        }
        return Set.copyOf(roles);
    }

    private boolean collect(AssetAccessor<? extends StaticAnimation> accessor) {
        if (accessor == null || accessor.isEmpty() || accessor.registryName() == null) return false;
        String id = accessor.registryName().toString();
        if (AnimationManager.byKey(id) != accessor) return false;
        if (animations.containsKey(id)) return true;
        var animation = accessor.get();
        if (animation == null || animation.isInvalid() || animation.getArmature() == null || animation.getArmature().isEmpty()) return false;
        var shape = EpicFightSkeletonReader.inspect(animation.getArmature().get());
        if (!registry.addAsset(new Asset(id,shape.fingerprint(),animation.getClass().getName()),shape)) return false;
        animations.put(id,animation); profiles.put(id,shape);
        return true;
    }

    private ClipRequirements read(Asset asset) {
        var animation = animations.get(asset.id());
        var shape = profiles.get(asset.id());
        if (animation == null || shape == null) return ClipRequirements.unavailable("missing local asset");
        if (remainingReads-- <= 0 || remainingKeys <= 0) return ClipRequirements.unavailable("local preview inspection budget");
        var nativeClip = animation.getAnimationClip();
        if (nativeClip == null || nativeClip.getJointTransforms().size() > PoseRetargeter.MAX_TRACKS)
            return ClipRequirements.unavailable("uninspectable clip");
        long keys = 0;
        for (var track : nativeClip.getJointTransforms().values()) {
            if (track == null || track.getKeyframes() == null) return ClipRequirements.unavailable("uninspectable track");
            keys += track.getKeyframes().length;
            if (keys > remainingKeys) return ClipRequirements.unavailable("local preview key budget");
        }
        remainingKeys -= keys;
        var clip = EpicFightClipAdapter.inspect(shape.fingerprint(),nativeClip);
        return clip.available() && clip.clip().seconds() <= 20
                ? ClipRequirements.available(clip.clip().tracks().keySet(),clip.clip().seconds())
                : ClipRequirements.unavailable("unsupported local clip");
    }
}
