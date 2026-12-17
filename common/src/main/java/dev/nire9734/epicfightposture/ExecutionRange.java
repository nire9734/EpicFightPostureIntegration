package dev.nire9734.epicfightposture;

import net.minecraft.nbt.CompoundTag;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import yesman.epicfight.api.collider.Collider;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.function.DoubleSupplier;
import java.util.function.BooleanSupplier;

/**
 * Runtime side of {@link ExecutionRangePolicy}, called from the Combat Evolution
 * mixins on both loaders. Reads the held weapon's Epic Fight collider through
 * its public serialized form (center and half size), so any weapon with an Epic
 * Fight capability, including addon weapons, is measured the same way.
 *
 * Any failure returns Combat Evolution's own range unchanged.
 */
public final class ExecutionRange {
    private static volatile DoubleSupplier serverMultiplier = () -> 0.0D;
    private static volatile DoubleSupplier clientMultiplier = () -> 0.0D;

    private static volatile BooleanSupplier serverPvpEnabled = () -> false;
    private static volatile BooleanSupplier clientPvpEnabled = () -> false;

    /** Server-owned PvP permission; clients fail closed until settings arrive. */
    public static void installPvpPolicy(BooleanSupplier server, BooleanSupplier client) {
        serverPvpEnabled = server;
        clientPvpEnabled = client;
    }

    private static volatile BooleanSupplier serverAssassinationEnabled = () -> false;
    private static volatile BooleanSupplier clientAssassinationEnabled = () -> false;

    public static void installAssassinationPolicy(BooleanSupplier server, BooleanSupplier client) {
        serverAssassinationEnabled = server;
        clientAssassinationEnabled = client;
    }

