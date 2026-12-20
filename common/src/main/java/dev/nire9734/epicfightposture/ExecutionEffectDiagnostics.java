package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.stream.Collectors;

/** Observes candidate origins, not permission to cancel an effect. Never changes gameplay. */
public final class ExecutionEffectDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Effects");
    private static final boolean ENABLED = !"false".equalsIgnoreCase(
            System.getProperty("efpi.executionEffectDiagnostics", "true"));
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final ExecutionNativeAiScope<Mob> CLIENT_EVENT = new ExecutionNativeAiScope<>();
    private record Context(Mob actor, String scope, ExecutionEffectTrace trace) {}

    private static Context context(Level level) {
        if (!ENABLED || level == null) return null;
        try {
        Mob actor = level.isClientSide() ? CLIENT_EVENT.owner() : ExecutionDamageTracker.nativeEffectVictim();
        String scope = level.isClientSide() ? "CLIENT_EVENT" : "NATIVE_HURT";
        if (actor == null) {
            actor = ExecutionIndependentActions.diagnosticTickActor();
            scope = "VICTIM_TICK";
        }
        if (actor == null || actor.level() != level) return null;
        ExecutionEffectTrace trace = level.isClientSide()
                ? ClientExecutionProtection.effectTrace(actor.getId(), actor.getUUID())
                : ExecutionVictimProtection.effectTrace(actor);
        return trace == null ? null : new Context(actor, scope, trace);
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution effect context", failure);
            return null;
        }
    }

    private static void observe(Context c, String channel, String id, String disposition, String relation) {
        Mob actor = c.actor();
        ExecutionEffectTrace trace = c.trace();
        long gameTime = actor.level().getGameTime();
        String key = c.scope() + "|" + channel + "|" + id + "|" + disposition + "|" + relation;
        if (trace.sample(key, gameTime)) {
            String origin = WALKER.walk(frames -> frames
                    .filter(f -> !f.getClassName().equals(ExecutionEffectDiagnostics.class.getName()))
                    .limit(22)
                    .map(f -> f.getClassName() + "#" + f.getMethodName() + "@" + f.getByteCodeIndex())
                    .collect(Collectors.joining(" > ")));
            if (trace.report(key + "|" + origin)) {
                LOGGER.info("EFPI EXEC EFFECT task={} side={} target={} targetId={} uuid={} tick={} gameTime={} scope={} channel={} effect={} disposition={} relation={} origin={}",
                        trace.task(), actor.level().isClientSide() ? "client" : "server", actor.getType(),
                        actor.getId(), actor.getUUID(), actor.tickCount, gameTime, c.scope(), channel,
                        id, disposition, relation, origin);
            }
        }
        if (trace.limitNotice()) LOGGER.info("EFPI EXEC EFFECT LIMIT task={} side={} targetId={} uuid={} gameTime={}",
                trace.task(), actor.level().isClientSide() ? "client" : "server", actor.getId(), actor.getUUID(), gameTime);
    }

    public static void particle(Level level, ParticleOptions particle, boolean blocked) {
        Context c = context(level);
        if (c == null || particle == null) return;
        HookGuard.run("execution particle diagnostic", () -> observe(c, "PARTICLE",
                String.valueOf(BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType())),
                blocked ? "BLOCKED" : "PASSED", "SCOPED_CANDIDATE"));
    }

    public static void spawn(Level level, Entity entity, boolean blocked) {
        Context c = context(level);
        if (c == null || entity == null) return;
        HookGuard.run("execution spawn diagnostic", () -> observe(c, "ENTITY_SPAWN",
                String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())),
                blocked ? "BLOCKED" : "PASSED",
                entity instanceof Projectile p && p.getOwner() == c.actor() ? "PROJECTILE_OWNER" : "SCOPED_CANDIDATE"));
    }

    public static void sound(Level level, Entity emitter, SoundEvent sound, String channel) {
        Context c = context(level);
        if (c == null || sound == null) return;
        HookGuard.run("execution sound diagnostic", () -> observe(c, channel,
                String.valueOf(BuiltInRegistries.SOUND_EVENT.getKey(sound)), "OBSERVED",
                emitter == c.actor() ? "SAME_ENTITY" : "SCOPED_CANDIDATE"));
    }

    public static void event(Level level, Entity subject, byte event) {
        Context c = context(level);
        if (c == null || subject == null) return;
        HookGuard.run("execution event diagnostic", () -> observe(c, "ENTITY_EVENT",
                Byte.toString(event), "OBSERVED", subject == c.actor() ? "SAME_ENTITY" : "SCOPED_CANDIDATE"));
    }

    /** Observe actual packet dispatch, including overridden handlers that never call super. */
    public static void runClientEvent(Entity entity, byte event, Runnable original) {
        Mob actor = clientEventActor(entity);
        if (actor == null && CLIENT_EVENT.owner() == null) { original.run(); return; }
        CLIENT_EVENT.run(actor, () -> {
            if (actor != null) event(actor.level(), actor, event);
            original.run();
        });
    }

    private static Mob clientEventActor(Entity entity) {
        if (!ENABLED) return null;
        try {
            return entity instanceof Mob mob && mob.level().isClientSide()
                    && ClientExecutionProtection.effectTrace(mob.getId(), mob.getUUID()) != null ? mob : null;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("execution client event context", failure);
            return null;
        }
    }

    private ExecutionEffectDiagnostics() {}
}
