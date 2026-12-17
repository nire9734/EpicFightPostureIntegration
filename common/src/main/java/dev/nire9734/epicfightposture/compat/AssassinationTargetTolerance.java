package dev.nire9734.epicfightposture.compat;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.AssassinationDiagnostics;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Shared conservative extension of CE PvE selection.
 * Native selection wins. Fallbacks never skip a nearer exact entity or block.
 * Cached selections are local to each logical side and are not authorization.
 */
public final class AssassinationTargetTolerance {
    static final double PADDING = 0.35D;
    static final double HOLD_PADDING = 0.60D;
    static final double NATIVE_RANGE = 2.0D;
    static final int HOLD_TICKS = 5;
    private static final double EPS = 1.0E-7D;
    private static final SelectionMemory<Player, LivingEntity> CLIENT = new SelectionMemory<>();
    private static final SelectionMemory<Player, LivingEntity> SERVER = new SelectionMemory<>();
    // CE methods are not Minecraft-obfuscated. Probe once; minimum supported
    // builds do not expose the dedicated selector.
    private static final boolean DEDICATED = hasDedicatedSelector();

    private static boolean hasDedicatedSelector() {
        try {
            return ExecutionHandler.class.getDeclaredMethod("getAssassinationTarget", Player.class)
                    .getReturnType() == LivingEntity.class;
        } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
            return false;
        }
    }

    public static boolean usesDedicatedSelector() { return DEDICATED; }

    /** New CE one-argument return hook; never refresh client history here. */
    public static LivingEntity dedicated(Player player, LivingEntity nativeTarget) {
        LivingEntity selected = nativeTarget;
        String source = nativeTarget == null ? "NONE" : "NATIVE";
        try {
            if (selected == null) {
                selected = find(player);
                if (selected != null) source = "TOLERANCE";
            }
            if (!player.level().isClientSide()) {
                if (selected != null) remember(player, selected);
                else {
                    selected = held(player);
                    if (selected != null) source = "HELD";
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            selected = nativeTarget;
            source = nativeTarget == null ? "NONE" : "NATIVE";
            clear(player);
        }
        if (!ExecutionRange.assassinationSurfaceAllows(player, selected, NATIVE_RANGE)) {
            clear(player);
            selected = null;
            source = "OUT_OF_RANGE";
        }
        trace(player, "TARGET", selected, source);
        return selected;
    }

    /** New CE crosshair return hook. Preserve conflicting exact entity aim. */
    public static LivingEntity crosshair(Player player, HitResult hit, LivingEntity nativeTarget) {
        LivingEntity selected = nativeTarget;
        String source = nativeTarget == null ? "NONE" : "MATCH";
        try {
            if (selected != null) remember(player, selected);
            else {
                LivingEntity candidate = find(player);
                if (candidate != null) {
                    if (crosshairAllows(player, hit, candidate)) {
                        selected = candidate;
                        source = "TOLERANCE";
                        remember(player, selected);
                    } else clear(player);
                } else {
                    candidate = held(player);
                    if (crosshairAllows(player, hit, candidate)) {
                        selected = candidate;
                        source = "HELD";
                    } else clear(player);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            selected = nativeTarget;
            source = nativeTarget == null ? "NONE" : "MATCH";
            clear(player);
        }
        if (!ExecutionRange.assassinationSurfaceAllows(player, selected, NATIVE_RANGE)) {
            clear(player);
            selected = null;
            source = "OUT_OF_RANGE";
        }
        if (AssassinationDiagnostics.ENABLED) {
            AssassinationDiagnostics.record(player, "CROSSHAIR_MATCH",
                    "hit=" + (hit == null ? "NONE" : hit.getType()) + " target="
                    + AssassinationDiagnostics.target(selected) + " source=" + source);
        }
        return selected;
    }

    /** Shared HUD, key and server lookup on CE versions with a generic selector. */
    public static LivingEntity legacy(Player player, double nativeRange) {
        return legacyFallback(player, ExecutionHandler.getEntityLookedAt(
                player, ExecutionRange.mobAssassinationRange(player, null, nativeRange)));
    }

    public static LivingEntity legacy(Player player) {
        return legacy(player, NATIVE_RANGE);
    }

    private static LivingEntity legacyFallback(Player player, LivingEntity nativeTarget) {
        LivingEntity selected = nativeTarget;
        String source = nativeTarget == null ? "NONE" : "NATIVE";
        if (selected == null && !DEDICATED) {
            try {
                selected = select(player, null, true);
                if (selected != null) source = "TOLERANCE";
            } catch (RuntimeException | LinkageError ignored) {
                // A failed fallback leaves the native miss in place.
            }
        }
        if (!ExecutionRange.assassinationSurfaceAllows(player, selected, NATIVE_RANGE)) {
            clear(player);
            selected = null;
            source = "OUT_OF_RANGE";
        }
        trace(player, "LEGACY_TARGET", selected, source);
        return selected;
    }

    private static void trace(Player player, String stage, LivingEntity target, String source) {
        if (AssassinationDiagnostics.ENABLED)
            AssassinationDiagnostics.record(player, stage,
                    AssassinationDiagnostics.target(target) + " source=" + source);
    }

    private static SelectionMemory<Player, LivingEntity> memory(Player player) {
        return player.level().isClientSide() ? CLIENT : SERVER;
    }

    public static void remember(Player player, LivingEntity target) {
        if (player == null) return;
        if (candidate(player, target)) memory(player).remember(player, target, player.tickCount);
        else memory(player).clear(player);
    }

    public static void clear(Player player) {
        if (player != null) memory(player).clear(player);
    }

    public static LivingEntity held(Player player) {
        if (player == null) return null;
        LivingEntity previous = memory(player).recent(player, player.tickCount);
        if (!candidate(player, previous)) {
            clear(player);
            return null;
        }
        LivingEntity found = select(player, previous, false);
        if (found == null) clear(player);
        // A retained target never refreshes the expiry.
        return found;
    }

    public static LivingEntity find(Player player) {
        return select(player, null, false);
    }

    private static boolean candidate(Player player, LivingEntity target) {
        return player != null && target != null && target != player && !(target instanceof Player)
                && target.level() == player.level() && !target.isRemoved() && target.isAlive()
                && target.isPickable() && !target.isSpectator() && !target.isMultipartEntity()
                && ExecutionRange.allowsAssassinationFallback(player, target)
                && !target.isInvulnerable() && player.canAttack(target, TargetingConditions.forCombat())
                && (target.getRootVehicle() != player.getRootVehicle() || target.canRiderInteract());
    }

    /** A held-only query is allowed only on a near miss; it cannot override a fresh exact hit. */
    private static LivingEntity select(Player player, LivingEntity heldOnly, boolean legacy) {
        if (player == null || !player.isAlive() || player.isSpectator()) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 view = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        double searchRange = ExecutionRange.mobAssassinationSearchRange(player, NATIVE_RANGE);
        Vec3 end = eye.add(view.scale(searchRange));
        List<Entity> entities = player.level().getEntities(player, new AABB(eye, end).inflate(1.0D),
                entity -> entity.isPickable() && !entity.isSpectator()
                        && (entity.getRootVehicle() != player.getRootVehicle() || entity.canRiderInteract()));
        double blockDistance = blockDistance(player, eye, end);
        Entity exact = null;
        Vec3 exactPoint = null;
        double exactDistance = blockDistance;
        for (Entity entity : entities) {
            Vec3 hit = intersection(entity.getBoundingBox(), eye, end);
            if (hit == null) continue;
            double distance = eye.distanceToSqr(hit);
            if (distance >= blockDistance - EPS) continue;
            if (exact == null || distance < exactDistance - EPS
                    || (Math.abs(distance - exactDistance) <= EPS && entity.getId() < exact.getId())) {
                exact = entity;
                exactPoint = hit;
                exactDistance = distance;
            }
        }
        if (exact != null) {
            // A null native result inside its original range can be a deliberate
            // native rejection. Never override it or select behind that entity.
            if (heldOnly != null || (!legacy && exactDistance <= NATIVE_RANGE * NATIVE_RANGE + EPS)
                    || !(exact instanceof LivingEntity target) || !candidate(player, target)
                    || !ExecutionRange.assassinationSurfaceAllows(player, target, NATIVE_RANGE)
                    || !withinRange(exactDistance, fallbackRange(player, target))
                    || !unobstructed(player, entities, target, eye, exactPoint)) return null;
            return target;
        }

        LivingEntity best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Entity entity : entities) {
            if (!(entity instanceof LivingEntity target) || !candidate(player, target)
                    || (heldOnly != null && target != heldOnly)
                    || !ExecutionRange.assassinationSurfaceAllows(player, target, NATIVE_RANGE)) continue;
            AABB box = target.getBoundingBox();
            double targetRange = fallbackRange(player, target);
            if (!Double.isFinite(targetRange)) continue;
            Vec3 targetEnd = eye.add(view.scale(targetRange));
            Vec3 aim = intersection(box.inflate(heldOnly == null ? PADDING : HOLD_PADDING), eye, targetEnd);
            if (aim == null || eye.distanceToSqr(aim) >= blockDistance - EPS) continue;
            Vec3 actual = closestPoint(box, aim);
            double distance = eye.distanceToSqr(actual);
            if (!withinRange(distance, targetRange) || !unobstructed(player, entities, target, eye, actual)) continue;
            if (distance < bestDistance - EPS
                    || (Math.abs(distance - bestDistance) <= EPS && best != null && target.getId() < best.getId())) {
                best = target;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static double fallbackRange(Player player, LivingEntity target) {
        return ExecutionRange.usesSurfaceDistance(player, target)
                ? ExecutionRange.mobAssassinationSurfaceRange(player, NATIVE_RANGE)
                    + player.getEyePosition().distanceTo(player.position())
                : ExecutionRange.mobAssassinationRange(player, target, NATIVE_RANGE);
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

    static boolean withinRange(double squaredDistance, double range) {
        return Double.isFinite(squaredDistance) && squaredDistance >= 0.0D
                && Double.isFinite(range) && range >= 0.0D && squaredDistance <= range * range;
    }

    /** Preserve exact entity aim. A non-entity aim must not indicate a nearer block. */
    public static boolean crosshairAllows(Player player, HitResult hit, LivingEntity target) {
        if (hit == null || !candidate(player, target)) return false;
        if (hit instanceof EntityHitResult entityHit) return entityHit.getEntity() == target;
        if (hit.getType() == HitResult.Type.MISS) return true;
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        Vec3 eye = player.getEyePosition();
        return eye.distanceToSqr(hit.getLocation()) > eye.distanceToSqr(closestPoint(target.getBoundingBox(), eye)) + EPS;
    }

    /** Weak reference identity and an absolute deadline, never entity equals/hashCode. */
    static final class SelectionMemory<P, T> {
        private record Slot<P, T>(WeakReference<P> player, WeakReference<T> target, long tick) {}
        private final List<Slot<P, T>> slots = new ArrayList<>();

        synchronized void remember(P player, T target, long tick) {
            clear(player);
            if (player != null && target != null)
                slots.add(new Slot<>(new WeakReference<>(player), new WeakReference<>(target), tick));
        }

        synchronized T recent(P player, long tick) {
            T result = null;
            var it = slots.iterator();
            while (it.hasNext()) {
                Slot<P, T> slot = it.next();
                P owner = slot.player().get();
                T target = slot.target().get();
                if (owner == null || target == null) {
                    it.remove();
                } else if (owner == player) {
                    long age = tick - slot.tick();
                    if (age >= 0 && age <= HOLD_TICKS) result = target;
                    else it.remove();
                }
            }
            return result;
        }

        synchronized void clear(P player) {
            slots.removeIf(slot -> slot.player().get() == null || slot.target().get() == null
                    || slot.player().get() == player);
        }
    }

    private AssassinationTargetTolerance() {}
}
