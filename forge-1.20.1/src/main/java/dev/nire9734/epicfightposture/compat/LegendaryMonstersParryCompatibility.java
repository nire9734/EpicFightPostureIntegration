package dev.nire9734.epicfightposture.compat;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import dev.nire9734.epicfightposture.ExecutionDefenseAuthorization.Defense;
import dev.nire9734.epicfightposture.ExecutionNativeDefenseAdapter;

/**
 * LM 2.2.4 Forge: only exact audited class bytes, not the misleading mods.toml version.
 * Unknown/missing resources and subclasses retain native behavior. ClassValue
 * caches the bounded read until that runtime class is unloaded.
 */
public final class LegendaryMonstersParryCompatibility {
    public static final String PALADIN = "net.miauczel.legendary_monsters.entity.AnimatedMonster.IAnimatedBoss.PossessedPaladin.PossessedPaladinEntity";
    public static final String OBLITERATOR = "net.miauczel.legendary_monsters.entity.AnimatedMonster.IAnimatedBoss.TheObliterator.TheObliteratorEntity";
    private static final String BOSS = "net.miauczel.legendary_monsters.entity.AnimatedMonster.OriginClasses.IAnimatedBoss";
    private static final String MONSTER = "net.miauczel.legendary_monsters.entity.AnimatedMonster.OriginClasses.IAnimatedMonster";
    private static final Map<String, String> AUDITED = Map.of(
            PALADIN, "c379e3aba5fd8a3faf97cf8fb627805ff50b1ea4190c201ec1da2eeefeef7948",
            OBLITERATOR, "7ffd47e02b4b3bff08a17a33c99c3a2814c288002f809706fb32f52137c61bd1",
            BOSS, "ad787a983d63960ec73743e79e72ced02d9666221a91caa31df34a54eac90d9f",
            MONSTER, "bcce902d7cd8937417fb42ff9f916541d07eee5952eee059c0ada6ca036232c5");
    private static final int MAX_CLASS_BYTES = 512 * 1024;
    private static final ClassValue<Boolean> COMPATIBLE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            String expected = AUDITED.get(type.getName());
            if (expected == null) return false;
            try (InputStream in = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
                if (in == null) return false;
                byte[] bytes = in.readNBytes(MAX_CLASS_BYTES + 1);
                if (bytes.length > MAX_CLASS_BYTES) return false;
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(expected);
            } catch (Exception | LinkageError failure) {
                return false;
            }
        }
    };

    private static boolean compatibleHierarchy(Class<?> target) {
        Class<?> boss = target.getSuperclass();
        Class<?> monster = boss == null ? null : boss.getSuperclass();
        return (target.getName().equals(PALADIN) || target.getName().equals(OBLITERATOR))
                && boss != null && boss.getName().equals(BOSS)
                && monster != null && monster.getName().equals(MONSTER)
                && COMPATIBLE.get(target) && COMPATIBLE.get(boss) && COMPATIBLE.get(monster);
    }

    public static boolean filter(boolean original, Entity victim, DamageSource source, String targetClass) {
        return ExecutionNativeDefenseAdapter.retainOrBypass(original, victim, source, Defense.COMBAT_PARRY,
                () -> compatibleHierarchy(victim.getClass()), targetClass,
                LegendaryMonstersParryCompatibility.class.getName(), "efpi$lmExecutionParry", "legendary_monsters");
    }

    /** Only the audited Paladin hurt guard predicate; not a phase/invulnerability bypass. */
    public static boolean filterGuard(boolean original, Entity victim, DamageSource source) {
        return ExecutionNativeDefenseAdapter.retainOrBypass(original, victim, source, Defense.COMBAT_GUARD,
                () -> compatibleHierarchy(victim.getClass()), PALADIN,
                LegendaryMonstersParryCompatibility.class.getName(), "efpi$lmExecutionGuard", "legendary_monsters");
    }

    private LegendaryMonstersParryCompatibility() {}
}

