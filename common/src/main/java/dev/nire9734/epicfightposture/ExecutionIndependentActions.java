package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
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
        if (!ExecutionDiagnostics.enabled()) return;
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

    /** Shared origin decision for live gates and diagnostics; never authorizes
     * effects outside a registered, still-current victim tick. */
    static ExecutionEffectPolicy.Decision effectDecision(Mob mob, String channel, String id,
            String relation, boolean tick, java.util.List<ExecutionEffectPolicy.Frame> frames) {
        String hash = tick ? ExecutionEffectRules.fingerprint(channel, id, mob.getClass()) : "";
        var decision = ExecutionEffectPolicy.evaluate(ExecutionEffectRules.rules(),
                new ExecutionEffectPolicy.Input(tick, channel, id, relation, mob.getClass().getName(), hash, frames));
        if (decision == ExecutionEffectPolicy.Decision.WOULD_SUPPRESS || !tick) return decision;
        Class<?> goal = ExecutionVictimProtection.effectGoalClass(mob);
        if (goal == null) return decision;
        if (!ExecutionEffectPolicy.needsFingerprint(ExecutionEffectRules.rules(), channel, id, goal.getName()))
            return decision;
        String goalHash = ExecutionEffectRules.fingerprint(channel, id, goal);
        return ExecutionEffectPolicy.evaluateGoal(ExecutionEffectRules.rules(),
                new ExecutionEffectPolicy.Input(true, channel, id, relation, goal.getName(), goalHash, frames));
    }

    /** Exact rule lookup before stack walking. Live authorization is independent
     * of diagnostic sampling or logging configuration. */
    private static boolean auditedEffect(Mob mob, String channel, String id, String relation) {
        if (!scoped(mob) || ExecutionDamageTracker.diagnosticInvocationActive()
                || ExecutionEffectDiagnostics.clientEventActive()) return false;
        Class<?> goal = ExecutionVictimProtection.effectGoalClass(mob);
        if (ExecutionEffectRules.fingerprint(channel, id, mob.getClass()).isEmpty()
                && (goal == null || ExecutionEffectRules.fingerprint(channel, id, goal).isEmpty())) return false;
        var frames = WALKER.walk(stack -> stack.limit(48)
                .map(f -> new ExecutionEffectPolicy.Frame(f.getClassName(), f.getMethodName(),
                        f.getByteCodeIndex(), f.getDeclaringClass().isAssignableFrom(mob.getClass())))
                .toList());
        return effectDecision(mob, channel, id, relation, true, frames)
                == ExecutionEffectPolicy.Decision.WOULD_SUPPRESS && protectedNow(mob);
    }

    /** Ownerless particles-as-entities: require exact audited class bytes and
     * contiguous terminal/caller proof, never mere proximity or namespace. */
    static boolean visualSpawn(Mob mob, Entity entity, String id) {
        if (mob == null || entity == null || mob.level() != entity.level()
                || mob.level().isClientSide() || !scoped(mob)
                || ExecutionDamageTracker.diagnosticInvocationActive()
                || ExecutionEffectDiagnostics.clientEventActive()) return false;
        var candidates = ExecutionVisualSpawnRules.candidates(id, entity.getClass(), mob.getClass());
        if (candidates.isEmpty()) return false;
        var frames = WALKER.walk(stack -> stack.limit(48)
                .map(f -> new ExecutionEffectPolicy.Frame(f.getClassName(), f.getMethodName(),
                        f.getByteCodeIndex(), f.getDeclaringClass() == entity.getClass()
                        || f.getDeclaringClass().isAssignableFrom(mob.getClass())))
                .toList());
        return ExecutionVisualSpawnRules.matches(candidates, true, frames);
    }

    /** Direct native position changes, never external corrections or hurt callbacks. */
    public static boolean suppressSelfTeleport(Entity entity) {
        Mob mob = TICK.owner();
        if (mob == null || mob != entity) return false;
        try {
            if (!auditedEffect(mob, "SELF_TELEPORT", "efpi:self_teleport", "SAME_ENTITY")) return false;
            report(mob, 1024, "INDEPENDENT_TELEPORT_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent teleport", failure);
            return false;
        }
    }

    /** Strict late-owner admission. Only exact disposable projectile classes and
     * audited insertion sites where owner assignment follows insertion. */
    static boolean lateOwnerSpawn(Mob mob, Entity entity, String id) {
        if (mob == null || !(entity instanceof Projectile projectile)
                || mob.level() != entity.level() || mob.level().isClientSide() || !scoped(mob)
                || ExecutionDamageTracker.diagnosticInvocationActive()
                || ExecutionEffectDiagnostics.clientEventActive() || projectile.getOwner() != null) return false;
        var candidates = ExecutionVisualSpawnRules.candidates(ExecutionVisualSpawnRules.lateOwnerRules(),
                id, entity.getClass(), mob.getClass());
        if (candidates.isEmpty()) return false;
        var frames = WALKER.walk(stack -> stack.limit(48)
                .map(f -> new ExecutionEffectPolicy.Frame(f.getClassName(), f.getMethodName(),
                        f.getByteCodeIndex(), f.getDeclaringClass().isAssignableFrom(mob.getClass())))
                .toList());
        return ExecutionVisualSpawnRules.matches(candidates, true, frames);
    }

    /** A shared external helper is trusted only for its exact class bytes and
     * immediate actor call site. No permission for arbitrary utility methods. */
    static boolean helperParticle(Mob mob, String id) {
        if (mob == null || !scoped(mob) || ExecutionDamageTracker.diagnosticInvocationActive()
                || ExecutionEffectDiagnostics.clientEventActive()) return false;
        var candidates = ExecutionVisualSpawnRules.helperParticleRules().stream()
                .filter(r -> r.id().equals(id) && r.actor().equals(mob.getClass().getName())
                        && r.actorHash().equals(ExecutionEffectRules.rawFingerprint(mob.getClass())))
                .toList();
        if (candidates.isEmpty()) return false;
        return WALKER.walk(stack -> {
            var actual = stack.limit(48).toList();
            for (var rule : candidates) {
                // Verify the helper on the live stack, not a loaded class guessed by name.
                var frames = actual.stream().map(f -> {
                    Class<?> type = f.getDeclaringClass();
                    boolean helper = rule.entity().equals(type.getName())
                            && rule.entityHash().equals(ExecutionEffectRules.rawFingerprint(type));
                    return new ExecutionEffectPolicy.Frame(f.getClassName(), f.getMethodName(),
                            f.getByteCodeIndex(), helper || type.isAssignableFrom(mob.getClass()));
                }).toList();
                if (ExecutionVisualSpawnRules.matches(java.util.List.of(rule), true, frames)) return true;
            }
            return false;
        });
    }

    public static boolean suppressSound(Entity emitter, SoundEvent sound) {
        Mob mob = TICK.owner();
        if (mob == null || emitter != mob || sound == null) return false;
        try {
            var id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
            if (id == null || !auditedEffect(mob, "ENTITY_SOUND", id.toString(), "SAME_ENTITY")) return false;
            report(mob, 256, "INDEPENDENT_ATTACK_SOUND_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent sound", failure);
            return false;
        }
    }

    /** Source suppression only; never filters a packet/particle by spatial proximity. */
    public static boolean suppressParticle(Level level, ParticleOptions particle) {
        Mob mob = TICK.owner();
        if (mob == null || mob.level() != level || particle == null || !protectedNow(mob)) return false;
        try {
            var id = BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType());
            if (id == null) return false;
            boolean existing = ExecutionAttackParticles.matches(id.toString()) && ownAction(mob);
            if (!existing && !auditedEffect(mob, "PARTICLE", id.toString(), "SCOPED_CANDIDATE")
                    && !(helperParticle(mob, id.toString()) && protectedNow(mob))) return false;
            report(mob, 64, "INDEPENDENT_ATTACK_PARTICLE_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent particle", failure);
            return false;
        }
    }

    /** Forced attack mounting only, before vanilla mutates the rider/vehicle graph. */
    public static boolean suppressMount(Entity rider, Entity vehicle, boolean forced) {
        Mob mob = TICK.owner();
        if (mob == null || !forced || !(rider instanceof net.minecraft.world.entity.player.Player)
                || vehicle == null || mob.level().isClientSide() || rider.level() != mob.level()
                || vehicle.level() != mob.level() || rider.getVehicle() == vehicle) return false;
        try {
            if (!ExecutionRideSafety.exactVehicle(mob, vehicle) || !protectedNow(mob)
                    || ExecutionDamageTracker.diagnosticInvocationActive()
                    || ExecutionEffectDiagnostics.clientEventActive()) return false;
            boolean nativeOrigin = WALKER.walk(stack -> ExecutionRidePolicy.nativeMount(stack.limit(48)
                    .map(f -> new ExecutionRidePolicy.Frame(f.getClassName(), f.getMethodName(),
                            f.getMethodName().equals("<init>") && vehicle instanceof Projectile
                                    && f.getDeclaringClass().isAssignableFrom(vehicle.getClass()),
                            f.getDeclaringClass().isAssignableFrom(mob.getClass()))).toList()));
            if (!ExecutionRidePolicy.blockMount(true, forced, true, true, false, true,
                    nativeOrigin || ExecutionVictimProtection.nativeAttackMount(mob))) return false;
            ExecutionVictimProtection.reportIndependent(mob, 4096, "INDEPENDENT_ATTACK_MOUNT_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution attack mount", failure);
            return false;
        }
    }

    /** New owner-proven projectiles from the victim tick or an audited registered attack Goal.
     * Existing non-projectile adapters keep their separate owner and exact site proof. */
    public static boolean suppressProjectile(Level level, Entity entity) {
        Mob mob = TICK.owner();
        if (mob == null || mob.level() != level || level.isClientSide()
                || entity == null || entity.level() != level || !protectedNow(mob)) return false;
        try {
            if (entity instanceof Projectile projectile) {
                if (projectile.getOwner() != mob) {
                    var id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                    if (id == null || !lateOwnerSpawn(mob, entity, id.toString()) || !protectedNow(mob)) return false;
                    if (!ExecutionRideSafety.canCancelSpawn(mob, entity)) return false;
                    ExecutionVictimProtection.reportIndependent(mob, 2048, "INDEPENDENT_LATE_OWNER_SPAWN_BLOCKED");
                    return true;
                }
                if (!ownAction(mob)) {
                    var id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                    if (id == null || !auditedEffect(mob, "ENTITY_SPAWN", id.toString(), "PROJECTILE_OWNER"))
                        return false;
                }
            } else {
                var id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                if (id == null) return false;
                if (visualSpawn(mob, entity, id.toString()) && protectedNow(mob)) {
                    if (!ExecutionRideSafety.canCancelSpawn(mob, entity)) return false;
                    ExecutionVictimProtection.reportIndependent(mob, 512, "INDEPENDENT_VISUAL_SPAWN_BLOCKED");
                    return true;
                }
                if (!ExecutionAttackSpawnOwner.matches(entity, mob)
                        || !auditedEffect(mob, "ENTITY_SPAWN", id.toString(), "AUDITED_CASTER")) return false;
            }
            if (!ExecutionRideSafety.canCancelSpawn(mob, entity)) return false;
            ExecutionVictimProtection.reportIndependent(mob, 128, "INDEPENDENT_PROJECTILE_BLOCKED");
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution independent projectile", failure);
            return false;
        }
    }

    private ExecutionIndependentActions() {}
}


