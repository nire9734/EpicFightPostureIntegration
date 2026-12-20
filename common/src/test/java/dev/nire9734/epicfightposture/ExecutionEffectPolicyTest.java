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
        assertEquals(14, ExecutionEffectRules.rules().size());
        assertEquals("", ExecutionEffectRules.fingerprint("ENTITY_SOUND", ID, getClass()));
    }
}
