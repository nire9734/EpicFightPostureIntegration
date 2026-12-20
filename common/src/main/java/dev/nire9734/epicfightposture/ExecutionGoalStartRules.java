package dev.nire9734.epicfightposture;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Read-only, exact-class audited idle attack entry adapters. No optional mod linkage. */
final class ExecutionGoalStartRules {
    private static final String RESOURCE = "/efpi/attack_goal_starts.txt";
    private static final int MAX_BYTES = 256 * 1024;
    private static final List<ExecutionGoalStartPolicy.Rule> RULES = load();

    private record GoalAccess(List<ExecutionGoalStartPolicy.ClassStamp> chain, Field owner, Field entry) {}
    private record ActorAccess(ExecutionGoalStartPolicy.ClassStamp actor,
                               ExecutionGoalStartPolicy.ClassStamp stateOwner, Method state) {}

    private static ExecutionGoalStartPolicy.ClassStamp stamp(Class<?> type) {
        return new ExecutionGoalStartPolicy.ClassStamp(type.getName(), ExecutionEffectRules.rawFingerprint(type));
    }

    private static final ClassValue<Optional<GoalAccess>> GOALS = new ClassValue<>() {
        @Override protected Optional<GoalAccess> computeValue(Class<?> type) {
            if (RULES.stream().noneMatch(r -> r.goalChain().get(0).name().equals(type.getName())))
                return Optional.empty();
            try {
                var chain = new ArrayList<ExecutionGoalStartPolicy.ClassStamp>();
                Class<?> parent = type, fieldOwner = null;
                while (parent != null && parent != Goal.class && chain.size() < 6) {
                    chain.add(stamp(parent));
                    fieldOwner = parent;
                    parent = parent.getSuperclass();
                }
                if (parent != Goal.class || fieldOwner == null
                        || RULES.stream().noneMatch(r -> r.goalChain().equals(chain))) return Optional.empty();
                // All audited adapters declare both final fields on the last custom Goal class.
                Field owner = fieldOwner.getDeclaredField("entity");
                Field entry = fieldOwner.getDeclaredField("getattackstate");
                if (!Mob.class.isAssignableFrom(owner.getType()) || entry.getType() != int.class
                        || !finalInstance(owner) || !finalInstance(entry)
                        || !owner.trySetAccessible() || !entry.trySetAccessible()) return Optional.empty();
                return Optional.of(new GoalAccess(List.copyOf(chain), owner, entry));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                return Optional.empty();
            }
        }
    };

    private static final ClassValue<Optional<ActorAccess>> ACTORS = new ClassValue<>() {
        @Override protected Optional<ActorAccess> computeValue(Class<?> type) {
            if (RULES.stream().noneMatch(r -> r.actor().name().equals(type.getName())))
                return Optional.empty();
            try {
                var actor = stamp(type);
                if (RULES.stream().noneMatch(r -> r.actor().equals(actor))) return Optional.empty();
                Method state = type.getMethod("getAttackState");
                if (state.getReturnType() != int.class || Modifier.isStatic(state.getModifiers())
                        || Modifier.isAbstract(state.getModifiers())) return Optional.empty();
                var stateOwner = stamp(state.getDeclaringClass());
                if (RULES.stream().noneMatch(r -> r.actor().equals(actor) && r.stateOwner().equals(stateOwner)))
                    return Optional.empty();
                return Optional.of(new ActorAccess(actor, stateOwner, state));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                return Optional.empty();
            }
        }
    };

    private static boolean finalInstance(Field field) {
        return Modifier.isFinal(field.getModifiers()) && !Modifier.isStatic(field.getModifiers());
    }

    static boolean blocks(Mob mob, Goal goal) {
        if (mob == null || goal == null) return false;
        try {
            GoalAccess g = GOALS.get(goal.getClass()).orElse(null);
            if (g == null || g.owner.get(goal) != mob || g.entry.getInt(goal) != 0) return false;
            ActorAccess a = ACTORS.get(mob.getClass()).orElse(null);
            if (a == null || RULES.stream().noneMatch(r ->
                    ExecutionGoalStartPolicy.matches(r, a.actor, a.stateOwner, g.chain))) return false;
            // Audited getter is a read of synced state only. No field writes or Goal callbacks.
            int state = (Integer) a.state.invoke(mob);
            return ExecutionGoalStartPolicy.suppress(true, false, true, true, 0, state);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private static List<ExecutionGoalStartPolicy.Rule> load() {
        try (InputStream stream = ExecutionGoalStartRules.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) return List.of();
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) return List.of();
            return ExecutionGoalStartPolicy.parse(new InputStreamReader(
                    new ByteArrayInputStream(bytes), StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            return List.of();
        }
    }

    private ExecutionGoalStartRules() {}
}
