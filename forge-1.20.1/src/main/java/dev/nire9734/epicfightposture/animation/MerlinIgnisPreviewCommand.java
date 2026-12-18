package dev.nire9734.epicfightposture.animation;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import yesman.epicfight.api.animation.ServerAnimator;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Operator-only, opt-in diagnostic and isolated visual preview. No events or per-tick hooks.
 * Unknown optional addon layout is a rejection, not permission to interrupt combat. */
@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MerlinIgnisPreviewCommand {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PATCH = "org.merlin204.meb.entity.ignis.IgnisPatch";
    private static final String ENTITY = "com.github.L_Ender.cataclysm.entity.AnimationMonster.BossMonsters.Ignis_Entity";
    private static final String GOAL = "com.merlin204.avalon.entity.ai.AvalonAnimatedAttackGoal";

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!MerlinIgnisPreviewAnimations.enabledProfile()) return;
        event.getDispatcher().register(Commands.literal("efpi_ignis_preview")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("target", EntityArgument.entity())
                        .then(Commands.literal("status").executes(c -> inspect(c.getSource(), EntityArgument.getEntity(c, "target"), null, false)))
                        .then(Commands.literal("neutralize").executes(c -> inspect(c.getSource(), EntityArgument.getEntity(c, "target"),
                                MerlinIgnisPreviewAnimations.neutralizePreview(), true)))
                        .then(Commands.literal("victim").executes(c -> inspect(c.getSource(), EntityArgument.getEntity(c, "target"),
                                MerlinIgnisPreviewAnimations.victimPreview(), true)))));
    }

    private static int inspect(CommandSourceStack source, Entity entity, AssetAccessor<? extends StaticAnimation> requested, boolean play) {
        try {
            if (!MerlinIgnisPreviewAnimations.enabledProfile() || !(entity instanceof Mob mob)
                    || entity.level().isClientSide || !ENTITY.equals(entity.getClass().getName())) {
                return message(source, "WRONG_PROFILE_OR_TARGET", false);
            }
            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            if (patch == null || !PATCH.equals(patch.getClass().getName()) || patch.getOriginal() != entity)
                return message(source, "WRONG_PATCH", false);
            var animator = patch.getAnimator();
            var current = animator == null ? null : animator.getPlayerFor(null);
            var real = current == null ? null : current.getRealAnimation();
            var playing = current == null ? null : current.getAnimation();
            var state = patch.getEntityState();
            // EF ServerAnimator does not advance client locomotion clips. Its genuine
            // quiescent sentinel is EMPTY_ANIMATION; after a completed action it soft-pauses
            // that sentinel (which can already be ended). Never infer quiescence by name.
            boolean nativeServer = animator != null && animator.getClass() == ServerAnimator.class;
            Boolean queued = nativeServer ? queuedAnimation((ServerAnimator) animator) : null;
            boolean hardPaused = nativeServer && ((ServerAnimator) animator).hardPaused;
            boolean emptyPlaying = playing == Animations.EMPTY_ANIMATION;
            boolean emptyReal = real == Animations.EMPTY_ANIMATION;
            boolean passive = state != null && !state.inaction() && !state.attacking() && !state.hurt()
                    && !state.knockDown() && state.canBasicAttack();
            boolean idle = MerlinIgnisSafePoint.nativeIdle(nativeServer, emptyPlaying, emptyReal,
                    queued, hardPaused, passive);
            int phase = (Integer) entity.getClass().getMethod("getBossPhase").invoke(entity);
            Boolean combo = activeCombo(mob, patch);
            boolean living = mob.isAlive() && !mob.isRemoved() && !mob.isInvulnerable()
                    && !mob.isPassenger() && !mob.isVehicle() && mob.onGround();
            var result = MerlinIgnisSafePoint.inspect(living, phase, mob.getHealth(), mob.getMaxHealth(), idle, combo);
            String details = result + " phase=" + phase + " hp=" + mob.getHealth() + "/" + mob.getMaxHealth()
                    + " clip=" + (real == null ? "none" : real.registryName()) + " idle=" + idle + " combo=" + combo
                    + " nativeServer=" + nativeServer + " emptyPlaying=" + emptyPlaying + " emptyReal=" + emptyReal
                    + " queued=" + queued + " hardPaused=" + hardPaused + " ended=" + (current != null && current.isEnd())
                    + " inaction=" + (state != null && state.inaction())
                    + " canBasicAttack=" + (state != null && state.canBasicAttack())
                    + " neutralizeAsset=" + usable(MerlinIgnisPreviewAnimations.neutralizePreview())
                    + " victimAsset=" + usable(MerlinIgnisPreviewAnimations.victimPreview());
            if (!play || result != MerlinIgnisSafePoint.Result.READY)
                return message(source, details, result == MerlinIgnisSafePoint.Result.READY);
            // getArmature may refresh Merlin's dimensions: only query it on explicit playback, never status.
            var animation = requested == null || requested.isEmpty() ? null : requested.get();
            if (animation == null || animation.isInvalid() || animation.isRepeat()
                    || !Float.isFinite(animation.getTotalTime()) || animation.getTotalTime() <= 0F
                    || !MerlinIgnisPreviewAnimations.valid(patch.getArmature())
                    || !MerlinIgnisPreviewAnimations.valid(animation.getArmature().get()))
                return message(source, "ASSET_NOT_READY " + details, false);
            patch.playAnimationSynchronized(requested, 0F);
            // Request is not proof of native playback, successful stun or CE task creation.
            return message(source, "PREVIEW_REQUESTED " + requested.registryName() + " " + details, true);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("EFPI Ignis preview inspection failed", failure);
            return message(source, "INSPECTION_FAILED " + failure.getClass().getSimpleName(), false);
        }
    }

    private static Boolean queuedAnimation(ServerAnimator animator) throws ReflectiveOperationException {
        Field field = ServerAnimator.class.getDeclaredField("nextAnimation");
        if (!AssetAccessor.class.isAssignableFrom(field.getType())) return null;
        field.setAccessible(true);
        return field.get(animator) != null;
    }

    private static boolean usable(AssetAccessor<? extends StaticAnimation> accessor) {
        if (accessor == null || accessor.isEmpty()) return false;
        var clip = accessor.get();
        return clip != null && !clip.isInvalid() && !clip.isRepeat()
                && Float.isFinite(clip.getTotalTime()) && clip.getTotalTime() > 0F;
    }

    /** Optional private API is read only on explicit operator commands. No addon class linkage,
     * no guessing obfuscated field names, no cancellation or reset of Avalon behavior. */
    private static Boolean activeCombo(Mob mob, LivingEntityPatch<?> patch) throws ReflectiveOperationException {
        Set<Object> matches = Collections.newSetFromMap(new IdentityHashMap<>());
        int selectors = 0;
        for (Field field : Mob.class.getDeclaredFields()) {
            if (field.getType() != GoalSelector.class) continue;
            selectors++;
            field.setAccessible(true);
            GoalSelector selector = (GoalSelector) field.get(mob);
            if (selector == null) return null;
            for (var wrapped : selector.getAvailableGoals()) {
                Object goal = wrapped.getGoal();
                if (GOAL.equals(goal.getClass().getName())) matches.add(goal);
            }
        }
        if (selectors != 2 || matches.size() != 1) return null;
        Object goal = matches.iterator().next();
        Field owner = goal.getClass().getDeclaredField("mobpatch");
        owner.setAccessible(true);
        if (owner.get(goal) != patch) return null;
        Field behaviors = goal.getClass().getDeclaredField("combatBehaviors");
        behaviors.setAccessible(true);
        Object behavior = behaviors.get(goal);
        if (behavior == null || !behavior.getClass().getName().equals("com.merlin204.avalon.entity.ai.AvalonCombatBehaviors")) return null;
        Object active = behavior.getClass().getMethod("hasActivatedMove").invoke(behavior);
        return active instanceof Boolean value ? value : null;
    }

    private static int message(CommandSourceStack source, String value, boolean ok) {
        LOGGER.info("[EFPI IGNIS_PREVIEW] {}", value);
        if (ok) source.sendSuccess(() -> Component.literal(value), false);
        else source.sendFailure(Component.literal(value));
        return ok ? 1 : 0;
    }

    private MerlinIgnisPreviewCommand() {}
}
