package dev.nire9734.epicfightposture;

/** Shared version-pinned Scylla adapter. No optional class linkage or state writes. */
public final class CataclysmParryCompatibility {
    private static final String TARGET = "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Scylla.Scylla_Entity";

    public static boolean filter(boolean original, net.minecraft.world.entity.Entity victim,
            net.minecraft.world.damagesource.DamageSource source, String handler, String adapterId) {
        return ExecutionNativeDefenseAdapter.retainOrBypass(original, victim, source,
                ExecutionDefenseAuthorization.Defense.COMBAT_PARRY,
                () -> CataclysmDamageProbeVersion.auditedScylla(victim.getClass()),
                TARGET, CataclysmParryCompatibility.class.getName(), handler, adapterId);
    }

    private CataclysmParryCompatibility() {}
}
