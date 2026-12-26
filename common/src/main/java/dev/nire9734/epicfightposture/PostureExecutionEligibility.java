package dev.nire9734.epicfightposture;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.model.armature.SpiderArmature;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

/**
 * Shared, read-only eligibility checks for Forge and NeoForge posture support.
 * These checks must never start an animation or apply a stun to probe a mob.
 * A successful preflight is necessary, but cannot guarantee that another mod
 * will allow a future NEUTRALIZE stun during every combat state.
 */
public final class PostureExecutionEligibility {
    public enum Status { SUPPORTED, UNSUPPORTED, PENDING }

    public enum Reason {
        READY,
        TARGET_NOT_ALIVE,
        PLAYER_EXCLUDED,
        ENTITY_BLACKLISTED,
        CE_OWNED_PATCH,
        SPIDER_EXECUTION_UNAVAILABLE,
        MISSING_PATCH,
        PATCH_NOT_INITIALIZED,
        MISSING_NEUTRALIZE,
        INVALID_NEUTRALIZE_ANIMATION,
        SHARED_STUN_ANIMATION,
        INCOMPATIBLE_ARMATURE,
        INVALID_ARMATURE_STRUCTURE,
        ANIMATOR_NOT_READY,
        ANIMATION_PLAYER_NOT_READY,
        AUTO_ANIMATION_INVENTORY_PENDING,
        AUTO_GUARD_BREAK_UNAVAILABLE,
        AUTO_EXECUTION_UNAVAILABLE,
        AUTO_ASSASSINATION_UNAVAILABLE,
        AUTO_ANIMATION_BIND_INCOMPATIBLE
    }

    public record Result(Status status, Reason reason) {
        public boolean supported() {
            return status == Status.SUPPORTED;
        }
    }

    private static final Result READY = new Result(Status.SUPPORTED, Reason.READY);

    /**
     * Applies loader-specific exclusions before the shared animation preflight.
     * @param baseExclusion exclusion supplied by the loader, or null
     * @param spiderCompatible whether an EFPI spider patch has execution support
     */
    public static Result evaluate(LivingEntityPatch<?> patch, boolean initialized,
                                  boolean customExecution, Reason baseExclusion,
                                  boolean spiderCompatible) {
        if (baseExclusion != null) {
            return unsupported(baseExclusion);
        }
        return spiderCompatible
                ? inspect(patch, initialized, customExecution)
                : unsupported(Reason.SPIDER_EXECUTION_UNAVAILABLE);
    }

    /** Only the explicitly EFPI-owned automatic humanoid path uses this new gate.
     * Native external patches and explicit spider/golem contracts remain unchanged. */
    public static Result evaluate(LivingEntityPatch<?> patch, boolean initialized,
                                  boolean customExecution, Reason baseExclusion,
                                  boolean spiderCompatible, boolean automaticHumanoid) {
        var legacy=evaluate(patch,initialized,customExecution,baseExclusion,spiderCompatible);
        if(!legacy.supported()||!automaticHumanoid)return legacy;
        return switch(RuntimeAnimationRegistry.nativeAutoHumanoidCoverage(patch)){
            case READY -> READY;
            case PENDING -> pending(Reason.AUTO_ANIMATION_INVENTORY_PENDING);
            case GUARD_BREAK_UNAVAILABLE -> unsupported(Reason.AUTO_GUARD_BREAK_UNAVAILABLE);
            case EXECUTION_UNAVAILABLE -> unsupported(Reason.AUTO_EXECUTION_UNAVAILABLE);
            case ASSASSINATION_UNAVAILABLE -> unsupported(Reason.AUTO_ASSASSINATION_UNAVAILABLE);
            case INCOMPATIBLE_BIND -> unsupported(Reason.AUTO_ANIMATION_BIND_INCOMPATIBLE);
        };
    }

