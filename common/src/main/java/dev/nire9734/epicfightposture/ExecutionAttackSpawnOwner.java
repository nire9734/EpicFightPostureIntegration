package dev.nire9734.epicfightposture;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Exact, version-pinned read-only owner access for audited disposable attack entities.
 * No method-name heuristics, lazy caster lookup, optional class linkage or mutations.
 */
final class ExecutionAttackSpawnOwner {
    private record Rule(String name, String field, Set<String> hashes) {}
    private static final Rule[] RULES = {
        new Rule("com.github.L_Ender.cataclysm.entity.effect.Lightning_Storm_Entity", "owner", Set.of(
                "8706e44ed885a4a13ac0f95bc9eefd569358a4e830128a5cb4c4285311649cfa",
                "380b9e349f0a4571f7f0f792b05a01496d087202cd6d12fca53e7bf10e6261c6")),
        new Rule("com.github.L_Ender.cataclysm.entity.projectile.Phantom_Halberd_Entity", "caster", Set.of(
                "c9d6770fdd0365e16d966a683226ce9c9a4fdd6017348290bcfbeecdf817666a",
                "92ddd3692eee61ab0b599028d16dd6ef91a7be4fad8d0877c4a4938e936826bd")),
        new Rule("com.github.L_Ender.cataclysm.entity.projectile.Storm_Serpent_Entity", "caster", Set.of(
                "eae2c327c08f35df1c4a5849b75c2b8a954e525221a89d75ff85dba14e5e2293",
                "8a95a32d64654bf408b4a9f297a092d57b7f5ff62ca56744bd3eb525f60f439a")),
        new Rule("net.miauczel.legendary_monsters.entity.AnimatedMonster.Projectile.LightningBoltEntity", "caster", Set.of(
                "e39c163cd6686d3359f1bb5f0ba76c226fc272bb57b08369fd9d54eabc1c394c")),
        new Rule("net.miauczel.legendary_monsters.entity.AnimatedMonster.Projectile.ElectricityEntity", "caster", Set.of(
                "81242d1e333db8081b2e6953f967590d84389550980c72450bd0c3468a14f169")),
        new Rule("net.miauczel.legendary_monsters.entity.AnimatedMonster.Projectile.EnergyBeamEntity", "caster", Set.of(
                "8d70314daa7ec8c724b9169a5ea3812e9b977cf5cebbb8a2fc2d70a98cc59314")),
        new Rule("net.miauczel.legendary_monsters.entity.AnimatedMonster.Projectile.Tornado", "caster", Set.of(
                "465d00e01ab78af5ce590d17eef82f83cf7ffbc9bf30e15b6e41068c710ab77c")),
        new Rule("net.miauczel.legendary_monsters.entity.AnimatedMonster.Projectile.SoulPillarEntity", "caster", Set.of(
                "caad0c808c1d7247481ece6d27a02cf5c5b7d05688a0f9727ad6f8235ff06676"))
    };
    private static final ClassValue<Optional<Field>> OWNERS = new ClassValue<>() {
        @Override protected Optional<Field> computeValue(Class<?> type) {
            for (Rule rule : RULES) {
                if (!rule.name.equals(type.getName())) continue;
                try {
                    if (!rule.hashes.contains(ExecutionEffectRules.rawFingerprint(type))) return Optional.empty();
                    Field field = type.getDeclaredField(rule.field);
                    if (field.getType() != LivingEntity.class || java.lang.reflect.Modifier.isStatic(field.getModifiers())
                            || !field.trySetAccessible()) return Optional.empty();
                    return Optional.of(field);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };
    static boolean matches(Entity entity, LivingEntity owner) {
        if (entity == null || owner == null || entity.level() != owner.level()) return false;
        try {
            Field field = OWNERS.get(entity.getClass()).orElse(null);
            return field != null && field.get(entity) == owner;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false;
        }
    }
    private ExecutionAttackSpawnOwner() {}
}
