package dev.nire9734.epicfightposture;

import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionEffectPolicyTest {
    private static final String ACTOR = "example.mod.Boss";
    private static final String HASH = "a".repeat(64);
    private static final String ID = "example:swing";
    private static final ExecutionEffectPolicy.Rule RULE =
            new ExecutionEffectPolicy.Rule("ENTITY_SOUND", ID, ACTOR, HASH, "aiStep", 101);

    private static ExecutionEffectPolicy.Frame f(String owner, String method, int bci, boolean hierarchy) {
        return new ExecutionEffectPolicy.Frame(owner, method, bci, hierarchy);
    }
    private static final ExecutionEffectPolicy.Frame GUARD =
            f("dev.nire9734.epicfightposture.HookGuard", "run", 1, false);
    private static final ExecutionEffectPolicy.Frame HOOK =
            f("net.minecraft.world.entity.Entity", "handler$abc$efpi$observeSound", 14, true);
    private static final ExecutionEffectPolicy.Frame SOUND =
            f("net.minecraft.world.entity.Entity", "playSound", 15, true);
    private static final ExecutionEffectPolicy.Frame ORIGIN = f(ACTOR, "aiStep", 101, true);
    private static final ExecutionEffectPolicy.Frame TICK =
            f("net.minecraft.world.entity.LivingEntity", "tick", 6, true);
    private static final ExecutionEffectPolicy.Frame SERVER =
            f("net.minecraft.server.level.ServerLevel", "tickNonPassenger", 51, false);
    private static final List<ExecutionEffectPolicy.Frame> DIRECT = List.of(GUARD, HOOK, SOUND, ORIGIN, TICK, SERVER);

    private static ExecutionEffectPolicy.Decision check(boolean tick, String channel, String id, String relation,
            String actor, String hash, List<ExecutionEffectPolicy.Frame> stack) {
        return ExecutionEffectPolicy.evaluate(List.of(RULE),
                new ExecutionEffectPolicy.Input(tick, channel, id, relation, actor, hash, stack));
    }
    private static ExecutionEffectPolicy.Decision direct(List<ExecutionEffectPolicy.Frame> stack) {
        return check(true, "ENTITY_SOUND", ID, "SAME_ENTITY", ACTOR, HASH, stack);
    }

    @Test void exactDirectAttackCandidate() {
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, direct(DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, direct(List.of(GUARD, HOOK,
                f("net.minecraft.world.entity.Entity", "m_5496_", 15, true), ORIGIN, TICK,
                f("net.minecraft.server.level.ServerLevel", "m_8647_", 51, false))));
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, direct(List.of(GUARD, HOOK, SOUND, ORIGIN, TICK,
                f("net.minecraft.client.multiplayer.ClientLevel", "tickNonPassenger", 51, false))));
    }

    @Test void independentScopeAndIdentityRequired() {
        assertEquals(ExecutionEffectPolicy.Decision.OUTSIDE_PROTECTED_TICK,
                check(false, "ENTITY_SOUND", ID, "SAME_ENTITY", ACTOR, HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER,
                check(true, "ENTITY_SOUND", ID, "SCOPED_CANDIDATE", ACTOR, HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER,
                check(true, "ENTITY_SPAWN", ID, "SCOPED_CANDIDATE", ACTOR, HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNSUPPORTED_CHANNEL,
                check(true, "LEVEL_SOUND", ID, "SAME_ENTITY", ACTOR, HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNSUPPORTED_CHANNEL,
                check(true, "ENTITY_EVENT", ID, "SAME_ENTITY", ACTOR, HASH, DIRECT));
    }

    @Test void unknownEffectVersionAndPhaseSitePass() {
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_EFFECT,
                check(true, "ENTITY_SOUND", "example:ambient", "SAME_ENTITY", ACTOR, HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_EFFECT,
                check(true, "ENTITY_SOUND", ID, "SAME_ENTITY", ACTOR + "Subclass", HASH, DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNVERIFIED_VERSION,
                check(true, "ENTITY_SOUND", ID, "SAME_ENTITY", ACTOR, "", DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNVERIFIED_VERSION,
                check(true, "ENTITY_SOUND", ID, "SAME_ENTITY", ACTOR, "b".repeat(64), DIRECT));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_SITE,
                direct(List.of(GUARD, HOOK, SOUND, f(ACTOR, "aiStep", 102, true), TICK, SERVER)));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_SITE,
                direct(List.of(GUARD, HOOK, SOUND, f(ACTOR, "hurt", 101, true), TICK, SERVER)));
    }

    @Test void foreignCallbacksAndIncompleteStackPass() {
        for (var foreign : List.of(f("example.OtherMod", "invoke", 0, false),
                f("yesman.epicfight.api.Animation", "tick", 0, false),
                f("net.shelmarow.combat_evolution.Animation", "tick", 0, false),
                f("example.mod.Boss$Goal", "tick", 0, false),
                f(ACTOR, "handler$foreign", 0, true))) {
            assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_ORIGIN,
                    direct(List.of(GUARD, HOOK, SOUND, ORIGIN, foreign, TICK, SERVER)));
        }
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_ORIGIN,
                direct(List.of(GUARD, HOOK, SOUND, ORIGIN, TICK)));
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_ORIGIN,
                direct(List.of(GUARD, HOOK, SOUND, f("example.OtherMob", "aiStep", 101, false), TICK, SERVER)));
    }

    @Test void resourceParserAndVersionLookupAreExact() throws Exception {
        String row = "ENTITY_SOUND " + ID + " " + ACTOR + " " + HASH + " aiStep 101";
        assertEquals(List.of(RULE), ExecutionEffectRules.parse(new StringReader("# comment\n" + row + "\n")));
        assertTrue(ExecutionEffectRules.parse(new StringReader(row + "\n" + row)).isEmpty());
        assertTrue(ExecutionEffectRules.parse(new StringReader(row + "\ninvalid")).isEmpty());
        assertTrue(ExecutionEffectRules.parse(new StringReader(row.replace("101", "65536"))).isEmpty());
        assertTrue(ExecutionEffectRules.parse(new StringReader(row.replace(ID, "example:*"))).isEmpty());
        assertTrue(ExecutionEffectRules.parse(new StringReader(row.replace(HASH, "unknown"))).isEmpty());
        assertTrue(ExecutionEffectPolicy.needsFingerprint(List.of(RULE), "ENTITY_SOUND", ID, ACTOR));
        assertFalse(ExecutionEffectPolicy.needsFingerprint(List.of(RULE), "PARTICLE", ID, ACTOR));
        assertFalse(ExecutionEffectPolicy.needsFingerprint(List.of(RULE), "ENTITY_SOUND", ID, ACTOR + "Subclass"));
        assertEquals(237, ExecutionEffectRules.rules().size());
        assertEquals("", ExecutionEffectRules.fingerprint("ENTITY_SOUND", ID, getClass()));
    }

    @Test void helperPathRequiresExactContiguousCallersAndOffsets() {
        var rule = new ExecutionEffectPolicy.Rule("PARTICLE", ID, ACTOR, HASH, "helper", 7,
                List.of(new ExecutionEffectPolicy.Site("aiStep", 101)));
        var helper = f(ACTOR, "helper", 7, true);
        var hook = f("net.minecraft.client.multiplayer.ClientLevel", "handler$efpi$independentParticles", 0, false);
        var stack = List.of(f("dev.nire9734.epicfightposture.ExecutionIndependentActions", "auditedEffect", 0, false),
                hook, helper, ORIGIN, TICK, SERVER);
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, ExecutionEffectPolicy.evaluate(List.of(rule),
                new ExecutionEffectPolicy.Input(true, "PARTICLE", ID, "SCOPED_CANDIDATE", ACTOR, HASH, stack)));
        for (var wrong : List.of(List.of(hook, helper, f(ACTOR, "aiStep", 102, true), TICK, SERVER),
                List.of(hook, helper, f(ACTOR, "phaseChange", 101, true), TICK, SERVER),
                List.of(hook, helper, f("example.Other", "aiStep", 101, false), TICK, SERVER))) {
            assertFalse(ExecutionEffectPolicy.evaluate(List.of(rule), new ExecutionEffectPolicy.Input(true,
                    "PARTICLE", ID, "SCOPED_CANDIDATE", ACTOR, HASH, wrong))
                    == ExecutionEffectPolicy.Decision.WOULD_SUPPRESS);
        }
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER, ExecutionEffectPolicy.evaluate(List.of(rule),
                new ExecutionEffectPolicy.Input(true, "PARTICLE", ID, "FOREIGN", ACTOR, HASH, stack)));
    }

    @Test void nonstandardSpawnNeedsAuditedOwnerAndTwoCallerSites() throws Exception {
        var rule = new ExecutionEffectPolicy.Rule("ENTITY_SPAWN", ID, ACTOR, HASH, "spawn", 7,
                List.of(new ExecutionEffectPolicy.Site("attack", 12), new ExecutionEffectPolicy.Site("aiStep", 101)));
        var stack = List.of(f("net.minecraft.server.level.ServerLevel", "handler$efpi$independentProjectile", 0, false),
                f(ACTOR, "spawn", 7, true), f(ACTOR, "attack", 12, true), ORIGIN, TICK, SERVER);
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, ExecutionEffectPolicy.evaluate(List.of(rule),
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", ID, "AUDITED_CASTER", ACTOR, HASH, stack)));
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER, ExecutionEffectPolicy.evaluate(List.of(rule),
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", ID, "SCOPED_CANDIDATE", ACTOR, HASH, stack)));
        var row = "ENTITY_SPAWN " + ID + " " + ACTOR + " " + HASH + " spawn 7 attack:12,aiStep:101";
        assertEquals(List.of(rule), ExecutionEffectRules.parse(new StringReader(row)));
        assertTrue(ExecutionEffectRules.parse(new StringReader(row + ",bad")).isEmpty());
        assertTrue(ExecutionEffectRules.parse(new StringReader(row.replace("attack:12", "attack:65536"))).isEmpty());
    }

    private static final String GOAL = "example.mod.Boss$AttackGoal";
    private static final String WRAPPED = "net.minecraft.world.entity.ai.goal.WrappedGoal";
    private static final ExecutionEffectPolicy.Rule GOAL_SPAWN =
            new ExecutionEffectPolicy.Rule("ENTITY_SPAWN", "example:arrow", GOAL, HASH, "tick", 42);
    private static final ExecutionEffectPolicy.Frame SPAWN =
            f("net.minecraft.server.level.ServerLevel", "handler$efpi$independentProjectile", 0, false);
    private static final ExecutionEffectPolicy.Frame GOAL_ORIGIN = f(GOAL, "tick", 42, false);
    private static final ExecutionEffectPolicy.Frame GOAL_DISPATCH = f(WRAPPED, "tick$mixinextras$wrapped$20", 4, false);
    private static final List<ExecutionEffectPolicy.Frame> GOAL_STACK =
            List.of(SPAWN, GOAL_ORIGIN, GOAL_DISPATCH);

    private static ExecutionEffectPolicy.Decision goalCheck(boolean protectedTick, String relation, String actor,
            String hash, List<ExecutionEffectPolicy.Frame> stack) {
        return ExecutionEffectPolicy.evaluateGoal(List.of(GOAL_SPAWN),
                new ExecutionEffectPolicy.Input(protectedTick, "ENTITY_SPAWN", "example:arrow",
                        relation, actor, hash, stack));
    }

    @Test void registeredGoalTerminalProjectileIsAuthorizedOnlyWithOwnerAndExactSource() {
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS,
                goalCheck(true, "PROJECTILE_OWNER", GOAL, HASH, GOAL_STACK));
        assertEquals(ExecutionEffectPolicy.Decision.OUTSIDE_PROTECTED_TICK,
                goalCheck(false, "PROJECTILE_OWNER", GOAL, HASH, GOAL_STACK));
        for (String relation : List.of("SCOPED_CANDIDATE", "AUDITED_CASTER", "FOREIGN"))
            assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER,
                    goalCheck(true, relation, GOAL, HASH, GOAL_STACK));
        assertEquals(ExecutionEffectPolicy.Decision.UNVERIFIED_VERSION,
                goalCheck(true, "PROJECTILE_OWNER", GOAL, "b".repeat(64), GOAL_STACK));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_EFFECT,
                goalCheck(true, "PROJECTILE_OWNER", GOAL + "Subclass", HASH, GOAL_STACK));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_SITE,
                goalCheck(true, "PROJECTILE_OWNER", GOAL, HASH,
                        List.of(SPAWN, f(GOAL, "tick", 43, false), GOAL_DISPATCH)));
    }

    @Test void goalDispatchMustBeActualWrappedTickAndNotForeignOrNestedCallback() {
        for (var stack : List.of(
                List.of(SPAWN, GOAL_ORIGIN),
                List.of(SPAWN, f(GOAL, "start", 42, false), GOAL_DISPATCH),
                List.of(SPAWN, GOAL_ORIGIN, f("example.Other", "tick", 0, false), GOAL_DISPATCH),
                List.of(SPAWN, f("yesman.epicfight.Other", "tick", 0, false), GOAL_ORIGIN, GOAL_DISPATCH),
                List.of(SPAWN, GOAL_ORIGIN, f(WRAPPED, "start", 4, false)),
                List.of(SPAWN, GOAL_ORIGIN, f(WRAPPED, "handler$other$tick", 4, false))))
            assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_ORIGIN,
                    goalCheck(true, "PROJECTILE_OWNER", GOAL, HASH, stack));
        var forgeRule = new ExecutionEffectPolicy.Rule("ENTITY_SPAWN", "example:arrow", GOAL, HASH, "m_8037_", 42);
        var forgeStack = List.of(SPAWN, f(GOAL, "m_8037_", 42, false),
                f(WRAPPED, "m_8037_$mixinextras$wrapped$20", 4, false));
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS,
                ExecutionEffectPolicy.evaluateGoal(List.of(forgeRule), new ExecutionEffectPolicy.Input(
                        true, "ENTITY_SPAWN", "example:arrow", "PROJECTILE_OWNER", GOAL, HASH, forgeStack)));
    }

    @Test void goalSoundAndParticleUseChannelSpecificRelationsButNeverCoordinateSoundOrEvents() {
        var sound = new ExecutionEffectPolicy.Rule("ENTITY_SOUND", ID, GOAL, HASH, "tick", 42);
        var particle = new ExecutionEffectPolicy.Rule("PARTICLE", ID, GOAL, HASH, "tick", 42);
        var soundStack = List.of(HOOK, SOUND, GOAL_ORIGIN, GOAL_DISPATCH);
        for (var channel : List.of("ENTITY_SOUND", "PARTICLE")) {
            var rule = channel.equals("ENTITY_SOUND") ? sound : particle;
            var stack = channel.equals("ENTITY_SOUND") ? soundStack : GOAL_STACK;
            var relation = channel.equals("ENTITY_SOUND") ? "SAME_ENTITY" : "SCOPED_CANDIDATE";
            assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS,
                    ExecutionEffectPolicy.evaluateGoal(List.of(rule), new ExecutionEffectPolicy.Input(
                            true, channel, ID, relation, GOAL, HASH, stack)));
            assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER,
                    ExecutionEffectPolicy.evaluateGoal(List.of(rule), new ExecutionEffectPolicy.Input(
                            true, channel, ID, "FOREIGN", GOAL, HASH, stack)));
        }
        for (String channel : List.of("LEVEL_SOUND", "ENTITY_EVENT"))
            assertEquals(ExecutionEffectPolicy.Decision.UNSUPPORTED_CHANNEL,
                    ExecutionEffectPolicy.evaluateGoal(List.of(sound, particle), new ExecutionEffectPolicy.Input(
                            true, channel, ID, "SAME_ENTITY", GOAL, HASH, soundStack)));
    }

    @Test void goalScopeRestoresAfterNestedForeignTickAndException() {
        var scope = new ExecutionNativeAiScope<Object>();
        Object owner = new Object(), nested = new Object();
        assertNull(scope.owner());
        scope.run(owner, () -> {
            assertSame(owner, scope.owner());
            scope.run(null, () -> assertNull(scope.owner()));
            assertSame(owner, scope.owner());
            assertThrows(IllegalStateException.class, () -> scope.run(nested, () -> {
                assertSame(nested, scope.owner());
                throw new IllegalStateException();
            }));
            assertSame(owner, scope.owner());
        });
        assertNull(scope.owner());
    }
}

