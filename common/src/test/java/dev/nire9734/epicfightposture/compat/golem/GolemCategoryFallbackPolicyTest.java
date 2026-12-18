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
    void unavailableCanonicalPreservesOriginalForExistingRejection() {
        Object selected = new Object();
        assertSame(selected, GolemCategoryFallbackPolicy.choose(selected,
                GolemCategoryFallbackPolicy.Pair.TACHI, pair -> null));
    }
}
