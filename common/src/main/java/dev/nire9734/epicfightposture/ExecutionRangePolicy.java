package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure math for weapon-scaled execution and assassination ranges.
 *
 * Combat Evolution uses fixed ranges (4.0 blocks for guard-break executions,
 * 2.0 for assassinations). They are scaled here by the held weapon's reach,
 * taken from its Epic Fight collider, relative to a one-handed sword, so a sword
 * keeps Combat Evolution's ranges exactly and addon weapons are covered
 * automatically. The weapon factor is bounded, then the server-wide multiplier
 * (0.5-2.0) applies. When the feature is switched off, callers pass a
 * multiplier of 0.0, which leaves Combat Evolution's ranges unchanged.
 */
public final class ExecutionRangePolicy {
    /** Shoulder-to-hand reach added to the weapon collider, in blocks. */
    static final double ARM_REACH = 0.75D;
    /** Reach of Epic Fight's SWORD collider: |center| 0.35 + half length 0.7. */
    static final double SWORD_COLLIDER_REACH = 1.05D;
    static final double REFERENCE_REACH = ARM_REACH + SWORD_COLLIDER_REACH;
    /** Weapon factor bounds: 4.0 -> 3.0..6.0 blocks, 2.0 -> 1.5..3.0 blocks at multiplier 1.0. */
    static final double MIN_WEAPON_FACTOR = 0.75D;
    static final double MAX_WEAPON_FACTOR = 1.5D;
    /** Half width of a player-sized mob; Combat Evolution's ranges assume it. */
    static final double STANDARD_HALF_WIDTH = 0.3D;
    /** Cap on the large-mob allowance, in blocks. */
    static final double MAX_SIZE_BONUS = 3.0D;
    /** Absolute displacement limit for generic, size-adjusted PvE placements. */
    static final double MAX_GENERIC_EXECUTION_TRAVEL = 8.0D;
    /**
     * Multiplier bounds. Below 0.5 bodies collide before an assassination range
     * is reached; above 2.0 Combat Evolution's teleport to the execution spot
     * becomes unnaturally long and it does not check line of sight.
     */
    public static final double MIN_MULTIPLIER = 0.5D;
    public static final double MAX_MULTIPLIER = 2.0D;

    /** Reach of an Epic Fight collider from the hand: distance to its center plus its longest half extent. */
    public static double colliderReach(double centerX, double centerY, double centerZ,
                                       double halfX, double halfY, double halfZ) {
        double center = Math.sqrt(centerX * centerX + centerY * centerY + centerZ * centerZ);
        double extent = Math.max(Math.abs(halfX), Math.max(Math.abs(halfY), Math.abs(halfZ)));
        double reach = center + extent;
        return Double.isFinite(reach) ? reach : Double.NaN;
    }

    /** Weapon factor relative to a sword; unknown reach keeps Combat Evolution's range. */
    public static double weaponFactor(double colliderReach) {
        if (!Double.isFinite(colliderReach) || colliderReach <= 0.0D) return 1.0D;
        double factor = (ARM_REACH + colliderReach) / REFERENCE_REACH;
        return Math.max(MIN_WEAPON_FACTOR, Math.min(MAX_WEAPON_FACTOR, factor));
    }

    public static boolean isEnabled(double multiplier) {
        return Double.isFinite(multiplier) && multiplier > 0.0D;
    }

