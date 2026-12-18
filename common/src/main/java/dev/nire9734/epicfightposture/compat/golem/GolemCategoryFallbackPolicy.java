package dev.nire9734.epicfightposture.compat.golem;

import java.util.function.Function;

/** Deterministic canonical pair selection after the runtime mismatch checks. */
public final class GolemCategoryFallbackPolicy {
    enum Pair { SWORD, TACHI, DAGGER, SPEAR, COLOSSALSWORD, GREATSWORD }

    /** The observed category must be the exact nonnull candidate at the declined hook and return. */
    public static boolean matchesDeclinedCandidate(Object candidate, Object observedCategoryCandidate, boolean declined) {
        return declined && candidate != null && candidate == observedCategoryCandidate;
    }

    /** No second category lookup and no fallback for an unknown pair or an unavailable asset. */
    static <T> T choose(T selected, Pair pair, Function<Pair, T> resolveCanonical) {
        if (selected == null || pair == null) return selected;
        T canonical = resolveCanonical.apply(pair);
        return canonical == null ? selected : canonical;
    }

    private GolemCategoryFallbackPolicy() {}
}
