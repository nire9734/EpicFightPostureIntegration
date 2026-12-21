package dev.nire9734.epicfightposture.neoforge;

import dev.nire9734.epicfightposture.PvpPostureEngine;
import dev.nire9734.epicfightposture.ExecutionRangePolicy;

import dev.nire9734.epicfightposture.ExecutionRangePolicy;
import dev.nire9734.epicfightposture.PostureConfigDescriptions;
import dev.nire9734.epicfightposture.ResurrectionExecutionArbitration;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * NeoForge 1.21.1 server-side posture and compatibility settings.
 * Gameplay and multiplayer server-policy synchronization are implemented;
 * cross-version renderer parity still requires live compatibility testing.
 */
public final class NeoForgePostureConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue ATTACK_POSTURE_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PARRY_POSTURE_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue GUARD_BREAK_SOUND_ENABLED;
    public static final ModConfigSpec.BooleanValue GUARD_POSTURE_DAMAGE_ENABLED;
    public static final ModConfigSpec.DoubleValue GUARD_POSTURE_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PROJECTILE_DEFENSE_POSTURE_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue EXECUTION_RANGE_SCALING_ENABLED;
    public static final ModConfigSpec.BooleanValue PVP_POSTURE_ENABLED;
    public static final ModConfigSpec.BooleanValue PVP_ASSASSINATION_ENABLED;
    public static final ModConfigSpec.DoubleValue PVP_MAX;
    public static final ModConfigSpec.DoubleValue PVP_REGEN_DELAY;
    public static final ModConfigSpec.DoubleValue PVP_HIT_COEFFICIENT;
    public static final ModConfigSpec.DoubleValue PVP_GUARD_ATTACKER;
    public static final ModConfigSpec.DoubleValue PVP_GUARD_DEFENDER;
    public static final ModConfigSpec.DoubleValue PVP_IMPACT_ATTACKER;
    public static final ModConfigSpec.DoubleValue PVP_IMPACT_DEFENDER;
    public static final ModConfigSpec.DoubleValue PVP_PARRY_ATTACKER;
    public static final ModConfigSpec.DoubleValue PVP_ARMOR_DIVISOR;
    public static final ModConfigSpec.DoubleValue PVP_GUARD_ARMOR_MAX_REDUCTION;
    public static final ModConfigSpec.DoubleValue PVP_PROJECTILE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue EXECUTION_RANGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PARRY_BASE_MAX_PERCENT;
    public static final ModConfigSpec.DoubleValue PARRY_BASE_MIN_PERCENT;
    public static final ModConfigSpec.DoubleValue POSTURE_BREAK_RESISTANCE_STEP;
    public static final ModConfigSpec.DoubleValue POSTURE_BREAK_RESISTANCE_MAX;
    public static final ModConfigSpec.DoubleValue REGEN_DELAY_SECONDS;
    public static final ModConfigSpec.DoubleValue REGEN_PERCENT_PER_SECOND;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ATTACK_POSTURE_DAMAGE_MULTIPLIERS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> PARRY_POSTURE_DAMAGE_MULTIPLIERS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ENTITY_BLACKLIST;
    public static final ModConfigSpec.BooleanValue AUTOMATIC_COMPATIBILITY;
    public static final ModConfigSpec.BooleanValue RESURRECTION_EXECUTION_COMPATIBILITY;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MOD_ALLOWLIST;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MOD_DENYLIST;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("posture");
        ATTACK_POSTURE_DAMAGE_MULTIPLIER = builder
                .comment(PostureConfigDescriptions.ATTACK_MULTIPLIER)
                .defineInRange("attack_posture_damage_multiplier", 1.0D, 0.0D, 100.0D);
        PARRY_POSTURE_DAMAGE_MULTIPLIER = builder
                .comment(PostureConfigDescriptions.PARRY_MULTIPLIER)
                .defineInRange("parry_posture_damage_multiplier", 1.0D, 0.0D, 100.0D);
        GUARD_BREAK_SOUND_ENABLED = builder
                .comment(PostureConfigDescriptions.GUARD_BREAK_SOUND_ENABLED)
                .define("guard_break_sound_enabled", true);
        GUARD_POSTURE_DAMAGE_ENABLED = builder
                .comment(PostureConfigDescriptions.GUARD_ENABLED)
                .define("guard_posture_damage_enabled", true);
        GUARD_POSTURE_DAMAGE_MULTIPLIER = builder
                .comment(PostureConfigDescriptions.GUARD_MULTIPLIER)
                .defineInRange("guard_posture_damage_multiplier", 0.25D, 0.0D, 100.0D);
        PROJECTILE_DEFENSE_POSTURE_MULTIPLIER = builder
                .comment(PostureConfigDescriptions.PROJECTILE_DEFENSE_MULTIPLIER)
                .defineInRange("projectile_defense_posture_multiplier", 0.0D, 0.0D, 100.0D);
        EXECUTION_RANGE_SCALING_ENABLED = builder
                .comment(PostureConfigDescriptions.EXECUTION_RANGE_SCALING_ENABLED)
                .define("execution_range_scaling_enabled", true);
        EXECUTION_RANGE_MULTIPLIER = builder
                .comment(PostureConfigDescriptions.EXECUTION_RANGE_MULTIPLIER)
                .defineInRange("execution_range_multiplier", 1.0D,
                        ExecutionRangePolicy.MIN_MULTIPLIER, ExecutionRangePolicy.MAX_MULTIPLIER);
        PARRY_BASE_MAX_PERCENT = builder
                .comment(PostureConfigDescriptions.PARRY_BASE_MAX)
                .defineInRange("parry_base_max_percent", 22.0D, 0.0D, 100.0D);
        PARRY_BASE_MIN_PERCENT = builder
                .comment(PostureConfigDescriptions.PARRY_BASE_MIN)
                .defineInRange("parry_base_min_percent", 10.0D, 0.0D, 100.0D);
        POSTURE_BREAK_RESISTANCE_STEP = builder
                .comment(PostureConfigDescriptions.BREAK_RESISTANCE_STEP)
                .defineInRange("posture_break_resistance_step", 0.5D, 0.0D, 100.0D);
        POSTURE_BREAK_RESISTANCE_MAX = builder
                .comment(PostureConfigDescriptions.BREAK_RESISTANCE_MAX)
                .defineInRange("posture_break_resistance_max", 2.0D, 1.0D, 100.0D);
        builder.pop();

        builder.push("pvp");
        PVP_POSTURE_ENABLED = builder
                .comment(PostureConfigDescriptions.PVP_POSTURE_ENABLED)
                .define("posture_enabled", PvpPostureEngine.DEFAULT_ENABLED);
        PVP_ASSASSINATION_ENABLED = builder.comment(PostureConfigDescriptions.PVP_ASSASSINATION_ENABLED)
                .define("assassination_enabled", ExecutionRangePolicy.DEFAULT_PVP_ASSASSINATION);
        PVP_MAX = builder.comment(PostureConfigDescriptions.PVP_MAX).defineInRange("max", PvpPostureEngine.DEFAULT_SETTINGS.referenceMax(), 1D, 10000D);
        PVP_REGEN_DELAY = builder.comment(PostureConfigDescriptions.PVP_REGEN_DELAY).defineInRange("regen_delay", PvpPostureEngine.DEFAULT_SETTINGS.regenDelayTicks() / 20D, 0D, 120D);
        PVP_HIT_COEFFICIENT = builder.comment(PostureConfigDescriptions.PVP_HIT_COEFFICIENT).defineInRange("hit_coefficient", PvpPostureEngine.DEFAULT_SETTINGS.hitCoefficient(), 0D, 100D);
        PVP_GUARD_ATTACKER = builder.comment(PostureConfigDescriptions.PVP_GUARD_ATTACKER).defineInRange("guard_attacker", PvpPostureEngine.DEFAULT_SETTINGS.guardAttacker(), 0D, 100D);
        PVP_GUARD_DEFENDER = builder.comment(PostureConfigDescriptions.PVP_GUARD_DEFENDER).defineInRange("guard_defender", PvpPostureEngine.DEFAULT_SETTINGS.guardDefender(), 0D, 100D);
        PVP_IMPACT_ATTACKER = builder.comment(PostureConfigDescriptions.PVP_IMPACT_ATTACKER).defineInRange("impact_attacker", PvpPostureEngine.DEFAULT_SETTINGS.impactAttacker(), 0D, 100D);
        PVP_IMPACT_DEFENDER = builder.comment(PostureConfigDescriptions.PVP_IMPACT_DEFENDER).defineInRange("impact_defender", PvpPostureEngine.DEFAULT_SETTINGS.impactDefender(), 0D, 100D);
        PVP_PARRY_ATTACKER = builder.comment(PostureConfigDescriptions.PVP_PARRY_ATTACKER).defineInRange("parry_attacker", PvpPostureEngine.DEFAULT_SETTINGS.parryAttacker(), 0D, 100D);
        PVP_ARMOR_DIVISOR = builder.comment(PostureConfigDescriptions.PVP_ARMOR_DIVISOR).defineInRange("armor_divisor", PvpPostureEngine.DEFAULT_SETTINGS.armorDivisor(), 0.01D, 10000D);
        PVP_GUARD_ARMOR_MAX_REDUCTION = builder.comment(PostureConfigDescriptions.PVP_GUARD_ARMOR_MAX_REDUCTION).defineInRange("guard_armor_max_reduction", PvpPostureEngine.DEFAULT_SETTINGS.guardArmorMaxReduction(), 0D, 1D);
        PVP_PROJECTILE_MULTIPLIER = builder.comment(PostureConfigDescriptions.PVP_PROJECTILE_MULTIPLIER).defineInRange("projectile_multiplier", PvpPostureEngine.DEFAULT_SETTINGS.projectileMultiplier(), 0D, 100D);
        builder.pop();

        builder.push("regeneration");
        REGEN_DELAY_SECONDS = builder
                .comment(PostureConfigDescriptions.REGEN_DELAY)
                .defineInRange("delay_seconds", 15.0D, 0.0D, 60.0D);
        REGEN_PERCENT_PER_SECOND = builder
                .comment(PostureConfigDescriptions.REGEN_RATE)
                .defineInRange("percent_per_second", 2.0D, 0.0D, 100.0D);
        builder.pop();

        builder.push("entities");
        ATTACK_POSTURE_DAMAGE_MULTIPLIERS = builder
                .comment(PostureConfigDescriptions.ATTACK_ENTITY_MULTIPLIERS,
                        PostureConfigDescriptions.ATTACK_ENTITY_EXAMPLE)
                .defineListAllowEmpty("attack_posture_damage_multipliers", List.of(), () -> "", value -> value instanceof String);
        PARRY_POSTURE_DAMAGE_MULTIPLIERS = builder
                .comment(PostureConfigDescriptions.PARRY_ENTITY_MULTIPLIERS,
                        PostureConfigDescriptions.PARRY_ENTITY_EXAMPLE)
                .defineListAllowEmpty("parry_posture_damage_multipliers", List.of(), () -> "", value -> value instanceof String);
        ENTITY_BLACKLIST = builder
                .comment(PostureConfigDescriptions.ENTITY_BLACKLIST,
                        PostureConfigDescriptions.ENTITY_BLACKLIST_EXAMPLE)
                .defineListAllowEmpty("entity_blacklist", List.of(), () -> "", value -> value instanceof String);
        builder.pop();

        builder.push("compatibility");
        AUTOMATIC_COMPATIBILITY = builder
                .comment(PostureConfigDescriptions.AUTOMATIC_COMPATIBILITY)
                .define("automatic_compatibility", true);
        RESURRECTION_EXECUTION_COMPATIBILITY = builder
                .comment(PostureConfigDescriptions.RESURRECTION_EXECUTION_COMPATIBILITY)
                .define(ResurrectionExecutionArbitration.CONFIG_PATH, true);
        MOD_ALLOWLIST = builder
                .comment(PostureConfigDescriptions.MOD_ALLOWLIST)
                .defineListAllowEmpty("mod_allowlist", List.of(), () -> "", value -> value instanceof String);
        MOD_DENYLIST = builder
                .comment(PostureConfigDescriptions.MOD_DENYLIST)
                .defineListAllowEmpty("mod_denylist", List.of(), () -> "", value -> value instanceof String);
        builder.pop();

        SPEC = builder.build();
    }

    private NeoForgePostureConfig() {}
}
