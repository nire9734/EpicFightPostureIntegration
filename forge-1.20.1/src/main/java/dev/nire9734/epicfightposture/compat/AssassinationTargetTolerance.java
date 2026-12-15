package dev.nire9734.epicfightposture.compat;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * DIAG.3: conservative fallback for CE's dedicated strict assassination ray.
 * A native selection always wins. Only ordinary PvE living entities can be
 * selected by the fallback; exact entity hits (including noneligible blockers)
 * are never skipped. No change to CE's final eligibility or execution position.
 */
public final class AssassinationTargetTolerance {
    static final double PADDING = 0.25D;
    static final double RANGE = 2.0D;
    private static final double EPS = 1.0E-7D;

    public static LivingEntity find(Player player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(Vec3.directionFromRotation(player.getXRot(), player.getYRot()).scale(RANGE));
        List<Entity> entities = player.level().getEntities(player, new AABB(eye, end).inflate(1.0D),
                entity -> entity.isPickable() && !entity.isSpectator()
                        && (entity.getRootVehicle() != player.getRootVehicle() || entity.canRiderInteract()));
        double blockDistance = blockDistance(player, eye, end);

        // If the exact ray already hits a real entity before a block, the native
        // null may mean that entity is ineligible. Never select through it.
        for (Entity entity : entities) {
            Vec3 hit = intersection(entity.getBoundingBox(), eye, end);
            if (hit != null && eye.distanceToSqr(hit) <= blockDistance + EPS) return null;
        }

        LivingEntity best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Entity entity : entities) {
            if (!(entity instanceof LivingEntity target) || target instanceof Player
                    || target.isMultipartEntity() || !target.isAlive() || target.isInvulnerable()
                    || !player.canAttack(target, TargetingConditions.forCombat())) continue;
            AABB box = target.getBoundingBox();
            Vec3 aim = intersection(box.inflate(PADDING), eye, end);
            if (aim == null || eye.distanceToSqr(aim) >= blockDistance - EPS) continue;
            Vec3 actual = closestPoint(box, aim);
            double distance = eye.distanceToSqr(actual);
            if (!withinRange(distance) || !unobstructed(player, entities, target, eye, actual)) continue;
            if (distance < bestDistance - EPS
                    || (Math.abs(distance - bestDistance) <= EPS && best != null && target.getId() < best.getId())) {
                best = target;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean unobstructed(Player player, List<Entity> entities, Entity target, Vec3 eye, Vec3 actual) {
        double distance = eye.distanceToSqr(actual);
        if (blockDistance(player, eye, actual) <= distance + EPS) return false;
        for (Entity other : entities) {
            if (other == target) continue;
            Vec3 hit = intersection(other.getBoundingBox(), eye, actual);
            if (hit != null && eye.distanceToSqr(hit) <= distance + EPS) return false;
        }
        return true;
    }

    private static double blockDistance(Player player, Vec3 start, Vec3 end) {
        HitResult hit = player.level().clip(new ClipContext(start, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS
                ? Double.POSITIVE_INFINITY : start.distanceToSqr(hit.getLocation());
    }

    static Vec3 intersection(AABB box, Vec3 start, Vec3 end) {
        return box.contains(start) ? start : box.clip(start, end).orElse(null);
    }

    static Vec3 closestPoint(AABB box, Vec3 p) {
        return new Vec3(Math.max(box.minX, Math.min(box.maxX, p.x)),
                Math.max(box.minY, Math.min(box.maxY, p.y)),
                Math.max(box.minZ, Math.min(box.maxZ, p.z)));
    }

    static boolean withinRange(double squaredDistance) {
        return Double.isFinite(squaredDistance) && squaredDistance >= 0.0D && squaredDistance <= RANGE * RANGE;
    }

    /** Allow a non-entity crosshair result only if it does not indicate a nearer block. */
    public static boolean crosshairAllows(Player player, HitResult hit, LivingEntity target) {
        if (hit == null || target == null || target instanceof Player || target.isMultipartEntity()) return false;
        if (hit.getType() == HitResult.Type.MISS) return true;
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        Vec3 eye = player.getEyePosition();
        return eye.distanceToSqr(hit.getLocation()) > eye.distanceToSqr(closestPoint(target.getBoundingBox(), eye)) + EPS;
    }

    private AssassinationTargetTolerance() {}
}
