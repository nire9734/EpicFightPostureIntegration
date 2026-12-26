package dev.nire9734.epicfightposture.compat.golem;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.Map;
import java.util.Locale;
import java.util.EnumSet;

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
    // Dawn Day 20.15.1.22.0 and MEA fist: retained exact pairs.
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

    static Pair observedPair(String attack, String victim) {
        if (attack == null || victim == null) return null;
        return PAIR_FAMILIES.get(new ClipPair(attack, victim));
    }

    /** Only existing exact entries can seed a shared-victim inference. The
     * caller must corroborate that source with a registered CE Type and exact
     * offset, rotation and duration. No first-match/registration-order choice. */
    static Pair sharedVictimPair(String attack, String victim, Pair category,
            Predicate<String> sameRegisteredPlacement) {
        if (!sameDirectory(attack, victim)) return null;
        EnumSet<Pair> matches = EnumSet.noneOf(Pair.class);
        for (var entry : PAIR_FAMILIES.entrySet()) {
            ClipPair clips = entry.getKey();
            if (clips.victim().equals(victim) && sameDirectory(attack, clips.attack())
                    && sameRegisteredPlacement.test(clips.attack())) matches.add(entry.getValue());
        }
        if (matches.size() != 1) return null;
        Pair result = matches.iterator().next();
        // A known attack from a different pair must not be treated as a new alias.
        for (var entry : PAIR_FAMILIES.entrySet()) {
            if (entry.getKey().attack().equals(attack) && entry.getValue() != result) return null;
        }
        return category != null && category != result ? null : result;
    }

    static boolean hasKnownVictim(String victim) {
        return victim != null && PAIR_FAMILIES.keySet().stream().anyMatch(p -> p.victim().equals(victim));
    }

    /** For genuinely new paired assets, use independent category and clip
     * name evidence. These are generic weapon-family terms, not item or
     * provider IDs. Unknown/conflicting terms do not select a pair. */
    static Pair semanticPair(String category, Pair standard, String attack, String victim) {
        if (!sameDirectory(attack, victim)) return null;
        String a = stem(attack, "_execute");
        String v = stem(victim, "_executed");
        if (v == null) v = stem(victim, "_execute_hit");
        if (a == null || !a.equals(v)) return null;
        Pair fromCategory = standard != null ? standard : semanticFamily(category);
        Pair fromClip = semanticFamily(a);
        // Both pieces of evidence must agree; not a fuzzy weapon name guess.
        return fromCategory != null && fromCategory == fromClip ? fromCategory : null;
    }

    static Pair semanticFamily(String name) {
        if (name == null) return null;
        Pair result = null;
        for (String token : name.toLowerCase(Locale.ROOT).split("_")) {
            // No attempt to reinterpret multi-weapon or ranged choreography.
            if (token.equals("dual") || token.equals("mounted") || token.equals("ranged")) return null;
            Pair next = switch (token) {
                case "sword", "longsword" -> Pair.SWORD;
                case "tachi", "katana", "uchigatana" -> Pair.TACHI;
                case "dagger", "knife" -> Pair.DAGGER;
                case "spear", "poleblade", "staff", "battlestaff" -> Pair.SPEAR;
                case "axe", "colossalsword" -> Pair.COLOSSALSWORD;
                case "greatsword", "trident" -> Pair.GREATSWORD;
                default -> null;
            };
            if (next != null) {
                if (result != null && result != next) return null;
                result = next;
            }
        }
        return result;
    }

    private static String stem(String id, String suffix) {
        int slash = id.lastIndexOf('/');
        String name = id.substring(slash + 1);
        return name.endsWith(suffix) ? name.substring(0, name.length() - suffix.length()) : null;
    }

    private static boolean sameDirectory(String a, String b) {
        if (a == null || b == null) return false;
        int i = a.lastIndexOf('/'), j = b.lastIndexOf('/');
        return i > a.indexOf(':') && j > b.indexOf(':') && a.indexOf(':') > 0
                && b.indexOf(':') > 0 && a.substring(0, i).equals(b.substring(0, j));
    }

    static boolean validInferenceMetadata(double x, double y, double z, float rotation, int ticks) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Float.isFinite(rotation) && x > 0 && ticks > 0;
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

    /** No second resolver call; unavailable or inconclusive choices preserve the original. */
    static <T> T choose(T selected, Pair pair, Function<Pair, T> resolveCanonical) {
        if (selected == null || pair == null) return selected;
        T canonical = resolveCanonical.apply(pair);
        return canonical == null ? selected : canonical;
    }

    private GolemCategoryFallbackPolicy() {}
}