    /** Scales one of Combat Evolution's ranges; disabled or invalid input returns it unchanged. */
    public static double range(double combatEvolutionRange, double multiplier, double colliderReach) {
        if (!isEnabled(multiplier) || !Double.isFinite(combatEvolutionRange) || combatEvolutionRange <= 0.0D) {
            return combatEvolutionRange;
        }
        double scaled = combatEvolutionRange * weaponFactor(colliderReach)
                * Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, multiplier));
        return Double.isFinite(scaled) && scaled > 0.0D ? scaled : combatEvolutionRange;
    }

    /**
     * Extra range for mobs wider than a player, because Combat Evolution measures
     * to the target's center: a large boss can be executed from its surface.
     */
    public static double sizeBonus(double targetWidth, double multiplier) {
        if (!isEnabled(multiplier) || !Double.isFinite(targetWidth)) return 0.0D;
        return Math.max(0.0D, Math.min(MAX_SIZE_BONUS, targetWidth / 2.0D - STANDARD_HALF_WIDTH));
    }

    /** Both switches must be enabled; vanilla server PvP takes precedence. */
    public static boolean effectivePvp(boolean efpiEnabled, boolean vanillaEnabled) {
        return efpiEnabled && vanillaEnabled;
    }

    /** Disabling PvP vetoes only player-versus-player executions and assassinations. */
    public static boolean allowsExecution(boolean playerAttacker, boolean playerTarget, boolean pvpEnabled) {
        return allowsExecution(playerAttacker, playerTarget, pvpEnabled, true);
    }

    /** Friendly-fire and other vanilla player attack restrictions remain authoritative. */
    public static boolean allowsExecution(boolean playerAttacker, boolean playerTarget, boolean pvpEnabled, boolean canHarm) {
        return !playerAttacker || !playerTarget || (pvpEnabled && canHarm);
    }

    public static final boolean DEFAULT_PVP_ASSASSINATION = false;

    /** Keep CE's original head/3D geometry for PvP and non-player executors. */
    static boolean useMobRearGeometry(boolean playerAttacker, boolean playerTarget) {
        return playerAttacker && !playerTarget;
    }

    /** Project only the angle vector onto the horizontal plane, not the distance. */
    static double mobRearVerticalComponent(double originalY) {
        return 0.0D;
    }

    /** Match CE's degree-to-radian conversion, retaining the native input on invalid yaw. */
    static float mobRearYawRadians(float originalRadians, float bodyYawDegrees) {
        return Float.isFinite(bodyYawDegrees) ? bodyYawDegrees * ((float) Math.PI / 180.0F) : originalRadians;
    }

    static final float REAR_ENTRY_RADIANS = (float) (Math.PI / 4.0D); // DIAG.4: 45 degrees
    static final float REAR_HOLD_RADIANS = (float) (Math.PI / 3.0D); // 60 degrees
    static final int REAR_GRACE_TICKS = 15;
    static final double ASSASSINATION_DISTANCE_FACTOR = 1.25D;

    static double mobAssassinationBaseRange(double nativeRange) {
        return Double.isFinite(nativeRange) && nativeRange > 0
                ? nativeRange * ASSASSINATION_DISTANCE_FACTOR : nativeRange;
    }

    // Preserve 60% of the ordinary weapon reach difference for PvE
    // assassination: 0.85..1.30 instead of 0.75..1.50.
    static final double ASSASSINATION_WEAPON_WEIGHT = 0.60D;

    static double assassinationWeaponFactor(double colliderReach) {
        return 1.0D + ASSASSINATION_WEAPON_WEIGHT * (weaponFactor(colliderReach) - 1.0D);
    }

    static double mobAssassinationRange(double nativeRange, double multiplier,
                                        double colliderReach, double targetWidth) {
        double base = mobAssassinationBaseRange(nativeRange);
        if (!isEnabled(multiplier) || !Double.isFinite(base) || base <= 0.0D) return base;
        return base * assassinationWeaponFactor(colliderReach)
                * Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, multiplier))
                + sizeBonus(targetWidth, multiplier);
    }

    /** Preserve the standard 0.6-wide target's axial range, then measure to its box. */
    static double surfaceRange(double scaledCenterRange) {
        return Math.max(0.0D, scaledCenterRange - STANDARD_HALF_WIDTH);
    }

    /** Three-dimensional point-to-AABB squared distance (zero inside the box). */
    static double surfaceDistanceSquared(double x, double y, double z,
                                         double minX, double minY, double minZ,
                                         double maxX, double maxY, double maxZ) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)
                || minX > maxX || minY > maxY || minZ > maxZ) return Double.NaN;
        double dx = Math.max(0.0D, Math.max(minX - x, x - maxX));
        double dy = Math.max(0.0D, Math.max(minY - y, y - maxY));
        double dz = Math.max(0.0D, Math.max(minZ - z, z - maxZ));
        return dx * dx + dy * dy + dz * dz;
    }

    /** Translate a surface threshold into CE's native center-distance comparison.
     * No change to CE's minimum distance or angular test. */
    static double equivalentCenterRange(double centerDistance, double surfaceDistance,
                                        double allowedSurfaceRange) {
        if (!Double.isFinite(centerDistance) || !Double.isFinite(surfaceDistance)
                || !Double.isFinite(allowedSurfaceRange)) return -1.0D;
        return centerDistance + (allowedSurfaceRange - surfaceDistance);
    }

    /** Adjust only longitudinal separation, preserving its front/rear sign.
     * Dedicated/custom execution types never call this function. */
    static double longitudinalOffset(double offset, double targetWidth) {
        if (!Double.isFinite(offset) || !Double.isFinite(targetWidth)
                || targetWidth < 0.0D || offset == 0.0D) return offset;
        return Math.copySign(Math.max(0.0D,
                Math.abs(offset) + targetWidth / 2.0D - STANDARD_HALF_WIDTH), offset);
    }

    /** Reject an excessive actual displacement, not just a large target offset. */
    static boolean genericExecutionTravelAllowed(double dx, double dy, double dz) {
        return rearDistanceAllowed(dx * dx + dy * dy + dz * dz, MAX_GENERIC_EXECUTION_TRAVEL);
    }

    /** Distance is measured in three dimensions. */
    static boolean rearDistanceAllowed(double squaredDistance, double range) {
        return Double.isFinite(squaredDistance) && squaredDistance >= 0.0D
                && Double.isFinite(range) && range >= 0.0D && squaredDistance <= range * range;
    }

    /** Horizontal rear dot product; deliberately independent of compiler local-variable layout. */
    static boolean rearAnglePasses(double x, double z, float yawRadians, float limitRadians) {
        double horizontalDistance = Math.hypot(x, z);
        if (!Double.isFinite(horizontalDistance) || horizontalDistance == 0.0D
                || !Float.isFinite(yawRadians) || !Float.isFinite(limitRadians)) return false;
        double rearDot = Math.sin(yawRadians) * (x / horizontalDistance)
                - Math.cos(yawRadians) * (z / horizontalDistance);
        return rearDot >= Math.cos(limitRadians);
    }

    /** One observed, strictly eligible target per executor, never renewed by grace itself.
     * Weak identity prevents stale entity IDs and does not keep unloaded worlds alive. */
    static final class RearGrace<T> {
        private java.lang.ref.WeakReference<T> target = new java.lang.ref.WeakReference<>(null);
        private long lastStrictTick;

        long activeAge(T current, long tick) {
            long age = tick - lastStrictTick;
            return current != null && target.get() == current && age >= 0 && age <= REAR_GRACE_TICKS
                    ? age : -1;
        }

        float angleLimit(T current, long tick, float nativeLimit) {
            if (activeAge(current, tick) >= 0) {
                return REAR_HOLD_RADIANS;
            }
            clear();
            return nativeLimit;
        }

        void observe(T current, long tick, boolean eligible, boolean strictAngle) {
            if (!eligible || current == null) {
                clear();
            } else if (strictAngle) {
                target = new java.lang.ref.WeakReference<>(current);
                lastStrictTick = tick;
            } else {
                // Do not renew a widened-angle result or transfer it to another target.
                angleLimit(current, tick, REAR_ENTRY_RADIANS);
            }
        }

        void clear() {
            target.clear();
            lastStrictTick = 0;
        }
    }

    /**
     * One registry per logical side. Neither Minecraft entity IDs nor equals/hashCode
     * identify a live executor instance (integrated client and server can share IDs).
     * Weak references avoid retaining unloaded entities; the small set of active
     * executors is pruned on each operation. Never use WeakHashMap<Entity, ...>.
     */
    static final class RearGraceRegistry<T> {
        private record Slot<T>(WeakReference<T> executor, RearGrace<T> grace) {}
        private final List<Slot<T>> slots = new ArrayList<>();

        private Slot<T> find(T executor) {
            Slot<T> found = null;
            var iterator = slots.iterator();
            while (iterator.hasNext()) {
                Slot<T> slot = iterator.next();
                T owner = slot.executor().get();
                if (owner == null) iterator.remove();
                else if (owner == executor) found = slot;
            }
            return found;
        }

        synchronized float angleLimit(T executor, T target, long tick, float nativeLimit) {
            Slot<T> slot = find(executor);
            if (slot == null) return nativeLimit;
            long age = slot.grace().activeAge(target, tick);
            if (age >= 0) return REAR_HOLD_RADIANS;
            slots.remove(slot);
            return nativeLimit;
        }

        /** Returns active grace age, or -1 when no grace remains. */
        synchronized long observe(T executor, T target, long tick, boolean eligible, boolean strict) {
            Slot<T> slot = find(executor);
            if (executor == null || target == null || !eligible) {
                if (slot != null) slots.remove(slot);
                return -1;
            }
            if (slot == null) {
                if (!strict) return -1;
                slot = new Slot<>(new WeakReference<>(executor), new RearGrace<>());
                slots.add(slot);
            }
            slot.grace().observe(target, tick, true, strict);
            long age = slot.grace().activeAge(target, tick);
            if (age < 0) slots.remove(slot);
            return age;
        }

        synchronized boolean clear(T executor) {
            Slot<T> slot = find(executor);
            return slot != null && slots.remove(slot);
        }
    }

    /** PvP assassination requires both permissions; Mob eligibility is otherwise unchanged. */
    public static boolean allowsAssassination(boolean playerAttacker, boolean playerTarget,
                                              boolean pvpAllowed, boolean assassinationEnabled) {
        return !playerAttacker || !playerTarget || (pvpAllowed && assassinationEnabled);
    }

    private ExecutionRangePolicy() {
    }
}
