package dev.nire9734.epicfightposture.compat.golem;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.Map;

/** Deterministic canonical pair selection after the runtime mismatch checks. */
public final class GolemCategoryFallbackPolicy {
    enum Pair { SWORD, TACHI, DAGGER, SPEAR, COLOSSALSWORD, GREATSWORD }

    /** The observed category must be the exact nonnull candidate at the declined hook and return. */
    public static boolean matchesDeclinedCandidate(Object candidate, Object observedCategoryCandidate, boolean declined) {
        return declined && candidate != null && candidate == observedCategoryCandidate;
    }

    private record ClipPair(String attack, String victim) {}
    private static final String MEA = "combat_evolution_resurrection:biped/cdmoveset_clone/";
    // Exact registered pairs audited in MEA 1.5, mapped to the equivalent
    // existing CE category family. No weapon IDs and no provider class loads.
    // No dual-wield or unarmed alias unless its own safe pair is reviewed.
    private static final Map<ClipPair, Pair> PAIR_FAMILIES = Map.of(
            mea("sword"), Pair.SWORD,
            mea("longsword"), Pair.SWORD,
            mea("katana"), Pair.TACHI,
            mea("tachi"), Pair.TACHI,
            mea("dagger"), Pair.DAGGER,
            mea("spear"), Pair.SPEAR,
            mea("trident"), Pair.GREATSWORD,
            mea("greatsword"), Pair.GREATSWORD);
    private static ClipPair mea(String stem) {
        return new ClipPair(MEA + stem + "_execute", MEA + stem + "_execute_hit");
    }

    static Pair observedPair(String attack, String victim) {
        if (attack == null || victim == null) return null;
        return PAIR_FAMILIES.get(new ClipPair(attack, victim));
    }

    /** Runtime native pair aliases are independent of addon IDs. Multiple
     * families can use identical clips (CE spear/colossal); require an exact
     * unique placement/time match if the clip identities alone are ambiguous. */
    static Pair uniqueCanonicalPair(Predicate<Pair> sameClips, Predicate<Pair> samePlacement) {
        Pair only = null, exact = null;
        int matches = 0, exactMatches = 0;
        for (Pair pair : Pair.values()) {
            if (!sameClips.test(pair)) continue;
            only = pair;
            matches++;
            if (samePlacement.test(pair)) {
                exact = pair;
                exactMatches++;
            }
        }
        return matches == 1 ? only : exactMatches == 1 ? exact : null;
    }

    /** No second category lookup and no fallback for an unknown pair or an unavailable asset. */
    static <T> T choose(T selected, Pair pair, Function<Pair, T> resolveCanonical) {
        if (selected == null || pair == null) return selected;
        T canonical = resolveCanonical.apply(pair);
        return canonical == null ? selected : canonical;
    }

    private GolemCategoryFallbackPolicy() {}
}
