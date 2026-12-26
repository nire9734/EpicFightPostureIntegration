package dev.nire9734.epicfightposture.compat.golem;

import dev.nire9734.epicfightposture.animation.GolemAnimations;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.ExecutionInputAuthority;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.gameassets.ExecutionSkillAnimations;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.model.armature.IronGolemArmature;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.entitypatch.mob.IronGolemPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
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

    /**
     * Called only after CE's ordinary resolver actually selected its category or item
     * candidate and the native custom-type hook declined it. All higher-priority
     * entity/API/datapack paths have already been bypassed by CE itself.
     * Reuse the complete canonical golem pair, including its placement/timing.
     *
     * Do not transform entity/explicit force/assassination types here.
     * Item results are checked as actual pairs before considering corroborated category evidence.
     * Only a valid humanoid victim on a noncanonical category result is a
     * known mismatch; unknown rigs and invalid assets remain rejected.
     */
    public static ExecutionTypeManager.Type categoryCandidate(WeaponCategory category,
            LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            ExecutionTypeManager.Type selected) {
        return declinedCandidate(category, executor, target, selected, false);
    }

    public static ExecutionTypeManager.Type itemCandidate(WeaponCategory category, LivingEntityPatch<?> executor,
            LivingEntityPatch<?> target, ExecutionTypeManager.Type selected) {
        return declinedCandidate(category, executor, target, selected, true);
    }

    private static ExecutionTypeManager.Type declinedCandidate(WeaponCategory category,
            LivingEntityPatch<?> executor, LivingEntityPatch<?> target,
            ExecutionTypeManager.Type selected, boolean itemSpecific) {
        if (selected == null || target == null || target.getClass() != IronGolemPatch.class) {
            GolemExecutionDiagnostics.resolution(executor, target, "PATCH_OR_TYPE", category, selected);
            return selected;
        }
        try {
            if (ExecutionRange.isBuiltInExecutionType(selected)) {
                GolemExecutionDiagnostics.resolution(executor, target, "BUILTIN", category, selected);
                return selected;
            }
            if (!isCompatible(target)) {
                GolemExecutionDiagnostics.resolution(executor, target, "TARGET_NOT_READY", category, selected);
                return selected;
            }
            if (executor == null || !(executor.getOriginal() instanceof Player)) {
                GolemExecutionDiagnostics.resolution(executor, target, "EXECUTOR_NOT_PLAYER", category, selected);
                return selected;
            }
            // Some weapon addons supply a different implementation of the
            // player armature (Avalon can override this getter). Check the
            // actual layout against the canonical attack, not its Java class.
            // Read once: an external getter can update the entity hitbox.
            Armature executorRig = executor.getArmature();
            if (executorRig == null) {
                GolemExecutionDiagnostics.resolution(executor, target, "EXECUTOR_RIG_MISSING", category, selected);
                return selected;
            }
            var originalVictim = selected.executedAnimation();
            if (!available(originalVictim)) {
                GolemExecutionDiagnostics.resolution(executor, target, "VICTIM_UNAVAILABLE", category, selected);
                return selected;
            }
            if (!(originalVictim.get().getArmature().get() instanceof HumanoidArmature)) {
                GolemExecutionDiagnostics.resolution(executor, target, "VICTIM_NOT_HUMANOID", category, selected);
                return selected;
            }

            // Existing standard categories keep their proven fallback.
            // For other categories, first resolve an actual native clip pair
            // alias, then an audited external pair family. Do not call CE's
            // category resolver again, or infer from an item's name.
            GolemCategoryFallbackPolicy.Pair pair = itemSpecific ? null : standardPair(category);
            if (pair == null) {
                var originalAttack = selected.executionAnimation();
                if (available(originalAttack)
                        && ExecutionInputAuthority.isNativeExecutorAnimation(originalAttack.get())
                        && originalVictim.get().getClass() == ExecutionHitAnimation.class
                        && originalAttack.get().getArmature().get() instanceof HumanoidArmature) {
                    String attackId = originalAttack.registryName().toString();
                    String victimId = originalVictim.registryName().toString();
                    pair = nativeAlias(selected);
                    if (pair == null) pair = GolemCategoryFallbackPolicy.observedPair(attackId, victimId);
                    if (pair == null) {
                        var offset = selected.offset();
                        if (GolemCategoryFallbackPolicy.validInferenceMetadata(offset.x, offset.y, offset.z,
                                selected.rotationOffset(), selected.totalTick())) {
                            var standard = standardPair(category);
                            if (category == CapabilityItem.WeaponCategories.GREATSWORD)
                                standard = GolemCategoryFallbackPolicy.Pair.GREATSWORD;
                            String categoryName = category == null ? null : category.toString();
                            var categoryEvidence = standard != null ? standard
                                    : GolemCategoryFallbackPolicy.semanticFamily(categoryName);
                            if (GolemCategoryFallbackPolicy.hasKnownVictim(victimId)) {
                                // Known victim, but different attack: compare actual registered
                                // Type metadata rather than guessing from distance or clip names.
                                var sources = registeredSamePlacementAttacks(selected, originalVictim);
                                pair = GolemCategoryFallbackPolicy.sharedVictimPair(attackId, victimId,
                                        categoryEvidence, sources::contains);
                                if (pair != null)
                                    GolemExecutionDiagnostics.resolution(executor, target,
                                            "INFERRED_SHARED_VICTIM_" + pair, category, selected);
                            } else {
                                pair = GolemCategoryFallbackPolicy.semanticPair(categoryName, standard, attackId, victimId);
                                if (pair != null)
                                    GolemExecutionDiagnostics.resolution(executor, target,
                                            "INFERRED_CATEGORY_CLIPS_" + pair, category, selected);
                            }
                        }
                    }
                    // CE's built-in GREATSWORD category has two native
                    // alternatives. When a declined addon pair cannot be
                    // mapped more precisely, use its deterministic native family.
                    if (!itemSpecific && pair == null && category == CapabilityItem.WeaponCategories.GREATSWORD)
                        pair = GolemCategoryFallbackPolicy.Pair.GREATSWORD;
                    if (pair != null)
                        GolemExecutionDiagnostics.resolution(executor, target, "OBSERVED_PAIR_" + pair, category, selected);
                }
            }
            if (pair == null) {
                GolemExecutionDiagnostics.resolution(executor, target, itemSpecific ? "ITEM_PAIR_UNSUPPORTED" : "CATEGORY_UNSUPPORTED", category, selected);
                return selected;
            }
            var result = GolemCategoryFallbackPolicy.choose(selected, pair, standard -> {
                ExecutionTypeManager.Type canonical = canonicalType(standard);
                var attack = canonical.executionAnimation();
                var golemVictim = victim(canonical);
                // Use the existing conversion of the whole canonical type,
                // not a hybrid of the addon's attack and our victim.
                if (!available(attack) || !available(golemVictim)
                        || !(golemVictim.get().getArmature().get() instanceof IronGolemArmature)) {
                    GolemExecutionDiagnostics.resolution(executor, target, "CANONICAL_ASSET_UNAVAILABLE", category, canonical);
                    return null;
                }
                Armature attackRig = attack.get().getArmature().get();
                String mismatch = attackRig instanceof HumanoidArmature
                        ? GolemAttackerRigPolicy.mismatch(executorRig, attackRig) : "CANONICAL_NOT_HUMANOID";
                if (mismatch != null) {
                    GolemExecutionDiagnostics.resolution(executor, target,
                            "EXECUTOR_LAYOUT_MISMATCH_" + executorRig.getClass().getSimpleName()
                                    + "_" + mismatch, category, canonical);
                    return null;
                }
                GolemExecutionDiagnostics.resolution(executor, target,
                        "EXECUTOR_LAYOUT_OK_" + executorRig.getClass().getSimpleName(), category, canonical);
                var replacement = replaceVictimAnimation(target, canonical);
                return replacement != canonical && allowsExecutionType(target, replacement) ? replacement : null;
            });
            GolemExecutionDiagnostics.resolution(executor, target,
                    result == selected ? "CANONICAL_UNAVAILABLE" : "FALLBACK_APPLIED", category, result);
            return result;
        } catch (RuntimeException | LinkageError failure) {
            GolemExecutionDiagnostics.resolution(executor, target,
                    "FALLBACK_EXCEPTION_" + failure.getClass().getSimpleName(), category, selected);
            return selected;
        }
    }

    /** Read only the live CE Type registry on the rare shared-victim path;
     * never call a category/item resolver again or retain reload-stale data. */
    private static java.util.Set<String> registeredSamePlacementAttacks(ExecutionTypeManager.Type selected,
            AnimationAccessor<? extends StaticAnimation> victim) {
        java.util.Set<String> attacks = new java.util.HashSet<>();
        for (var key : ExecutionTypeManager.getExecutionTypeKeys()) {
            var source = ExecutionTypeManager.getExecutionType(key);
            if (source == null || !same(source.executedAnimation(), victim)
                    || !selected.offset().equals(source.offset())
                    || Float.compare(selected.rotationOffset(), source.rotationOffset()) != 0
                    || selected.totalTick() != source.totalTick()) continue;
            var attack = source.executionAnimation();
            if (available(attack) && ExecutionInputAuthority.isNativeExecutorAnimation(attack.get())
                    && attack.get().getArmature().get() instanceof HumanoidArmature)
                attacks.add(attack.registryName().toString());
        }
        return attacks;
    }

    private static ExecutionTypeManager.Type canonicalType(GolemCategoryFallbackPolicy.Pair pair) {
        return switch (pair) {
            case SWORD -> ExecutionTypeManager.SWORD_TYPE;
            case TACHI -> ExecutionTypeManager.TACHI_TYPE;
            case DAGGER -> ExecutionTypeManager.DAGGER_TYPE;
            case SPEAR -> ExecutionTypeManager.SPEAR_TYPE;
            case COLOSSALSWORD -> ExecutionTypeManager.COLOSSALSWORD_TYPE;
            case GREATSWORD -> ExecutionTypeManager.GREATSWORD_TYPE;
        };
    }

    private static GolemCategoryFallbackPolicy.Pair nativeAlias(ExecutionTypeManager.Type selected) {
        return GolemCategoryFallbackPolicy.uniqueCanonicalPair(pair -> {
            var nativeType = canonicalType(pair);
            return nativeType != null && same(selected.executionAnimation(), nativeType.executionAnimation())
                    && same(selected.executedAnimation(), nativeType.executedAnimation());
        }, pair -> {
            var nativeType = canonicalType(pair);
            return selected.offset().equals(nativeType.offset())
                    && Float.compare(selected.rotationOffset(), nativeType.rotationOffset()) == 0
                    && selected.totalTick() == nativeType.totalTick();
        });
    }

    private static GolemCategoryFallbackPolicy.Pair standardPair(WeaponCategory category) {
        if (category == CapabilityItem.WeaponCategories.TACHI
                || category == CapabilityItem.WeaponCategories.UCHIGATANA) return GolemCategoryFallbackPolicy.Pair.TACHI;
        if (category == CapabilityItem.WeaponCategories.SWORD
                || category == CapabilityItem.WeaponCategories.LONGSWORD) return GolemCategoryFallbackPolicy.Pair.SWORD;
        if (category == CapabilityItem.WeaponCategories.DAGGER) return GolemCategoryFallbackPolicy.Pair.DAGGER;
        if (category == CapabilityItem.WeaponCategories.SPEAR) return GolemCategoryFallbackPolicy.Pair.SPEAR;
        if (category == CapabilityItem.WeaponCategories.AXE) return GolemCategoryFallbackPolicy.Pair.COLOSSALSWORD;
        if (category == CapabilityItem.WeaponCategories.TRIDENT) return GolemCategoryFallbackPolicy.Pair.GREATSWORD;
        return null;
    }

    private GolemExecutionSupport() {}
}
