package dev.nire9734.epicfightposture.compat.golem;

import dev.nire9734.epicfightposture.animation.GolemAnimations;
import dev.nire9734.epicfightposture.ExecutionRange;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.gameassets.ExecutionSkillAnimations;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.model.armature.IronGolemArmature;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Native iron-golem compatibility. Keep CE attack clips, timings and normal eligibility. */
public final class GolemExecutionSupport {
    public static boolean isGolem(LivingEntityPatch<?> patch) {
        try {
            return patch != null && patch.getOriginal() != null
                    && patch.getOriginal().getType() == EntityType.IRON_GOLEM
                    && patch.getArmature() instanceof IronGolemArmature;
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    public static boolean isCompatible(LivingEntityPatch<?> patch) {
        if (!isGolem(patch)) return false;
        return available(GolemAnimations.GOLEM_NEUTRALIZED)
                && available(GolemAnimations.GOLEM_EXECUTED_FULL)
                && available(GolemAnimations.GOLEM_EXECUTED_FULL2)
                && available(GolemAnimations.GOLEM_ASSASSINATION);
    }

    /** CE's default Mob eligibility, evaluated directly to avoid interface-super
     * dispatch from a merged Mixin. The loader supplies CE's own boss tag. */
    public static boolean canBeAssassinate(LivingEntityPatch<?> targetPatch, TagKey<EntityType<?>> bosses) {
        return isCompatible(targetPatch)
                && targetPatch.getOriginal() instanceof Mob mob && mob.getTarget() == null
                && !mob.getType().is(bosses);
    }

    private static boolean available(AnimationAccessor<? extends StaticAnimation> animation) {
        try {
            return animation != null && !animation.isEmpty() && !animation.get().isInvalid();
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private static boolean same(AnimationAccessor<? extends StaticAnimation> a,
                                AnimationAccessor<? extends StaticAnimation> b) {
        return a != null && b != null && (a == b || a.registryName().equals(b.registryName()));
    }

    public static AnimationAccessor<ExecutionHitAnimation> victim(ExecutionTypeManager.Type type) {
        // Only CE's own built-in types may be rebuilt with the legacy constructor.
        // An add-on can reuse the same clip but supply independent offsets and metadata.
        if (!ExecutionRange.isBuiltInExecutionType(type)) return null;
        var original = type.executedAnimation();
        if (same(original, ExecutionSkillAnimations.EXECUTED_FULL)) return GolemAnimations.GOLEM_EXECUTED_FULL;
        if (same(original, ExecutionSkillAnimations.EXECUTED_FULL2)) return GolemAnimations.GOLEM_EXECUTED_FULL2;
        if (same(original, ExecutionSkillAnimations.ASSASSINATION)) return GolemAnimations.GOLEM_ASSASSINATION;
        return null;
    }

    /** Validate the actual type selected by CE before it posts a start event or moves entities. */
    public static boolean allowsPlacement(LivingEntity target, ExecutionTypeManager.Type type) {
        if (target == null || target.getType() != EntityType.IRON_GOLEM) return true;
        try {
            var patch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            return !isGolem(patch) || allowsExecutionType(patch, type);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Check the final CE type, including item, category and entity overrides. */
    public static boolean allowsExecutionType(LivingEntityPatch<?> patch, ExecutionTypeManager.Type type) {
        if (!isGolem(patch)) return true;
        var animation = type == null ? null : type.executedAnimation();
        if (!available(animation)) return false;
        try {
            return animation.get().getArmature().get() instanceof IronGolemArmature;
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    public static ExecutionTypeManager.Type replaceVictimAnimation(LivingEntityPatch<?> patch,
                                                                   ExecutionTypeManager.Type type) {
        if (!isCompatible(patch)) return type;
        var animation = victim(type);
        if (animation == null) return type;
        Vec3 offset = type.offset();
        // CE offset.x is longitudinal. Enlarge front/rear separation by 0.4 blocks,
        // preserving its sign, lateral offset, and rotation.
        double longitudinal = offset.x == 0.0 ? 0.0 : offset.x + Math.copySign(0.40, offset.x);
        return new ExecutionTypeManager.Type(type.executionAnimation(), animation,
                new Vec3(longitudinal, offset.y, offset.z), type.rotationOffset(), type.totalTick());
    }

    private GolemExecutionSupport() {}
}
