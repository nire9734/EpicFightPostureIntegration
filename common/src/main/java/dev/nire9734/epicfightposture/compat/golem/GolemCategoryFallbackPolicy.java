package dev.nire9734.epicfightposture.compat.golem;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.Map;

/** Deterministic canonical pair selection after the runtime mismatch checks. */
public final class GolemCategoryFallbackPolicy {
    enum Pair { SWORD, TACHI, DAGGER, SPEAR, COLOSSALSWORD, GREATSWORD }

    /** The observed item/category must be the exact nonnull candidate at the declined hook and return. */
    public static boolean matchesDeclinedCandidate(Object candidate, Object observedCategoryCandidate, boolean declined) {
        return declined && candidate != null && candidate == observedCategoryCandidate;
    }

    private record ClipPair(String attack, String victim) {}
    private static final String MEA = "combat_evolution_resurrection:biped/cdmoveset_clone/";
    // Exact registered pairs audited in MEA 1.5, mapped to the equivalent
    // existing CE category family. No weapon IDs and no provider class loads.
    // Dawn Day 20.15.1.22.0 and MEA fist: only the reported exact pairs.
    // These are whole native fallback pairs, not equivalent custom choreography.
    private static final Map<ClipPair, Pair> PAIR_FAMILIES = Map.ofEntries(
            Map.entry(mea("sword"), Pair.SWORD),
            Map.entry(mea("longsword"), Pair.SWORD),
            Map.entry(mea("katana"), Pair.TACHI),
            Map.entry(mea("tachi"), Pair.TACHI),
            Map.entry(mea("dagger"), Pair.DAGGER),
            Map.entry(mea("spear"), Pair.SPEAR),
            Map.entry(mea("trident"), Pair.GREATSWORD),
            Map.entry(mea("greatsword"), Pair.GREATSWORD),
            // CE itself defaults to SWORD for unregistered categories; no native fist pair.
            Map.entry(mea("fist"), Pair.SWORD),
            Map.entry(dawnDay("light_greatsword"), Pair.SWORD),
            Map.entry(dawnDay("twinblade"), Pair.SPEAR),
            Map.entry(dawnDay("scythe"), Pair.GREATSWORD),
            Map.entry(dawnDay("rusty_axe"), Pair.COLOSSALSWORD),
            Map.entry(dawnDay("iron_fist"), Pair.SWORD));
    private static ClipPair mea(String stem) {
        return new ClipPair(MEA + stem + "_execute", MEA + stem + "_execute_hit");
    }

    private static ClipPair dawnDay(String stem) {
        String prefix = "epicfight_dd:biped/execution/";
        return new ClipPair(prefix + stem + "_execute", prefix + stem + "_executed");
    }

    /** Item overrides may opt into only the specific reported Dawn Day pairs.
     * Never infer their motion from a category or an unrelated provider. */
    static Pair observedItemPair(String attack, String victim) {
        if (attack == null || victim == null) return null;
        ClipPair clips = new ClipPair(attack, victim);
        if (clips.equals(dawnDay("light_greatsword"))
                || clips.equals(dawnDay("rusty_axe"))
                || clips.equals(dawnDay("iron_fist"))) return PAIR_FAMILIES.get(clips);
        return null;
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