    /** Only rear assassinations use this additional veto. Normal executions do not. */
    public static boolean allowsAssassination(Entity attacker, Entity target) {
        if (!(attacker instanceof Player) || !(target instanceof Player)) return true;
        if (!allowsExecution(attacker, target)) return false;
        try {
            return ExecutionRangePolicy.allowsAssassination(true, true, true,
                    (attacker.level().isClientSide() ? clientAssassinationEnabled : serverAssassinationEnabled).getAsBoolean());
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Change only CE's rear-angle inputs for player-to-mob assassinations.
     * CE still owns its distance check (including custom execution positions),
     * angle threshold, and all other eligibility checks. */
    public static Vec3 assassinationDirection(Vec3 direction, LivingEntity attacker, LivingEntity target) {
        if (!ExecutionRangePolicy.useMobRearGeometry(attacker instanceof Player, target instanceof Player)) {
            return direction;
        }
        return new Vec3(direction.x, ExecutionRangePolicy.mobRearVerticalComponent(direction.y), direction.z);
    }

    /** CE stores head yaw in radians. Substitute body yaw only for PvE. */
    public static float assassinationYawRadians(float original, LivingEntity attacker, LivingEntity target) {
        if (!ExecutionRangePolicy.useMobRearGeometry(attacker instanceof Player, target instanceof Player)
                || target == null) return original;
        return ExecutionRangePolicy.mobRearYawRadians(original, target.yBodyRot);
    }

    // Explicit logical-side isolation AND weak reference identity. Equal Minecraft
    // entity IDs must never let a client lookup clear an integrated server's grace.
    private static final ExecutionRangePolicy.RearGraceRegistry<LivingEntity> CLIENT_REAR_GRACE =
            new ExecutionRangePolicy.RearGraceRegistry<>();
    private static final ExecutionRangePolicy.RearGraceRegistry<LivingEntity> SERVER_REAR_GRACE =
            new ExecutionRangePolicy.RearGraceRegistry<>();

    private static ExecutionRangePolicy.RearGraceRegistry<LivingEntity> rearGrace(LivingEntity attacker) {
        return attacker.level().isClientSide() ? CLIENT_REAR_GRACE : SERVER_REAR_GRACE;
    }

    private static void traceGrace(LivingEntity attacker, String stage, String detail) {
        try {
            AssassinationDiagnostics.record(attacker, stage, detail);
        } catch (RuntimeException | LinkageError ignored) {
            // Diagnostic output cannot alter eligibility.
        }
    }

    private static boolean mobRearPair(LivingEntity attacker, LivingEntity target) {
        return attacker instanceof Player && target != null && !(target instanceof Player)
                && attacker.isAlive() && target.isAlive() && attacker.level() == target.level();
    }

    /** Only player-to-mob checks use the EFPI geometry. PvP stays native. */
    public static boolean usesMobRearGeometry(LivingEntity attacker, LivingEntity target) {
        return attacker instanceof Player && target != null && !(target instanceof Player);
    }

    /** A CE-owned custom anchor must not be replaced by the full entity box. */
    private static Vec3 customExecutionPosition(LivingEntity attacker, LivingEntity target) {
        var targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        if (targetPatch instanceof CustomExecuteEntity custom) {
            var attackerPatch = EpicFightCapabilities.getEntityPatch(attacker, LivingEntityPatch.class);
            if (attackerPatch != null) {
                try {
                    Vec3 position = custom.getExecutionPosition(attackerPatch, targetPatch);
                    if (position != null) return position;
                } catch (NoSuchMethodError legacyCe) {
                    return null;
                }
            }
        }
        return null;
    }

    public static Vec3 mobExecutionPosition(LivingEntity attacker, LivingEntity target) {
        Vec3 custom = customExecutionPosition(attacker, target);
        return custom != null ? custom : target.position();
    }

    private static boolean ordinaryMobBox(LivingEntity attacker, LivingEntity target) {
        return usesMobRearGeometry(attacker, target) && !target.isMultipartEntity()
                && customExecutionPosition(attacker, target) == null;
    }

    private static double surfaceDistanceSquared(LivingEntity attacker, LivingEntity target) {
        Vec3 pos = attacker.position();
        AABB box = target.getBoundingBox();
        return ExecutionRangePolicy.surfaceDistanceSquared(pos.x, pos.y, pos.z,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    public static boolean usesSurfaceDistance(LivingEntity attacker, LivingEntity target) {
        try {
            return ExecutionRangePolicy.isEnabled(multiplier(attacker)) && ordinaryMobBox(attacker, target);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** EFPI's box-based fallback has no authority over custom CE anchors. */
    public static boolean allowsAssassinationFallback(LivingEntity executor, LivingEntity target) {
        try {
            return ordinaryMobBox(executor, target);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Generic placement applies only to CE built-in types, not dedicated
     * offsets, multipart targets or custom execution anchors. */
    public static boolean usesGenericPlacement(LivingEntity executor, LivingEntity target,
                                               ExecutionTypeManager.Type type) {
        try {
            return usesSurfaceDistance(executor, target) && isBuiltInExecutionType(type);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Identity, not a reused animation or a matching set of fields, defines a CE built-in type. */
    public static boolean isBuiltInExecutionType(ExecutionTypeManager.Type type) {
        if (type == null) return false;
        return type == ExecutionTypeManager.SWORD_TYPE || type == ExecutionTypeManager.DAGGER_TYPE
                || type == ExecutionTypeManager.TACHI_TYPE || type == ExecutionTypeManager.SPEAR_TYPE
                || type == ExecutionTypeManager.GREATSWORD_TYPE || type == ExecutionTypeManager.COLOSSALSWORD_TYPE
                || type == ExecutionTypeManager.ASSASSINATION_DAGGER_TYPE
                || type == ExecutionTypeManager.ASSASSINATION_COLOSSALSWORD_TYPE;
    }

    /** Called only after usesGenericPlacement; change the longitudinal offset alone. */
    public static Vec3 executionOffset(LivingEntity target, Vec3 offset) {
        if (offset == null) return null;
        double longitudinal = ExecutionRangePolicy.longitudinalOffset(offset.x, target.getBbWidth());
        return new Vec3(longitudinal, offset.y, offset.z);
    }

    /** The final CE-validated position must remain within the actual travel limit.
     * Do not clamp it: that would bypass CE's standability checks. */
    public static boolean executionDestinationAllowed(LivingEntity executor, Vec3 destination) {
        if (destination == null) return false;
        Vec3 delta = destination.subtract(executor.position());
        return ExecutionRangePolicy.genericExecutionTravelAllowed(delta.x, delta.y, delta.z);
    }

    /**
     * Called from the method-entry injection with the target position used by the installed CE version.
     */
    public static boolean mobRearGeometry(LivingEntity attacker, LivingEntity target,
                                          Vec3 executionPosition, double range) {
        if (!mobRearPair(attacker, target)) return false;
        // Apply PvE range scaling once at the common predicate, including newer
        // CE's dedicated HUD path which bypasses the legacy ModifyArg hook.
        boolean surface = usesSurfaceDistance(attacker, target);
        range = surface ? mobAssassinationSurfaceRange(attacker, range)
                : mobAssassinationRange(attacker, target, range);
        double distanceSquared = surface ? surfaceDistanceSquared(attacker, target)
                : executionPosition == null ? Double.NaN : attacker.position().distanceToSqr(executionPosition);
        boolean distanceOk = ExecutionRangePolicy.rearDistanceAllowed(distanceSquared, range);
        float limit = distanceOk
                ? assassinationAngleLimit(ExecutionRangePolicy.REAR_ENTRY_RADIANS, attacker, target) : Float.NaN;
        boolean passed = distanceOk && rearAngle(attacker, target, limit);
        try {
            AssassinationDiagnostics.geometry(attacker, target, Math.sqrt(distanceSquared),
                    surface, range, limit, distanceOk, passed);
        } catch (RuntimeException | LinkageError ignored) {
            // Diagnostics cannot change eligibility.
        }
        return passed;
    }

    private static boolean rearAngle(LivingEntity attacker, LivingEntity target, float angleLimit) {
        Vec3 direction = attacker.position().subtract(target.position());
        float yaw = assassinationYawRadians(target.getYHeadRot() * ((float) Math.PI / 180.0F), attacker, target);
        return ExecutionRangePolicy.rearAnglePasses(direction.x, direction.z, yaw, angleLimit);
    }

    /** Only a strict 45-degree result may refresh the timer. */
    private static boolean strictRearAngle(LivingEntity attacker, LivingEntity target) {
        return rearAngle(attacker, target, ExecutionRangePolicy.REAR_ENTRY_RADIANS);
    }

    /** Consult grace only after the native execution-position distance check. */
    public static float assassinationAngleLimit(float nativeLimit, LivingEntity attacker, LivingEntity target) {
        if (attacker == null) return nativeLimit;
        if (!mobRearPair(attacker, target)) {
            clearAssassinationGrace(attacker);
            return nativeLimit;
        }
        return rearGrace(attacker).angleLimit(attacker, target, attacker.tickCount, nativeLimit);
    }

    /** Client records native geometry only; the HUD still requires CE's server reply.
     * On the server, a geometry failure revokes grace, but only a full eligibility
     * success (below) may arm it. */
    public static void observeAssassinationGeometry(LivingEntity attacker, LivingEntity target, boolean passed) {
        if (!passed || !mobRearPair(attacker, target)) {
            clearAssassinationGrace(attacker);
        } else if (attacker.level().isClientSide()) {
            observeAssassinationEligibility(attacker, target, true);
        }
    }

    /** Server eligibility is authoritative; range, protection, weapon, combat state
     * and custom Mob restrictions are still evaluated by CE on every request. */
    public static void observeAssassinationEligibility(LivingEntity attacker, LivingEntity target, boolean passed) {
        if (attacker == null) return;
        if (!passed || !mobRearPair(attacker, target)) {
            clearAssassinationGrace(attacker);
            return;
        }
        boolean strict = strictRearAngle(attacker, target);
        long age = rearGrace(attacker).observe(attacker, target, attacker.tickCount, true, strict);
        if (AssassinationDiagnostics.ENABLED) traceGrace(attacker, "GRACE_OBSERVE", AssassinationDiagnostics.target(target)
                + " strict=" + strict + " age=" + age);
    }

    public static void clearAssassinationGrace(LivingEntity attacker) {
        if (attacker != null && rearGrace(attacker).clear(attacker)) {
            if (AssassinationDiagnostics.ENABLED) traceGrace(attacker, "GRACE_CLEAR", "removed=true");
        }
    }

    /** The vanilla server PvP switch is authoritative even if EFPI PvP is enabled. */
    public static boolean effectiveServerPvp(boolean efpiEnabled, MinecraftServer server) {
        return ExecutionRangePolicy.effectivePvp(efpiEnabled, server != null && server.isPvpAllowed());
    }

    /** The synchronized effective PvP permission, used by player HUDs. */
    public static boolean clientPvpEnabled() {
        try { return clientPvpEnabled.getAsBoolean(); }
        catch (RuntimeException | LinkageError failure) { return false; }
    }

    /** A shared veto for player combat, independent of range scaling. */
    public static boolean allowsExecution(Entity attacker, Entity target) {
        if (!(attacker instanceof Player player) || !(target instanceof Player victim)) return true;
        try {
            boolean enabled = attacker.level().isClientSide()
                    ? clientPvpEnabled.getAsBoolean()
                    : effectiveServerPvp(serverPvpEnabled.getAsBoolean(), attacker.getServer());
            return ExecutionRangePolicy.allowsExecution(true, true, enabled, player != victim && player.canHarmPlayer(victim));
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Server: the local config. Client: the value synchronized from the server. */
    public static void install(DoubleSupplier server, DoubleSupplier client) {
        serverMultiplier = server == null ? () -> 0.0D : server;
        clientMultiplier = client == null ? () -> 0.0D : client;
    }

    /** One of Combat Evolution's ranges, scaled by the attacker's weapon. */
    public static double scaled(Entity attacker, double combatEvolutionRange) {
        try {
            double multiplier = multiplier(attacker);
            if (!ExecutionRangePolicy.isEnabled(multiplier)) return combatEvolutionRange;
            return ExecutionRangePolicy.range(combatEvolutionRange, multiplier, weaponReach(attacker));
        } catch (RuntimeException | LinkageError failure) {
            return combatEvolutionRange;
        }
    }

    /** Shared PvE reach for acquisition and the final execution-position check. */
    public static double mobAssassinationRange(Entity attacker, Entity target, double nativeRange) {
        return mobAssassinationRangeForWidth(attacker, target == null ? Double.NaN : target.getBbWidth(), nativeRange);
    }

    /** Common surface threshold for both ray selection and final rear geometry. */
    public static double mobAssassinationSurfaceRange(Entity attacker, double nativeRange) {
        double base = mobAssassinationRangeForWidth(attacker, Double.NaN, nativeRange);
        try {
            return ExecutionRangePolicy.isEnabled(multiplier(attacker))
                    ? ExecutionRangePolicy.surfaceRange(base) : base;
        } catch (RuntimeException | LinkageError failure) {
            return base;
        }
    }

    /** Broad phase only. Preserve reach for CE custom anchors, and allow the eye
     * ray to approach from above the player's feet. Every ordinary candidate
     * is then checked against the same surface threshold as rear geometry. */
    public static double mobAssassinationSearchRange(Entity attacker, double nativeRange) {
        double legacy = mobAssassinationRangeForWidth(attacker,
                2.0D * (ExecutionRangePolicy.STANDARD_HALF_WIDTH + ExecutionRangePolicy.MAX_SIZE_BONUS),
                nativeRange);
        if (attacker instanceof LivingEntity living && ExecutionRangePolicy.isEnabled(multiplier(attacker))) {
            return Math.max(legacy, mobAssassinationSurfaceRange(attacker, nativeRange)
                    + living.getEyePosition().distanceTo(living.position()));
        }
        return legacy;
    }

    public static boolean assassinationSurfaceAllows(Player player, LivingEntity target, double nativeRange) {
        if (target == null || !usesSurfaceDistance(player, target)) return true;
        return ExecutionRangePolicy.rearDistanceAllowed(surfaceDistanceSquared(player, target),
                mobAssassinationSurfaceRange(player, nativeRange));
    }

    /** Preserve native target priority and line-of-sight. A rejected native
     * target is never substituted with a different target by this helper. */
    public static LivingEntity executionLook(Player player, double nativeRange) {
        LivingEntity target = ExecutionHandler.getEntityLookedAt(player, scaled(player, nativeRange));
        return executionLookAllows(player, target, nativeRange) ? target : null;
    }

    public static boolean executionLookAllows(Player player, LivingEntity target, double nativeRange) {
        if (target == null || !usesSurfaceDistance(player, target)) return true;
        return ExecutionRangePolicy.rearDistanceAllowed(surfaceDistanceSquared(player, target),
                ExecutionRangePolicy.surfaceRange(scaled(player, nativeRange)));
    }

    private static double mobAssassinationRangeForWidth(Entity attacker, double width, double nativeRange) {
        try {
            double multiplier = multiplier(attacker);
            return ExecutionRangePolicy.mobAssassinationRange(nativeRange, multiplier,
                    ExecutionRangePolicy.isEnabled(multiplier) ? weaponReach(attacker) : Double.NaN, width);
        } catch (RuntimeException | LinkageError failure) {
            return ExecutionRangePolicy.mobAssassinationBaseRange(nativeRange);
        }
    }

    /** Legacy call-site hooks must not double-scale the PvE predicate. */
    public static double assassinationCallRange(LivingEntity attacker, LivingEntity target, double nativeRange) {
        return usesMobRearGeometry(attacker, target) ? nativeRange : scaledToTarget(attacker, target, nativeRange);
    }

    /** As {@link #scaled}, plus an allowance for targets wider than a player. */
    public static double scaledToTarget(Entity attacker, Entity target, double combatEvolutionRange) {
        try {
            double multiplier = multiplier(attacker);
            if (!ExecutionRangePolicy.isEnabled(multiplier)) return combatEvolutionRange;
            double width = target == null ? Double.NaN : target.getBbWidth();
            double scaled = ExecutionRangePolicy.range(combatEvolutionRange, multiplier, weaponReach(attacker));
            if (attacker instanceof LivingEntity living && target instanceof LivingEntity victim
                    && ordinaryMobBox(living, victim)) {
                double centerDistance = living.position().distanceTo(victim.position());
                return ExecutionRangePolicy.equivalentCenterRange(centerDistance,
                        Math.sqrt(surfaceDistanceSquared(living, victim)), ExecutionRangePolicy.surfaceRange(scaled));
            }
            // Preserve native/custom-anchor and PvP behavior.
            return scaled + ExecutionRangePolicy.sizeBonus(width, multiplier);
        } catch (RuntimeException | LinkageError failure) {
            return combatEvolutionRange;
        }
    }

    private static double multiplier(Entity attacker) {
        if (attacker == null) return 0.0D;
        return (attacker.level().isClientSide() ? clientMultiplier : serverMultiplier).getAsDouble();
    }

    /** Hand-to-tip reach of the main-hand weapon's collider, or NaN when unknown. */
    static double weaponReach(Entity attacker) {
        if (!(attacker instanceof LivingEntity living)) return Double.NaN;
        CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(living.getMainHandItem());
        if (capability == null) return Double.NaN;
        Collider collider = capability.getWeaponCollider();
        if (collider == null) return Double.NaN;
        CompoundTag tag = collider.serialize(new CompoundTag());
        if (tag == null) return Double.NaN;
        ListTag center = tag.getList("center", Tag.TAG_DOUBLE);
        ListTag size = tag.getList("size", Tag.TAG_DOUBLE);
        if (center.size() < 3 || size.size() < 3) return Double.NaN;
        return ExecutionRangePolicy.colliderReach(
                center.getDouble(0), center.getDouble(1), center.getDouble(2),
                size.getDouble(0), size.getDouble(1), size.getDouble(2));
    }

    private ExecutionRange() {
    }
}