    /**
     * Called after the loader's optional datapack NEUTRALIZE fallback has run.
     * The caller supplies its loader-specific patch initialization state.
     * CustomExecuteEntity implementations keep their own execution contract;
     * they are not forced to use a humanoid armature.
     */
    public static Result inspect(LivingEntityPatch<?> patch, boolean initialized, boolean customExecution) {
        if (patch == null) return unsupported(Reason.MISSING_PATCH);
        if (!initialized) return pending(Reason.PATCH_NOT_INITIALIZED);

        final AssetAccessor<? extends StaticAnimation> neutralize;
        try {
            neutralize = patch.getHitAnimation(StunType.NEUTRALIZE);
            if (!available(neutralize)) return unsupported(Reason.MISSING_NEUTRALIZE);
            if (neutralize.get().isInvalid()) return unsupported(Reason.INVALID_NEUTRALIZE_ANIMATION);
            if (sameAnimation(neutralize, patch.getHitAnimation(StunType.SHORT))
                    || sameAnimation(neutralize, patch.getHitAnimation(StunType.LONG))) {
                return unsupported(Reason.SHARED_STUN_ANIMATION);
            }
        } catch (RuntimeException | LinkageError ignored) {
            return unsupported(Reason.MISSING_NEUTRALIZE);
        }

        final Armature armature;
        try {
            armature = patch.getArmature();
        } catch (RuntimeException | LinkageError ignored) {
            return unsupported(Reason.INCOMPATIBLE_ARMATURE);
        }
        if (!(armature instanceof HumanoidArmature) && !customExecution) {
            return unsupported(Reason.INCOMPATIBLE_ARMATURE);
        }
        // The EFPI biped/spider animation paths require a usable Epic Fight
        // joint tree. Do not constrain arbitrary external CustomExecuteEntity
        // implementations to the built-in biped/spider skeleton layouts.
        if ((armature instanceof HumanoidArmature || armature instanceof SpiderArmature)
                && !validJointHierarchy(armature.rootJoint, armature.getJointNumber())) {
            return unsupported(Reason.INVALID_ARMATURE_STRUCTURE);
        }

        try {
            var animator = patch.getAnimator();
            if (animator == null) return pending(Reason.ANIMATOR_NOT_READY);
            if (animator.getPlayerFor(null) == null) return pending(Reason.ANIMATION_PLAYER_NOT_READY);
        } catch (RuntimeException | LinkageError ignored) {
            return pending(Reason.ANIMATOR_NOT_READY);
        }
        return READY;
    }

