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

import java.util.List;
import java.util.stream.Collectors;

/** Observes candidate origins, not permission to cancel an effect. Never changes gameplay. */
public final class ExecutionEffectDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Effects");
    private static final boolean ENABLED = !"false".equalsIgnoreCase(
            System.getProperty("efpi.executionEffectDiagnostics", "true"));
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final ExecutionNativeAiScope<Mob> CLIENT_EVENT = new ExecutionNativeAiScope<>();
    static boolean clientEventActive() { return CLIENT_EVENT.owner() != null; }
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
        observe(c, channel, id, disposition, relation, false);
    }

    private static void observe(Context c, String channel, String id, String disposition, String relation,
                                boolean visual) {
        Mob actor = c.actor();
        ExecutionEffectTrace trace = c.trace();
        long gameTime = actor.level().getGameTime();
        String key = c.scope() + "|" + channel + "|" + id + "|" + disposition + "|" + relation;
        if (trace.sample(key, gameTime)) {
            List<ExecutionEffectPolicy.Frame> frames = WALKER.walk(stack -> stack
                    .filter(f -> !f.getClassName().equals(ExecutionEffectDiagnostics.class.getName()))
                    .limit(22)
                    .map(f -> new ExecutionEffectPolicy.Frame(f.getClassName(), f.getMethodName(),
                            f.getByteCodeIndex(), f.getDeclaringClass().isAssignableFrom(actor.getClass())))
                    .toList());
            String origin = frames.stream()
                    .map(f -> f.owner() + "#" + f.method() + "@" + f.bci())
                    .collect(Collectors.joining(" > "));
            // Tick owner was validated on scope entry, and trace came from the current lease.
            // Do not call active() again: it may release or refresh gameplay state.
            boolean tick = "VICTIM_TICK".equals(c.scope()) && ExecutionIndependentActions.scoped(actor)
                    && !actor.isRemoved() && actor.isAlive()
                    && !ExecutionDamageTracker.diagnosticInvocationActive() && CLIENT_EVENT.owner() == null;
            var decision = visual && tick ? ExecutionEffectPolicy.Decision.WOULD_SUPPRESS
                    : ExecutionIndependentActions.effectDecision(actor, channel, id, relation, tick, frames);
            if (trace.report(key + "|" + decision + "|" + origin)) {
                Class<?> goal = tick ? ExecutionVictimProtection.effectGoalClass(actor) : null;
                LOGGER.info("EFPI EXEC EFFECT task={} side={} target={} targetId={} uuid={} tick={} gameTime={} scope={} channel={} effect={} disposition={} relation={} shadow={} goal={} origin={}",
                        trace.task(), actor.level().isClientSide() ? "client" : "server", actor.getType(),
                        actor.getId(), actor.getUUID(), actor.tickCount, gameTime, c.scope(), channel,
                        id, disposition, relation, decision, goal == null ? "-" : goal.getName(), origin);
            }
        }
        if (trace.limitNotice()) LOGGER.info("EFPI EXEC EFFECT LIMIT task={} side={} targetId={} uuid={} gameTime={}",
                trace.task(), actor.level().isClientSide() ? "client" : "server", actor.getId(), actor.getUUID(), gameTime);
    }

    public static void particle(Level level, ParticleOptions particle, boolean blocked) {
        Context c = context(level);
        if (c == null || particle == null) return;
        HookGuard.run("execution particle diagnostic", () -> {
            String id = String.valueOf(BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType()));
            boolean helper = "VICTIM_TICK".equals(c.scope()) && ExecutionIndependentActions.helperParticle(c.actor(), id);
            observe(c, "PARTICLE", id, blocked ? "BLOCKED" : "PASSED",
                    helper ? "AUDITED_HELPER" : "SCOPED_CANDIDATE", helper);
        });
    }

    public static void spawn(Level level, Entity entity, boolean blocked) {
        Context c = context(level);
        if (c == null || entity == null) return;
        HookGuard.run("execution spawn diagnostic", () -> {
            String id = String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
            boolean visual = "VICTIM_TICK".equals(c.scope())
                    && ExecutionIndependentActions.visualSpawn(c.actor(), entity, id);
            boolean late = "VICTIM_TICK".equals(c.scope())
                    && ExecutionIndependentActions.lateOwnerSpawn(c.actor(), entity, id);
            observe(c, "ENTITY_SPAWN", id, blocked ? "BLOCKED" : "PASSED",
                    visual ? "AUDITED_VISUAL" : late ? "AUDITED_LATE_OWNER" : entity instanceof Projectile p && p.getOwner() == c.actor()
                            ? "PROJECTILE_OWNER" : ExecutionAttackSpawnOwner.matches(entity, c.actor())
                            ? "AUDITED_CASTER" : "SCOPED_CANDIDATE", visual || late);
        });
    }

    public static void teleport(Entity entity, boolean blocked) {
        Context c = context(entity.level());
        if (c == null || c.actor() != entity) return;
        HookGuard.run("execution teleport diagnostic", () -> observe(c, "SELF_TELEPORT",
                "efpi:self_teleport", blocked ? "BLOCKED" : "PASSED", "SAME_ENTITY"));
    }

    public static void sound(Level level, Entity emitter, SoundEvent sound, String channel) {
        sound(level, emitter, sound, channel, false);
    }

    public static void sound(Level level, Entity emitter, SoundEvent sound, String channel, boolean blocked) {
        Context c = context(level);
        if (c == null || sound == null) return;
        HookGuard.run("execution sound diagnostic", () -> observe(c, channel,
                String.valueOf(BuiltInRegistries.SOUND_EVENT.getKey(sound)), blocked ? "BLOCKED" : "OBSERVED",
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

