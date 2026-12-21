package dev.nire9734.epicfightposture;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Preserve native passenger graph integrity; never edit the passenger list directly. */
public final class ExecutionRideSafety {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Ride Safety");

    static boolean exactVehicle(Mob actor, Entity vehicle) {
        return vehicle == actor || vehicle instanceof Projectile projectile && projectile.getOwner() == actor;
    }

    static boolean canCancelSpawn(Mob actor, Entity entity) {
        if (ExecutionRidePolicy.canCancelSpawn(entity.getPassengers().size() > 0)) return true;
        if (ExecutionDiagnostics.enabled()) LOGGER.info("EFPI RIDE stage=SPAWN_PRESERVED targetId={} vehicle={} vehicleId={} passengers={} tick={}",
                actor.getId(), entity.getType(), entity.getId(), entity.getPassengers().size(), actor.tickCount);
        return false;
    }

    /** Invoked only at the accepted CE placement path (or exact newly adopted task).
     * Native stopRiding handles both sides and respects other mods' dismount hooks. */
    public static void beforePlacement(LivingEntity executor, LivingEntity victim) {
        HookGuard.run("execution direct dismount", () -> {
            if (!(executor instanceof Player) || !(victim instanceof Mob)
                    || !(executor.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                    || !ExecutionRidePolicy.dismount(true, executor.level() == victim.level(),
                        executor.getVehicle() == victim, true, executor.isAlive() && victim.isAlive())) return;
            if (ExecutionDiagnostics.enabled()) LOGGER.info("EFPI RIDE stage=DISMOUNT_ENTER executorId={} targetId={} ride={}",
                    executor.getId(), victim.getId(), describe(executor));
            executor.stopRiding();
            if (ExecutionDiagnostics.enabled()) LOGGER.info("EFPI RIDE stage=DISMOUNT_RETURN executorId={} targetId={} ride={}",
                    executor.getId(), victim.getId(), describe(executor));
        });
    }

    static String describe(LivingEntity rider) {
        if (rider == null) return "no_entity";
        try {
            Entity vehicle = rider.getVehicle();
            String ride = vehicle == null ? "none" : vehicle.getType() + "#" + vehicle.getId()
                    + ",registered=" + (rider.level() instanceof ServerLevel level
                        && level.getEntity(vehicle.getUUID()) == vehicle)
                    + ",reciprocal=" + vehicle.getPassengers().contains(rider);
            var patch = EpicFightCapabilities.getEntityPatch(rider, LivingEntityPatch.class);
            return "[passenger=" + rider.isPassenger() + ",vehicle=" + ride
                    + ",canBasicAttack=" + (patch == null ? "unknown" : patch.getEntityState().canBasicAttack())
                    + "]";
        } catch (RuntimeException | LinkageError failure) {
            return "probe_failed:" + failure.getClass().getSimpleName();
        }
    }

    private ExecutionRideSafety() {}
}
