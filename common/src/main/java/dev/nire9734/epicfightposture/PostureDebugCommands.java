package dev.nire9734.epicfightposture;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.function.Function;

/** Shared operator-only diagnostic command. No per-tick work. */
public final class PostureDebugCommands {
    private static final double RANGE = PostureCommandRayPolicy.RANGE;

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                Function<LivingEntity, PostureEngine.DebugBreakResult> breakPosture) {
        dispatcher.register(Commands.literal("efpi")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("posture")
                        .then(Commands.literal("break")
                                .executes(context -> execute(context.getSource(), breakPosture)))));
    }

    private static int execute(CommandSourceStack source,
                               Function<LivingEntity, PostureEngine.DebugBreakResult> breakPosture) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("EFPI: This command must be executed as a player."));
            return 0;
        }
        try {
            Mob target = aimedMob(player);
            if (target == null) {
                source.sendFailure(Component.literal("EFPI: No mob in line of sight within 32 blocks."));
                return 0;
            }
            PostureEngine.DebugBreakResult result;
            if (!target.isAlive() || target.isRemoved() || target.getHealth() <= 0.0F) {
                result = PostureEngine.DebugBreakResult.NOT_ALIVE;
            } else {
                result = ExecutionVictimProtection.debugProtectionReason(target);
                if (result == null) result = breakPosture.apply(target);
            }
            String name = target.getDisplayName().getString();
            if (result == PostureEngine.DebugBreakResult.SUCCESS) {
                source.sendSuccess(() -> Component.literal("EFPI: Guard break confirmed for " + name
                        + " (Posture 0)."), false);
                return 1;
            }
            String reason = switch (result) {
                case NOT_ALIVE -> "Target is dead or removed.";
                case UNSUPPORTED -> "Target does not support EFPI Posture.";
                case EXECUTING -> "Target is being executed.";
                case ALREADY_BROKEN -> "Target is already guard-broken.";
                case RECOVERING -> "Target is recovering from a guard break.";
                case BREAK_IN_PROGRESS -> "Native guard break is already in progress.";
                case BREAK_REJECTED -> "Native guard break was rejected or interrupted.";
                case SUCCESS -> throw new IllegalStateException("Unreachable");
            };
            source.sendFailure(Component.literal("EFPI: " + name + ": " + reason));
            return 0;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("posture break command", failure);
            source.sendFailure(Component.literal("EFPI: Guard break command failed; see the server log."));
            return 0;
        }
    }

    /** Raycast against actual Mob hitboxes before the first solid block collision. */
    private static Mob aimedMob(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 direction = player.getViewVector(1.0F);
        Vec3 end = eye.add(direction.scale(RANGE));
        // AABB.clip uses an open end of the segment. Extend only the hitbox
        // probe by a tiny amount; the exact squared range check remains below.
        Vec3 hitboxEnd = eye.add(direction.scale(RANGE + 1.0E-6D));
        var level = player.level();
        var block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        double wallDistance = block.getType() == HitResult.Type.MISS
                ? Double.POSITIVE_INFINITY : eye.distanceToSqr(block.getLocation());
        Mob nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (Entity candidate : level.getEntities(player, new AABB(eye, end).inflate(1.0D),
                entity -> entity instanceof Mob)) {
            AABB box = candidate.getBoundingBox();
            Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, hitboxEnd);
            if (hit.isEmpty()) continue;
            double distance = eye.distanceToSqr(hit.get());
            if (PostureCommandRayPolicy.isCloserVisibleHit(distance, wallDistance, nearestDistance)) {
                nearest = (Mob) candidate;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private PostureDebugCommands() {}

}
