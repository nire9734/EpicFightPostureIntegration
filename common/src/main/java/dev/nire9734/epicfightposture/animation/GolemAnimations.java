package dev.nire9734.epicfightposture.animation;

import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.LongHitAnimation;
import yesman.epicfight.gameasset.Armatures;

/** One registration contract and one set of native iron-golem clips for both loaders. */
public final class GolemAnimations {
    public static AnimationManager.AnimationAccessor<LongHitAnimation> GOLEM_NEUTRALIZED;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_EXECUTED_FULL;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_EXECUTED_FULL2;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_ASSASSINATION;

    public static void build(AnimationManager.AnimationBuilder builder) {
        GOLEM_NEUTRALIZED = builder.nextAccessor("iron_golem/neutralized",
                accessor -> new LongHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_EXECUTED_FULL = builder.nextAccessor("iron_golem/executed_full",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_EXECUTED_FULL2 = builder.nextAccessor("iron_golem/executed_full2",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_ASSASSINATION = builder.nextAccessor("iron_golem/assassination",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
    }

    private GolemAnimations() {}
}
