package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionGoalStartPolicyTest {
    private static final String H = "a".repeat(64), OTHER = "b".repeat(64);
    private static final ExecutionGoalStartPolicy.ClassStamp ACTOR = new ExecutionGoalStartPolicy.ClassStamp("mod.Actor", H);
    private static final ExecutionGoalStartPolicy.ClassStamp STATE = new ExecutionGoalStartPolicy.ClassStamp("mod.State", H);
    private static final ExecutionGoalStartPolicy.ClassStamp LEAF = new ExecutionGoalStartPolicy.ClassStamp("mod.Leaf", H);
    private static final ExecutionGoalStartPolicy.ClassStamp PARENT = new ExecutionGoalStartPolicy.ClassStamp("mod.Parent", H);

    @Test void onlyProtectedOwnedExactIdleNonRunningGoalIsBlocked() {
        for (int flags = 0; flags < 16; flags++) {
            boolean protectedOwner = (flags & 1) != 0, running = (flags & 2) != 0;
            boolean registered = (flags & 4) != 0, exact = (flags & 8) != 0;
            for (int entry : new int[]{-1, 0, 1, 21, 22})
                for (int state : new int[]{-1, 0, 1, 21, 22})
                    assertEquals(flags == 13 && entry == 0 && state == 0,
                            ExecutionGoalStartPolicy.suppress(protectedOwner, running, registered, exact, entry, state));
        }
    }

    @Test void exactAllClassFingerprintsAndOrderRequired() {
        var rule = new ExecutionGoalStartPolicy.Rule(ACTOR, STATE, List.of(LEAF, PARENT));
        assertTrue(ExecutionGoalStartPolicy.matches(rule, ACTOR, STATE, List.of(LEAF, PARENT)));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, new ExecutionGoalStartPolicy.ClassStamp(ACTOR.name(), OTHER), STATE, List.of(LEAF, PARENT)));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, ACTOR, new ExecutionGoalStartPolicy.ClassStamp(STATE.name(), OTHER), List.of(LEAF, PARENT)));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, ACTOR, STATE, List.of(LEAF, new ExecutionGoalStartPolicy.ClassStamp(PARENT.name(), OTHER))));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, ACTOR, STATE, List.of(new ExecutionGoalStartPolicy.ClassStamp(LEAF.name(), OTHER), PARENT)));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, ACTOR, STATE, List.of(PARENT, LEAF)));
        assertFalse(ExecutionGoalStartPolicy.matches(rule, ACTOR, STATE, List.of(LEAF)));
    }

    @Test void malformedResourceFailsOpenAsAWhole() throws Exception {
        String row = "mod.Actor@" + H + " mod.State@" + H + " mod.Leaf@" + H + ",mod.Parent@" + H;
        assertEquals(1, ExecutionGoalStartPolicy.parse(new StringReader("# comment\n" + row)).size());
        for (String broken : List.of("bad", row + " extra", row + ",", row + ",mod.Leaf@" + H,
                row.replace(H, "0"), row + "\n" + row))
            assertTrue(ExecutionGoalStartPolicy.parse(new StringReader(row + "\n" + broken)).isEmpty());
    }

    @Test void bundledRulesCoverOnlyAuditedOrdinaryGoalFamilies() throws Exception {
        try (var stream = getClass().getResourceAsStream("/efpi/attack_goal_starts.txt")) {
            assertNotNull(stream);
            var rules = ExecutionGoalStartPolicy.parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
            assertEquals(69, rules.size());
            assertEquals(26, rules.stream().filter(r -> r.actor().name().endsWith(".Scylla_Entity")).count());
            assertEquals(26, rules.stream().filter(r -> r.actor().name().endsWith(".Maledictus_Entity")).count());
            assertEquals(4, rules.stream().filter(r -> r.actor().name().endsWith(".EndersentEntity")).count());
            assertEquals(13, rules.stream().filter(r -> r.actor().name().endsWith(".PossessedPaladinEntity")).count());
            assertEquals(6, rules.stream().map(ExecutionGoalStartPolicy.Rule::actor).distinct().count());
            for (var r : rules) {
                String leaf = r.goalChain().get(0).name();
                assertTrue(leaf.startsWith(r.actor().name() + "$") ||
                        r.actor().name().endsWith(".EndersentEntity") &&
                        leaf.equals("net.miauczel.legendary_monsters.entity.ai.goal.IAttackGoal"));
                assertFalse(leaf.contains("PhaseChange"));
                assertFalse(leaf.contains("State"));
                assertFalse(leaf.endsWith("PossessedPaladinEntity$24"));
            }
        }
    }
}
