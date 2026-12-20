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
        assertEquals(503, ExecutionEffectRules.rules().size());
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

    @Test void exactVisualClassHashesAndContiguousSourceRequired() {
        String visual = "example.mod.Visual";
        String effect = "example:visual";
        var rule = new ExecutionVisualSpawnRules.Rule(effect, visual, HASH, ACTOR, HASH,
                visual, "emit", 27, "aiStep", 101);
        var terminal = f(visual, "emit", 27, true);
        var stack = List.of(f("net.minecraft.server.level.ServerLevel", "handler$efpi$independentProjectile", 0, false),
                terminal, ORIGIN, TICK, SERVER);
        var exact = ExecutionVisualSpawnRules.select(List.of(rule), effect, visual, HASH, ACTOR, HASH);
        assertTrue(ExecutionVisualSpawnRules.matches(exact, true, stack));
        assertFalse(ExecutionVisualSpawnRules.matches(exact, false, stack));
        for (var wrong : List.of(
                List.of(terminal, f(ACTOR, "aiStep", 102, true), TICK, SERVER),
                List.of(terminal, f(ACTOR, "phaseChange", 101, true), TICK, SERVER),
                List.of(f(visual, "emit", 27, false), ORIGIN, TICK, SERVER),
                List.of(terminal, f(ACTOR, "aiStep", 101, false), TICK, SERVER),
                List.of(terminal, f("foreign.Callback", "run", 0, false), ORIGIN, TICK, SERVER),
                List.of(terminal, ORIGIN, TICK),
                List.of(terminal, ORIGIN, f("foreign.Callback", "run", 0, false), SERVER))) {
            assertFalse(ExecutionVisualSpawnRules.matches(exact, true, wrong));
        }
        assertTrue(ExecutionVisualSpawnRules.select(List.of(rule), effect, visual, "b".repeat(64), ACTOR, HASH).isEmpty());
        assertTrue(ExecutionVisualSpawnRules.select(List.of(rule), effect, visual, HASH, ACTOR, "b".repeat(64)).isEmpty());
        assertTrue(ExecutionVisualSpawnRules.select(List.of(rule), effect, visual + "Child", HASH, ACTOR, HASH).isEmpty());
        assertTrue(ExecutionVisualSpawnRules.select(List.of(rule), effect, visual, HASH, ACTOR + "Child", HASH).isEmpty());
        assertTrue(ExecutionVisualSpawnRules.select(List.of(rule), "example:other", visual, HASH, ACTOR, HASH).isEmpty());
        // Never allow a generic unowned spawn through the attack rule.
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER,
                ExecutionEffectPolicy.evaluate(List.of(RULE), new ExecutionEffectPolicy.Input(
                        true, "ENTITY_SPAWN", effect, "SCOPED_CANDIDATE", ACTOR, HASH, stack)));
    }

    @Test void visualRuleParserAndSameActorHelperAreBounded() throws Exception {
        String row = "example:visual example.mod.Visual " + HASH + " " + ACTOR + " " + HASH
                + " " + ACTOR + " helper 7 aiStep 101";
        var rules = ExecutionVisualSpawnRules.parse(new StringReader(row));
        assertEquals(1, rules.size());
        assertTrue(ExecutionVisualSpawnRules.matches(rules, true,
                List.of(f(ACTOR, "helper", 7, true), ORIGIN, TICK, SERVER)));
        for (String malformed : List.of(row + "\n" + row, row + " extra",
                row.replace("helper 7", "helper 65536"), row.replace(ACTOR + " helper", "foreign.Helper helper"),
                row.replace(HASH, "invalid"))) {
            assertTrue(ExecutionVisualSpawnRules.parse(new StringReader(malformed)).isEmpty());
        }
        var bundled = ExecutionVisualSpawnRules.rules();
        assertEquals(71, bundled.size());
        assertEquals(71, bundled.stream().distinct().count());
        assertTrue(bundled.stream().allMatch(r -> r.id().equals("cataclysm:screen_shake")
                || r.id().equals("legendary_monsters:camera_shake") || r.id().equals("cataclysm:cm_falling_block")));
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
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS,
                goalCheck(true, "AUDITED_CASTER", GOAL, HASH, GOAL_STACK));
        assertEquals(ExecutionEffectPolicy.Decision.OUTSIDE_PROTECTED_TICK,
                goalCheck(false, "PROJECTILE_OWNER", GOAL, HASH, GOAL_STACK));
        for (String relation : List.of("SCOPED_CANDIDATE", "FOREIGN", "AUDITED_VISUAL"))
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

    @Test void selfTeleportRequiresExactAttackCallerAndVictimTick() {
        var r = new ExecutionEffectPolicy.Rule("SELF_TELEPORT", "efpi:self_teleport", ACTOR, HASH,
                "teleportRandomly", 147, List.of(new ExecutionEffectPolicy.Site("updateWithAttack", 329),
                new ExecutionEffectPolicy.Site("tick", 1)));
        var hook = f("net.minecraft.world.entity.Entity", "handler$efpi$independentTeleport", 7, true);
        var tp = f("net.minecraft.world.entity.Entity", "m_6021_", 12, true);
        var origin = f(ACTOR, "teleportRandomly", 147, true);
        var attack = f(ACTOR, "updateWithAttack", 329, true);
        var tick = f(ACTOR, "tick", 1, true);
        var exact = List.of(hook, tp, origin, attack, tick, SERVER);
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS,
                ExecutionEffectPolicy.evaluate(List.of(r), new ExecutionEffectPolicy.Input(true,
                        "SELF_TELEPORT", "efpi:self_teleport", "SAME_ENTITY", ACTOR, HASH, exact)));
        for (var wrong : List.of(List.of(hook, tp, origin, f(ACTOR, "hurt", 21, true), tick, SERVER),
                List.of(hook, tp, f("net.shelmarow.combat_evolution.Animation", "tick", 0, false), tick, SERVER),
                List.of(hook, tp, origin, f(ACTOR, "updateWithAttack", 330, true), tick, SERVER),
                List.of(hook, tp, origin, attack, tick))) {
            assertFalse(ExecutionEffectPolicy.evaluate(List.of(r), new ExecutionEffectPolicy.Input(true,
                    "SELF_TELEPORT", "efpi:self_teleport", "SAME_ENTITY", ACTOR, HASH, wrong))
                    == ExecutionEffectPolicy.Decision.WOULD_SUPPRESS);
        }
        for (var in : List.of(new ExecutionEffectPolicy.Input(false, "SELF_TELEPORT", "efpi:self_teleport",
                        "SAME_ENTITY", ACTOR, HASH, exact),
                new ExecutionEffectPolicy.Input(true, "SELF_TELEPORT", "efpi:self_teleport",
                        "SCOPED_CANDIDATE", ACTOR, HASH, exact),
                new ExecutionEffectPolicy.Input(true, "SELF_TELEPORT", "efpi:self_teleport",
                        "SAME_ENTITY", ACTOR, "b".repeat(64), exact))) {
            assertFalse(ExecutionEffectPolicy.evaluate(List.of(r), in) == ExecutionEffectPolicy.Decision.WOULD_SUPPRESS);
        }
        assertEquals(ExecutionEffectPolicy.Decision.UNSUPPORTED_CHANNEL,
                ExecutionEffectPolicy.evaluateGoal(List.of(r), new ExecutionEffectPolicy.Input(true,
                        "SELF_TELEPORT", "efpi:self_teleport", "SAME_ENTITY", ACTOR, HASH, exact)));
    }

    @Test void lateOwnerAndHelperRulesAreSeparateAndExact() {
        var late = ExecutionVisualSpawnRules.lateOwnerRules();
        var helper = ExecutionVisualSpawnRules.helperParticleRules();
        assertEquals(5, late.size());
        assertEquals(20, helper.size());
        assertTrue(late.stream().allMatch(r -> r.id().equals("legendary_monsters:cloud")
                && r.entity().endsWith(".CloudEntity") && r.actor().endsWith(".Cloud_GolemEntity")
                && r.helper().equals(r.actor())));
        assertTrue(helper.stream().allMatch(r -> r.entity().endsWith(".ParticleUtils")
                && r.helper().equals(r.entity()) && r.id().equals("legendary_monsters:dust_falling")));
        for (var r : java.util.stream.Stream.concat(late.stream(), helper.stream()).toList()) {
            assertFalse(ExecutionVisualSpawnRules.rules().contains(r));
            var terminal = f(r.helper(), r.terminalMethod(), r.terminalBci(), true);
            var caller = f(r.actor(), r.callerMethod(), r.callerBci(), true);
            assertTrue(ExecutionVisualSpawnRules.matches(List.of(r), true, List.of(terminal, caller, TICK, SERVER)));
            assertFalse(ExecutionVisualSpawnRules.matches(List.of(r), false, List.of(terminal, caller, TICK, SERVER)));
            assertFalse(ExecutionVisualSpawnRules.matches(List.of(r), true,
                    List.of(terminal, f(r.actor(), r.callerMethod(), r.callerBci()+1, true), TICK, SERVER)));
            assertFalse(ExecutionVisualSpawnRules.matches(List.of(r), true,
                    List.of(f(r.helper(), r.terminalMethod(), r.terminalBci(), false), caller, TICK, SERVER)));
            assertTrue(ExecutionVisualSpawnRules.select(List.of(r), r.id(), r.entity(), "b".repeat(64),
                    r.actor(), r.actorHash()).isEmpty());
            assertTrue(ExecutionVisualSpawnRules.select(List.of(r), r.id(), r.entity(), r.entityHash(),
                    r.actor(), "b".repeat(64)).isEmpty());
        }
    }

    @Test void cloudSecondFormAttackSpawnsRequireCasterAndExactCallers() {
        var rules = ExecutionEffectRules.rules();
        var lightning = rules.stream().filter(r -> r.id().equals("legendary_monsters:lightning_strike")
                && r.callers().size() == 2).findFirst().orElseThrow();
        var actor = lightning.actor();
        var hash = lightning.fingerprint();
        var stack = List.of(SPAWN, f(actor, "spawnThunder", 184, true),
                f(actor, lightning.callers().get(0).method(), lightning.callers().get(0).bci(), true),
                f(actor, "updateWithAttack", 1325, true), TICK, SERVER);
        assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, ExecutionEffectPolicy.evaluate(rules,
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", lightning.id(), "AUDITED_CASTER", actor, hash, stack)));
        assertEquals(ExecutionEffectPolicy.Decision.UNPROVEN_OWNER, ExecutionEffectPolicy.evaluate(rules,
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", lightning.id(), "SCOPED_CANDIDATE", actor, hash, stack)));
        assertEquals(ExecutionEffectPolicy.Decision.UNVERIFIED_VERSION, ExecutionEffectPolicy.evaluate(rules,
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", lightning.id(), "AUDITED_CASTER", actor, "0".repeat(64), stack)));
        assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_SITE, ExecutionEffectPolicy.evaluate(rules,
                new ExecutionEffectPolicy.Input(true, "ENTITY_SPAWN", lightning.id(), "AUDITED_CASTER", actor, hash,
                        List.of(SPAWN, f(actor, "spawnThunder", 184, true),
                                f(actor, "spawnDoubleThunder", 216, true), f(actor, "updateWithAttack", 4105, true), TICK, SERVER))));
        for (var r : rules.stream().filter(r -> r.actor().equals(actor)
                && (r.id().equals("legendary_monsters:energy_beam") || r.id().equals("legendary_monsters:electric_burst"))).toList()) {
            var exact = List.of(SPAWN, f(actor, r.method(), r.bci(), true), TICK, SERVER);
            assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, ExecutionEffectPolicy.evaluate(rules,
                    new ExecutionEffectPolicy.Input(true, r.channel(), r.id(), "AUDITED_CASTER", actor, hash, exact)));
            assertEquals(ExecutionEffectPolicy.Decision.OUTSIDE_PROTECTED_TICK, ExecutionEffectPolicy.evaluate(rules,
                    new ExecutionEffectPolicy.Input(false, r.channel(), r.id(), "AUDITED_CASTER", actor, hash, exact)));
        }
    }

    @Test void cloudAmbientAndPhaseEffectsRemainNative() {
        var rules = ExecutionEffectRules.rules();
        var actor = rules.stream().filter(r -> r.actor().endsWith(".Cloud_GolemEntity")).findFirst().orElseThrow().actor();
        assertFalse(rules.stream().anyMatch(r -> r.actor().equals(actor) && (
                r.method().equals("m_8107_") && (r.bci() == 218 || r.bci() == 283)
                || r.method().equals("updateWithAttack") && (r.bci() == 4009 || r.bci() == 4091 || r.bci() == 4130 || r.bci() == 92)
                || r.id().equals("minecraft:lightning_bolt"))));
        assertFalse(ExecutionVisualSpawnRules.rules().stream().anyMatch(r -> r.actor().equals(actor)
                && r.callerBci() >= 3790 && r.callerBci() < 4223));
    }
    @Test void ignisSwordFlamesRequireExactAttackCallerOnBothLoaders() {
        var rules = ExecutionEffectRules.rules();
        var flames = rules.stream().filter(r -> r.actor().endsWith(".Ignis_Entity")
                && r.method().equals("Flameswing")).toList();
        assertEquals(56, flames.size());
        var hook = f("net.minecraft.client.multiplayer.ClientLevel", "handler$efpi$independentParticle", 0, false);
        var dispatch = f("net.minecraft.client.multiplayer.ClientLevel", "tickNonPassenger", 0, false);
        for (var r : flames) {
            assertFalse(r.callers().get(0).bci() == 206 || r.callers().get(0).bci() == 421);
            var origin = f(r.actor(), r.method(), r.bci(), true);
            var caller = r.callers().get(0);
            var tick = r.callers().get(1);
            var tail = f(r.actor(), tick.method(), tick.bci(), true);
            var exact = List.of(hook, origin, f(r.actor(), caller.method(), caller.bci(), true), tail, dispatch);
            assertEquals(ExecutionEffectPolicy.Decision.WOULD_SUPPRESS, ExecutionEffectPolicy.evaluate(rules,
                    new ExecutionEffectPolicy.Input(true, "PARTICLE", r.id(), "SCOPED_CANDIDATE", r.actor(), r.fingerprint(), exact)));
            assertEquals(ExecutionEffectPolicy.Decision.OUTSIDE_PROTECTED_TICK, ExecutionEffectPolicy.evaluate(rules,
                    new ExecutionEffectPolicy.Input(false, "PARTICLE", r.id(), "SCOPED_CANDIDATE", r.actor(), r.fingerprint(), exact)));
            for (int preserved : new int[]{206, 421}) {
                var nativePhase = List.of(hook, origin, f(r.actor(), caller.method(), preserved, true), tail, dispatch);
                assertEquals(ExecutionEffectPolicy.Decision.UNCLASSIFIED_SITE, ExecutionEffectPolicy.evaluate(rules,
                        new ExecutionEffectPolicy.Input(true, "PARTICLE", r.id(), "SCOPED_CANDIDATE", r.actor(), r.fingerprint(), nativePhase)));
            }
        }
    }
}

