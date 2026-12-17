package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.animation.GolemAnimations;
import dev.nire9734.epicfightposture.animation.ProceduralSpiderExecutionAnimation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.gameassets.ExecutionSkillAnimations;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Rotation correction only; CE retains placement, playback and task ownership. */
public final class ExecutionYawProtection {
    public interface Host {
        ExecutionYawLease efpi$executionYawLease();
    }

    private record Playback(String clip, boolean locked) {}

    private static boolean same(AssetAccessor<? extends StaticAnimation> a,
                                AssetAccessor<? extends StaticAnimation> b) {
        return a != null && b != null && (a == b || a.registryName().equals(b.registryName()));
    }

    private static Playback playback(Mob mob) {
        if (!mob.isAlive() || mob.isRemoved() || mob.isMultipartEntity()) return null;
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
        if (patch == null) return null;
        var player = patch.getAnimator().getPlayerFor(null);
        if (player == null || player.isEnd()) return null;
        var clip = player.getRealAnimation();
        if (clip == null || clip.isEmpty()) return null;
        boolean own = same(clip, GolemAnimations.GOLEM_EXECUTED_FULL)
                || same(clip, GolemAnimations.GOLEM_EXECUTED_FULL2)
                || same(clip, GolemAnimations.GOLEM_ASSASSINATION)
                || clip.get() instanceof ProceduralSpiderExecutionAnimation;
        boolean standard = !(patch instanceof CustomExecuteEntity)
                && (same(clip, ExecutionSkillAnimations.EXECUTED_FULL)
                || same(clip, ExecutionSkillAnimations.EXECUTED_FULL2)
                || same(clip, ExecutionSkillAnimations.ASSASSINATION));
        if (!own && !standard) return null;
        return new Playback(clip.registryName().toString(), patch.getEntityState().turningLocked());
    }

    /** Called from the existing adopted-task confirmation, after CE set its yaw. */
    public static boolean confirmed(LivingEntity target) {
        if (!(target instanceof Mob mob) || mob.level().isClientSide()
                || !(mob instanceof Host host)) return false;
        ExecutionYawLease lease = host.efpi$executionYawLease();
        lease.clear();
        try {
            Playback play = playback(mob);
            if (play == null || !lease.begin(play.clip(), mob.getYRot())) return false;
            // The first animation tick may not yet have published its state.
            // Do not write until the actual playback says turning is locked.
            if (play.locked()) applyServer(mob, lease.yaw());
            return true;
        } catch (RuntimeException | LinkageError failure) {
            lease.clear();
            HookGuard.report("execution yaw confirmation", failure);
            return false;
        }
    }

    /** Before/after the Mob tick, and after native server AI/head-turn updates.
     * Server holds the CE-confirmed yaw. Client follows the native synchronized
     * entity yaw, rather than guessing the initial angle from its stale body yaw.
     * Never modifies bone transforms, AI goals, position, pitch or animation time.
     */
    public static void correct(Mob mob, boolean afterTick) {
        if (!(mob instanceof Host host)) return;
        ExecutionYawLease lease = host.efpi$executionYawLease();
        boolean client = mob.level().isClientSide();
        if (!client && !lease.armed()) return;
        if (client && !afterTick) return;
        try {
            Playback play = playback(mob);
            if (client) {
                if (play != null && play.locked()) applyClient(mob);
            } else if (lease.retain(play == null ? null : play.clip(), play != null && play.locked())) {
                applyServer(mob, lease.yaw());
            }
        } catch (RuntimeException | LinkageError failure) {
            lease.clear();
            HookGuard.report("execution yaw correction", failure);
        }
    }

    private static void applyServer(Mob mob, float yaw) {
        if (!Float.isFinite(yaw)) return;
        if (mob.getYRot() != yaw) mob.setYRot(yaw);
        mob.yRotO = yaw;
        mob.yBodyRot = yaw;
        mob.yBodyRotO = yaw;
        mob.yHeadRot = yaw;
        mob.yHeadRotO = yaw;
    }

    private static void applyClient(Mob mob) {
        float yaw = mob.getYRot();
        if (!Float.isFinite(yaw)) return;
        float previous = Float.isFinite(mob.yRotO) ? mob.yRotO : yaw;
        // Keep Minecraft's own entity-yaw interpolation intact.
        mob.yBodyRot = yaw;
        mob.yBodyRotO = previous;
        mob.yHeadRot = yaw;
        mob.yHeadRotO = previous;
    }

    private ExecutionYawProtection() {}
}
