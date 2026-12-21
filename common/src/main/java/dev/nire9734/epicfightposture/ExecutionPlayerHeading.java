package dev.nire9734.epicfightposture;

import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import yesman.epicfight.api.animation.property.AnimationProperty.ActionAnimationProperty;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/**
 * Preserve CE's already-installed model heading when EF's ordinary PlayerPatch
 * tick would release it merely because the current state allows turning.
 * No yaw writes, no camera lock, no new state or packets. Explicit animation
 * yaw changes and explicit calls to disableModelYRot elsewhere stay native.
 */
public final class ExecutionPlayerHeading {
    private ExecutionPlayerHeading() {}

    public static boolean retainOnNativeRelease(PlayerPatch<?> patch, boolean synchronize) {
        if (synchronize || patch == null) return false;
        try {
            var actor = patch.getOriginal();
            if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.isPassenger()
                    || !Float.isFinite(patch.getYRot())) return false;
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null || player.isEnd()) return false;
            var clip = player.getRealAnimation();
            if (clip == null || clip.isEmpty() || clip.registryName() == null
                    || !clip.registryName().getNamespace().equals("combat_evolution")) return false;
            var animation = clip.get();
            // No addon subclasses or replacement semantics; respect an explicit
            // request to derive orientation from the camera.
            if (animation == null || animation.getClass() != ExecutionAttackAnimation.class
                    || animation.getProperty(ActionAnimationProperty.SYNC_CAMERA).orElse(false)) return false;
            // Server validates the actual adopted task. Client has only EF's
            // synchronized animation and model yaw; never invents a new angle.
            boolean client = actor.level().isClientSide();
            return retain(client, true, !client && ExecutionTaskState.confirmedExecutorClip(actor, clip.registryName().toString()),
                    patch.getEntityState().inaction());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE player model heading", failure);
            return false;
        }
    }

    static boolean retain(boolean client, boolean exactNativeClip, boolean confirmed, boolean inaction) {
        return exactNativeClip && inaction && (client || confirmed);
    }
}
