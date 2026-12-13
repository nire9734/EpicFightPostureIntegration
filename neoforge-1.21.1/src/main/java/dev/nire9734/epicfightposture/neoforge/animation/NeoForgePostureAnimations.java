package dev.nire9734.epicfightposture.neoforge.animation;

import dev.nire9734.epicfightposture.animation.ProceduralSpiderExecutionAnimation;
import dev.nire9734.epicfightposture.neoforge.EpicFightPostureNeoForge;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.LongHitAnimation;
import yesman.epicfight.gameasset.Armatures;

/** Reuses Forge's authored spider animation and registers native golem trial clips. */
@EventBusSubscriber(modid = EpicFightPostureNeoForge.MODID,
        bus = EventBusSubscriber.Bus.MOD)
public final class NeoForgePostureAnimations {
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> SPIDER_EXECUTED;
    public static AnimationManager.AnimationAccessor<LongHitAnimation> GOLEM_NEUTRALIZED;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_EXECUTED_FULL;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_EXECUTED_FULL2;
    public static AnimationManager.AnimationAccessor<ExecutionHitAnimation> GOLEM_ASSASSINATION;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerAnimations(AnimationManager.AnimationRegistryEvent event) {
        event.newBuilder(EpicFightPostureNeoForge.MODID, NeoForgePostureAnimations::build);
    }

    private static void build(AnimationManager.AnimationBuilder builder) {
        SPIDER_EXECUTED = builder.nextAccessor(
                "spider/skill/execution/executed",
                accessor -> new ProceduralSpiderExecutionAnimation(0.08F, accessor, Armatures.SPIDER));
        GOLEM_NEUTRALIZED = builder.nextAccessor("iron_golem/neutralized",
                accessor -> new LongHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_EXECUTED_FULL = builder.nextAccessor("iron_golem/executed_full",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_EXECUTED_FULL2 = builder.nextAccessor("iron_golem/executed_full2",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
        GOLEM_ASSASSINATION = builder.nextAccessor("iron_golem/assassination",
                accessor -> new ExecutionHitAnimation(0.08F, accessor, Armatures.IRON_GOLEM));
    }

    private NeoForgePostureAnimations() {}
}
