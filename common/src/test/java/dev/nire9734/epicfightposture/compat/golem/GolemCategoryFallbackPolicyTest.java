package dev.nire9734.epicfightposture.compat.golem;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GolemCategoryFallbackPolicyTest {
    @Test
    void requiresObservedCategoryIdentityAndActualDecline() {
        String selected = new String("same fields");
        String other = new String("same fields");
        assertTrue(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(selected, selected, true));
        assertFalse(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(selected, selected, false));
        assertFalse(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(selected, other, true));
        assertFalse(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(selected, null, true));
        assertFalse(GolemCategoryFallbackPolicy.matchesDeclinedCandidate(null, null, true));
    }

    @Test
    void knownPairReplacesEntireCandidateExactlyOnce() {
        Object selected = new Object();
        Object canonical = new Object();
        for (var pair : GolemCategoryFallbackPolicy.Pair.values()) {
            AtomicInteger calls = new AtomicInteger();
            assertSame(canonical, GolemCategoryFallbackPolicy.choose(selected, pair, observed -> {
                calls.incrementAndGet();
                assertSame(pair, observed);
                return canonical;
            }));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void unknownCategoryOrMissingCandidateNeverResolvesAnotherPair() {
        Object selected = new Object();
        assertSame(selected, GolemCategoryFallbackPolicy.choose(selected, null, pair -> {
            fail("Unknown or nondeterministic category must not select another type");
            return null;
        }));
        assertNull(GolemCategoryFallbackPolicy.choose(null, GolemCategoryFallbackPolicy.Pair.TACHI, pair -> {
            fail("Missing CE candidate must not select another type");
            return new Object();
        }));
    }

    @Test
    void observedCompletePairMapsIndependentlyOfWeaponCategory() {
        String attack = "combat_evolution_resurrection:biped/cdmoveset_clone/greatsword_execute";
        String victim = "combat_evolution_resurrection:biped/cdmoveset_clone/greatsword_execute_hit";
        assertEquals(GolemCategoryFallbackPolicy.Pair.GREATSWORD,
                GolemCategoryFallbackPolicy.observedPair(attack, victim));
        String spear = "combat_evolution_resurrection:biped/cdmoveset_clone/spear_execute";
        String spearVictim = "combat_evolution_resurrection:biped/cdmoveset_clone/spear_execute_hit";
        assertEquals(GolemCategoryFallbackPolicy.Pair.SPEAR,
                GolemCategoryFallbackPolicy.observedPair(spear, spearVictim));
        assertNull(GolemCategoryFallbackPolicy.observedPair(attack, spearVictim));
        assertNull(GolemCategoryFallbackPolicy.observedPair(spear, victim));
        assertNull(GolemCategoryFallbackPolicy.observedPair(attack, "other:greatsword_execute_hit"));
        assertNull(GolemCategoryFallbackPolicy.observedPair("other:greatsword_execute", victim));
        assertNull(GolemCategoryFallbackPolicy.observedPair(attack, null));
        assertNull(GolemCategoryFallbackPolicy.observedPair(null, victim));
        assertNull(GolemCategoryFallbackPolicy.observedPair("unknown:greatsword", "unknown:greatsword_hit"));
    }

    @Test
    void otherReviewedFamiliesAndUnknownMotion() {
        String prefix = "combat_evolution_resurrection:biped/cdmoveset_clone/";
        assertEquals(GolemCategoryFallbackPolicy.Pair.TACHI,
                GolemCategoryFallbackPolicy.observedPair(prefix+"katana_execute", prefix+"katana_execute_hit"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.DAGGER,
                GolemCategoryFallbackPolicy.observedPair(prefix+"dagger_execute", prefix+"dagger_execute_hit"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.SWORD,
                GolemCategoryFallbackPolicy.observedPair(prefix+"longsword_execute", prefix+"longsword_execute_hit"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.SWORD,
                GolemCategoryFallbackPolicy.observedPair(prefix+"fist_execute", prefix+"fist_execute_hit"));
        assertNull(GolemCategoryFallbackPolicy.observedPair(prefix+"dual_greatsword_execute", prefix+"sword_execute_hit"));
    }

    @Test
    void reviewedDawnDayPairsAndRestrictedItemRoute() {
        String p = "epicfight_dd:biped/execution/";
        assertEquals(GolemCategoryFallbackPolicy.Pair.SWORD,
                GolemCategoryFallbackPolicy.observedItemPair(p+"light_greatsword_execute", p+"light_greatsword_executed"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.COLOSSALSWORD,
                GolemCategoryFallbackPolicy.observedItemPair(p+"rusty_axe_execute", p+"rusty_axe_executed"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.SWORD,
                GolemCategoryFallbackPolicy.observedItemPair(p+"iron_fist_execute", p+"iron_fist_executed"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.GREATSWORD,
                GolemCategoryFallbackPolicy.observedPair(p+"scythe_execute", p+"scythe_executed"));
        assertEquals(GolemCategoryFallbackPolicy.Pair.SPEAR,
                GolemCategoryFallbackPolicy.observedPair(p+"twinblade_execute", p+"twinblade_executed"));
        assertNull(GolemCategoryFallbackPolicy.observedItemPair(p+"scythe_execute", p+"scythe_executed"));
        assertNull(GolemCategoryFallbackPolicy.observedItemPair(p+"rusty_axe_execute", p+"rusty_axe_executed_killed"));
        assertNull(GolemCategoryFallbackPolicy.observedItemPair(p+"iron_fist_execute", p+"rusty_axe_executed"));
        assertNull(GolemCategoryFallbackPolicy.observedItemPair("combat_evolution_resurrection:biped/cdmoveset_clone/fist_execute",
                "combat_evolution_resurrection:biped/cdmoveset_clone/fist_execute_hit"));
        assertNull(GolemCategoryFallbackPolicy.observedPair(p+"unknown_execute", p+"unknown_executed"));
    }

    @Test
    void genericNativeAliasesRequireUniqueEvidence() {
        var spear = GolemCategoryFallbackPolicy.Pair.SPEAR;
        var colossal = GolemCategoryFallbackPolicy.Pair.COLOSSALSWORD;
        var sword = GolemCategoryFallbackPolicy.Pair.SWORD;
        assertEquals(sword, GolemCategoryFallbackPolicy.uniqueCanonicalPair(p -> p == sword, p -> false));
        assertEquals(spear, GolemCategoryFallbackPolicy.uniqueCanonicalPair(
                p -> p == spear || p == colossal, p -> p == spear));
        assertNull(GolemCategoryFallbackPolicy.uniqueCanonicalPair(
                p -> p == spear || p == colossal, p -> false));
        assertNull(GolemCategoryFallbackPolicy.uniqueCanonicalPair(
                p -> p == spear || p == colossal, p -> true));
        assertNull(GolemCategoryFallbackPolicy.uniqueCanonicalPair(p -> false, p -> true));
    }

    @Test
    void unavailableCanonicalPreservesOriginalForExistingRejection() {
        Object selected = new Object();
        assertSame(selected, GolemCategoryFallbackPolicy.choose(selected,
                GolemCategoryFallbackPolicy.Pair.TACHI, pair -> null));
    }
}
