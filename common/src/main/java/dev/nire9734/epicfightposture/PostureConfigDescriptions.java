package dev.nire9734.epicfightposture;

/**
 * Shared server-config comments for both loaders. One sentence each, ending
 * with an example of the value's scale. Defaults are not repeated here; the
 * README's configuration table lists them. Use "guard break" for a Posture
 * break and "Posture" (capitalized) for the resource.
 */
public final class PostureConfigDescriptions {
    public static final String ATTACK_MULTIPLIER =
            "Posture damage from attacks (1.0 = normal, 0.0 = none).";
    public static final String PARRY_MULTIPLIER =
            "Posture damage from parries (1.0 = normal, 0.0 = none).";
    public static final String GUARD_BREAK_SOUND_ENABLED =
            "Play Epic Fight neutralize sounds for confirmed mob Posture breaks when Epic Fight has not already played one.";
    public static final String GUARD_ENABLED =
            "Let successful normal guards and Impact Guard damage the attacker's Posture.";
    public static final String GUARD_MULTIPLIER =
            "Posture damage from normal guards, relative to a parry (0.25 = 25%).";
    public static final String PROJECTILE_DEFENSE_MULTIPLIER =
            "Posture damage from parrying or guarding projectiles, relative to melee (0.0 = none, 1.0 = same).";
    public static final String EXECUTION_RANGE_SCALING_ENABLED =
            "Scale execution and assassination range by weapon reach (false = base ranges; PvE assassination base remains 2.5 blocks)."
                    + " To disable executions or assassinations, use Combat Evolution's enabledExecution / enabledAssassination.";
    public static final String EXECUTION_RANGE_MULTIPLIER =
            "Execution and assassination range multiplier (1.0 = normal, 2.0 = double, minimum 0.5).";
    public static final String PVP_POSTURE_ENABLED =
            "PvP Posture: a player's Epic Fight stamina is their Posture against other players. Also requires pvp=true in server.properties. When false, players cannot execute or assassinate other players. Mobs are not affected.";
    public static final String PVP_ASSASSINATION_ENABLED =
            "Allow rear assassinations between players. Guard break executions and mob assassinations are not affected.";
    public static final String PVP_MAX =
            "Scale of the PvP costs below: a cost of 100 equals the player's maximum stamina.";
    public static final String PVP_REGEN_DELAY =
            "Seconds before natural stamina recovery after PvP stamina loss.";
    public static final String PVP_HIT_COEFFICIENT =
            "Stamina drained by hits from other players (same formula as attacks on mobs).";
    public static final String PVP_GUARD_ATTACKER =
            "Stamina cost per Impact for an attacker whose hit is blocked by a normal guard.";
    public static final String PVP_GUARD_DEFENDER =
            "Stamina cost per Impact for a player blocking with a normal guard (replaces Epic Fight's guard cost).";
    public static final String PVP_IMPACT_ATTACKER =
            "Stamina cost per Impact for an attacker whose hit is blocked by Impact Guard.";
    public static final String PVP_IMPACT_DEFENDER =
            "Stamina cost per Impact for a player blocking with Impact Guard (replaces Epic Fight's guard cost).";
    public static final String PVP_PARRY_ATTACKER =
            "Stamina cost per Impact for an attacker whose hit is parried.";
    public static final String PVP_ARMOR_DIVISOR =
            "Stun Armor reduces the defender's hit and guard costs: cost / (1 + stun armor / this value).";
    public static final String PVP_GUARD_ARMOR_MAX_REDUCTION =
            "Maximum Stun Armor reduction of PvP guard costs (0.4 = up to 40%, 0 = no discount, 1 = uncapped). Direct hits are unaffected.";
    public static final String PVP_PROJECTILE_MULTIPLIER =
            "PvP costs for parried or blocked projectiles (0 = Epic Fight's normal guard cost).";
    public static final String PARRY_BASE_MAX =
            "Parry damage against weak mobs (low base health and armor), in % of max Posture.";
    public static final String PARRY_BASE_MIN =
            "Parry damage against strong mobs (high base health and armor), in % of max Posture.";
    public static final String BREAK_RESISTANCE_STEP =
            "Extra Posture resistance gained per guard break (0.5 = +50% per guard break).";
    public static final String BREAK_RESISTANCE_MAX =
            "Maximum guard break resistance (2.0 = Posture damage halved).";
    public static final String REGEN_DELAY =
            "Seconds without Posture damage before regeneration starts.";
    public static final String REGEN_RATE =
            "Posture regenerated per second, in % of max Posture.";
    public static final String ATTACK_ENTITY_MULTIPLIERS =
            "Per-mob attack multipliers; each entry replaces the global attack multiplier.";
    public static final String ATTACK_ENTITY_EXAMPLE =
            "Format: [\"modid:mob=multiplier\"], e.g. [\"cataclysm:ignis=0.25\"] (0.0-100.0).";
    public static final String PARRY_ENTITY_MULTIPLIERS =
            "Per-mob parry multipliers; each entry replaces the global parry multiplier.";
    public static final String PARRY_ENTITY_EXAMPLE =
            "Format: [\"modid:mob=multiplier\"], e.g. [\"cataclysm:ignis=0.5\"] (0.0-100.0).";
    public static final String ENTITY_BLACKLIST =
            "Mob types excluded from Posture, automatic patches and the health/Posture HUD."
                    + " Clients also apply it before server settings arrive.";
    public static final String ENTITY_BLACKLIST_EXAMPLE =
            "Example: [\"craft_of_the_wild:stone_talus\"]";
    public static final String RESURRECTION_EXECUTION_COMPATIBILITY =
            "Suppress Resurrection execution only during a confirmed, active EFPI-owned guard break. Other Resurrection abilities and native guard breaks are unchanged.";
    public static final String AUTOMATIC_COMPATIBILITY =
            "Automatically add Posture support to compatible mobs."
                    + " false on a client disables it there even if the server enables it.";
    public static final String MOD_ALLOWLIST =
            "Only add automatic support for these mod IDs ([] = all mods).";
    public static final String MOD_DENYLIST =
            "Never add automatic support for these mod IDs; takes priority over the allowlist.";

    private PostureConfigDescriptions() {}
}
