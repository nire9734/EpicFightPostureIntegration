package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Exact scoped victim identity, plus the calling entity-class chain. Never cancels a whole tick. */
public final class ExecutionIndependentActions {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Independent Actions");
    private static final ExecutionNativeAiScope<Mob> TICK = new ExecutionNativeAiScope<>();
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private static boolean protectedNow(Mob mob) {
        try {
            boolean protectedActor = mob.level().isClientSide()
                    ? ClientExecutionProtection.hasAny() && ClientExecutionProtection.active(mob.getId(), mob.getUUID())
                    : ExecutionVictimProtection.active(mob);
            return protectedActor && !mob.isRemoved() && mob.isAlive();
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent actor probe", failure);
            return false;
        }
    }

    public static void runEntityTick(Entity entity, Runnable original) {
        Mob current = entity instanceof Mob mob && protectedNow(mob) ? mob : null;
        if (current == null && TICK.owner() == null) original.run();
        else TICK.run(current, original);
    }

    private static boolean ownAction(Mob mob) {
        return WALKER.walk(frames -> ExecutionActionOrigin.ownTickAction(frames.limit(48)
                .map(frame -> new ExecutionActionOrigin.Frame(frame.getClassName(), frame.getMethodName(),
                        frame.getDeclaringClass().isAssignableFrom(mob.getClass())))
                .toList()));
    }

    static Mob diagnosticTickActor() { return TICK.owner(); }

    public static boolean scoped(Entity entity) {
        return entity != null && TICK.owner() == entity;
    }

    public static boolean suppressImpulse(Entity entity, double x, double y, double z) {
        if (!scoped(entity)) return false;
        try {
            Vec3 current = entity.getDeltaMovement();
            return suppressVelocity(entity, current.add(x, y, z));
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent impulse", failure);
            return false;
        }
    }

    private static void report(Mob mob, int flag, String action) {
        if (!mob.level().isClientSide()) ExecutionVictimProtection.reportIndependent(mob, flag, action);
        else if (ClientExecutionProtection.markReported(mob.getId(), mob.getUUID(), flag))
            LOGGER.info("EFPI EXEC PROTECTION side=client action={} target={} targetId={} tick={}",
                    action, mob.getType(), mob.getId(), mob.tickCount);
    }

    public static boolean suppressVelocity(Entity entity, Vec3 requested) {
        Mob mob = TICK.owner();
        if (mob == null || mob != entity || requested == null || !protectedNow(mob)) return false;
        try {
            Vec3 current = mob.getDeltaMovement();
            // Never remove gravity, damping, or a nonaccelerating same-direction update.
            // Reject only a self-originated new impulse/redirect during the protected tick.
            if (!ExecutionVelocityPolicy.addsMotion(current.x, current.y, current.z,
                    requested.x, requested.y, requested.z) || !ownAction(mob)) return false;
            report(mob, 32, "INDEPENDENT_VELOCITY_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent velocity", failure);
            return false;
        }
    }

    /** Source suppression only; never filters a packet/particle by spatial proximity. */
    public static boolean suppressParticle(Level level, ParticleOptions particle) {
        Mob mob = TICK.owner();
        if (mob == null || mob.level() != level || particle == null || !protectedNow(mob)) return false;
        try {
            var id = BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType());
            if (id == null || !ExecutionAttackParticles.matches(id.toString()) || !ownAction(mob)) return false;
            report(mob, 64, "INDEPENDENT_ATTACK_PARTICLE_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent particle", failure);
            return false;
        }
    }

    /** Only new, directly owner-proven Minecraft projectiles from the victim's own tick. */
    public static boolean suppressProjectile(Level level, Entity entity) {
        Mob mob = TICK.owner();
        if (mob == null || mob.level() != level || level.isClientSide()
                || !(entity instanceof Projectile projectile) || !protectedNow(mob)) return false;
        try {
            if (projectile.getOwner() != mob || !ownAction(mob)) return false;
            ExecutionVictimProtection.reportIndependent(mob, 128, "INDEPENDENT_PROJECTILE_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent projectile", failure);
            return false;
        }
    }

    private ExecutionIndependentActions() {}
}