    /** CE is the authority on whether the current animation permits execution.
     * Callers still require a distinct neutralize animation before admitting a mob.
     */
    public static boolean isGuardBreakActive(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            return current != null && ExecutionHandler.isTargetGuardBreak(current.getRealAnimation(), patch);
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("mob guard-break detection", failure);
            return false;
        }
    }

    /** Stricter read-only check for external arbitration: do not claim an ended clip
     * in the interval before the next Posture tick releases ownership. */
    public static boolean isGuardBreakPlaying(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            return current != null && !current.isEnd()
                    && ExecutionHandler.isTargetGuardBreak(current.getRealAnimation(), patch);
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("external guard-break playback detection", failure);
            return false;
        }
    }

    /** Inspect native playback without invoking modifiers or changing its state. */
    public static NeutralizeWatchdog.Sample neutralizeSample(LivingEntityPatch<?> patch) {
        if (patch == null) return NeutralizeWatchdog.Sample.inactive();
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            if (current == null) return NeutralizeWatchdog.Sample.unknown();
            if (current.isEnd() || !ExecutionHandler.isTargetGuardBreak(current.getRealAnimation(), patch)) {
                return NeutralizeWatchdog.Sample.inactive();
            }
            var play = current.getAnimation();
            if (play == null || play.isEmpty()) return NeutralizeWatchdog.Sample.unknown();
            var animation = play.get();
            // Store text only, never a player, patch or animation object in
            // the weak entity-state map. Link and real clips are distinct.
            String phase = animation.getClass().getName() + ":" + play.registryName()
                    + ":" + current.getRealAnimation().registryName();
            return new NeutralizeWatchdog.Sample(true, false, phase,
                    current.getElapsedTime(), animation.getTotalTime(), animation.isRepeat());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("mob neutralize playback observation", failure);
            return NeutralizeWatchdog.Sample.unknown();
        }
    }

    /** Non-mutating, exact playback identity for this one EFPI combat lease. */
    public static GuardBreakPlayback.Sample guardBreakControlSample(LivingEntityPatch<?> patch) {
        if (patch == null) return GuardBreakPlayback.Sample.inactive();
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            if (current == null || current.isEnd() || !((Object) current instanceof GuardBreakPlayback epoch))
                return GuardBreakPlayback.Sample.inactive();
            var real = current.getRealAnimation();
            var play = current.getAnimation();
            if (!ExecutionHandler.isTargetGuardBreak(real, patch) || play == null || play.isEmpty())
                return GuardBreakPlayback.Sample.inactive();
            var animation = play.get();
            return new GuardBreakPlayback.Sample(current, epoch.efpi$playbackEpoch(), real,
                    animation.isLinkAnimation(), true, current.getElapsedTime(),
                    animation.getTotalTime(), animation.isRepeat());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("guard break combat playback observation", failure);
            return GuardBreakPlayback.Sample.inactive();
        }
    }

    // Class-based optional providers: no optional class linkage or animation-name
    // heuristics. All weapons and mobs using the verified victim type are covered.
    // Ordinary ActionAnimation/LongHitAnimation must not count as execution.
    private static final Set<String> INDEPENDENT_VICTIM_TYPES = Set.of(
            "net.corruptdog.cdm.api.animation.types.ExecutedAnimation");
    private static final ClassValue<Boolean> INDEPENDENT_VICTIM_CLASS = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                if (INDEPENDENT_VICTIM_TYPES.contains(current.getName())) return true;
            }
            return false;
        }
    };

    /** Actual non-ended victim playback of an independently verified execution provider. */
    public static boolean hasIndependentExecutionPlayback(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null || player.isEnd()) return false;
            var animation = player.getRealAnimation();
            return available(animation) && INDEPENDENT_VICTIM_CLASS.get(animation.get().getClass());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("independent execution playback probe", failure);
            return false;
        }
    }

    /** Sample independent victim playback without granting execution ownership or mutating the animator. */
    public static NeutralizeWatchdog.Sample independentExecutionSample(LivingEntityPatch<?> patch) {
        if (!hasIndependentExecutionPlayback(patch)) return NeutralizeWatchdog.Sample.inactive();
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            var play = current.getAnimation();
            if (play == null || play.isEmpty()) return NeutralizeWatchdog.Sample.unknown();
            var animation = play.get();
            String phase = animation.getClass().getName() + ":" + play.registryName()
                    + ":" + current.getRealAnimation().registryName();
            return new NeutralizeWatchdog.Sample(true, false, phase,
                    current.getElapsedTime(), animation.getTotalTime(), animation.isRepeat());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("independent execution progress observation", failure);
            return NeutralizeWatchdog.Sample.unknown();
        }
    }

    /** A live victim clip may outlast CE's task. Check playback rather than
     * estimating duration from totalTick or an animation asset's nominal length. */
    public static boolean isExecutionVictimAnimationActive(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            if (current == null || current.isEnd()) return false;
            var animation = current.getRealAnimation();
            return available(animation) && animation.get() instanceof ExecutionHitAnimation;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("mob execution-animation detection", failure);
            return false;
        }
    }

    /** Check the animation reference independently of patch/Animator readiness. */
    public static boolean hasDistinctNeutralize(LivingEntityPatch<?> patch) {
        if (patch == null) return false;
        try {
            AssetAccessor<? extends StaticAnimation> neutralize = patch.getHitAnimation(StunType.NEUTRALIZE);
            return available(neutralize)
                    && !neutralize.get().isInvalid()
                    && !sameAnimation(neutralize, patch.getHitAnimation(StunType.SHORT))
                    && !sameAnimation(neutralize, patch.getHitAnimation(StunType.LONG));
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    /**
     * Conservative geometry checks, without requiring any particular joint
     * names or counts (which differ across legitimate modded armatures).
     */
    static boolean validJointHierarchy(Joint root, int declaredJointCount) {
        if (root == null || declaredJointCount <= 0) return false;
        IdentityHashMap<Joint, Boolean> visited = new IdentityHashMap<>();
        Set<Integer> ids = new HashSet<>();
        ArrayDeque<Joint> pending = new ArrayDeque<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            Joint joint = pending.removeLast();
            if (visited.put(joint, Boolean.TRUE) != null || !ids.add(joint.getId())
                    || joint.getId() < 0 || joint.getId() >= declaredJointCount
                    || visited.size() > declaredJointCount || !finite(joint.getLocalTransform())) {
                return false;
            }
            if (joint.getSubJoints() == null) return false;
            for (Joint child : joint.getSubJoints()) {
                if (child == null) return false;
                pending.add(child);
            }
        }
        return !ids.isEmpty();
    }

    private static boolean finite(OpenMatrix4f m) {
        return m != null && Float.isFinite(m.m00) && Float.isFinite(m.m01)
                && Float.isFinite(m.m02) && Float.isFinite(m.m03)
                && Float.isFinite(m.m10) && Float.isFinite(m.m11)
                && Float.isFinite(m.m12) && Float.isFinite(m.m13)
                && Float.isFinite(m.m20) && Float.isFinite(m.m21)
                && Float.isFinite(m.m22) && Float.isFinite(m.m23)
                && Float.isFinite(m.m30) && Float.isFinite(m.m31)
                && Float.isFinite(m.m32) && Float.isFinite(m.m33);
    }

    private static boolean available(AssetAccessor<? extends StaticAnimation> animation) {
        return animation != null && !animation.isEmpty();
    }

    private static boolean sameAnimation(AssetAccessor<? extends StaticAnimation> first,
                                         AssetAccessor<? extends StaticAnimation> second) {
        if (first == second) return true;
        if (first == null || second == null) return false;
        try {
            return first.registryName() != null && first.registryName().equals(second.registryName());
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static Result unsupported(Reason reason) {
        return new Result(Status.UNSUPPORTED, reason);
    }

    private static Result pending(Reason reason) {
        return new Result(Status.PENDING, reason);
    }

    private PostureExecutionEligibility() {}
}

