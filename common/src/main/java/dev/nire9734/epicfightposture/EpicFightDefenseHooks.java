package dev.nire9734.epicfightposture;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.guard.ImpactGuardSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/**
 * Shared defense routing and stamina interception. Loader mixins only unpack
 * version-specific event arguments and write the corresponding penalty key.
 */
public final class EpicFightDefenseHooks {
    @FunctionalInterface public interface ImpactResolver {
        float resolve(DamageSource source, float damage);
    }

    private final PostureEngine<LivingEntity> mobs;
    private final PvpPostureEngine<Player> pvp;
    private final ImpactResolver impactResolver;

    public EpicFightDefenseHooks(PostureEngine<LivingEntity> mobs, PvpPostureEngine<Player> pvp,
                                ImpactResolver impactResolver) {
        this.mobs = mobs;
        this.pvp = pvp;
        this.impactResolver = impactResolver;
    }

    private static boolean isProjectile(DamageSource source) {
        return source != null && (source.is(DamageTypeTags.IS_PROJECTILE)
                || source.getDirectEntity() instanceof Projectile);
    }

    private boolean replacesGuardCost(Entity attacker, Player defender, DamageSource source) {
        return attacker instanceof Player player && pvp.replacesGuardCost(player, defender, isProjectile(source));
    }

    private static boolean isEffectiveImpactGuard(boolean advanced, Skill skill) {
        return advanced && skill instanceof ImpactGuardSkill;
    }

    public boolean payGuard(ServerPlayerPatch patch, Skill skill, Skill.Resource resource, float nativeCost,
                            Entity attacker, DamageSource source, float impact, boolean advanced, boolean parried) {
        Player defender = patch.getOriginal();
        if (parried || !replacesGuardCost(attacker, defender, source)) {
            return patch.consumeForSkill(skill, resource, nativeCost);
        }
        float cost = pvp.guardCost(defender, impact, isProjectile(source), isEffectiveImpactGuard(advanced, skill));
        float before = patch.getStamina();
        boolean paid = patch.consumeForSkill(skill, resource, cost);
        return pvp.afterGuardPayment(defender, before, paid, cost);
    }

    public void onGuardOutcome(Entity offender, Player defender, DamageSource source, float impact,
                               boolean advanced, Skill skill, boolean parried, boolean paidNormalGuard,
                               Runnable clearPenalty) {
        HookGuard.run("normal guard", () -> {
            if (!parried && replacesGuardCost(offender, defender, source)) clearPenalty.run();
            if (GuardPosturePolicy.shouldApply(paidNormalGuard, parried) && offender instanceof LivingEntity living) {
                onGuarded(living, defender, source, impact, isEffectiveImpactGuard(advanced, skill));
            }
        });
    }

    public void onParried(LivingEntity attacker, LivingEntity defender, DamageSource source, float damage) {
        if (attacker instanceof Player player) {
            if (defender instanceof Player && defender != attacker) {
                pvp.onParried(player, impactResolver.resolve(source, damage), isProjectile(source));
            }
            return;
        }
        mobs.onParried(attacker, isProjectile(source));
    }

    private void onGuarded(LivingEntity attacker, LivingEntity defender, DamageSource source, float impact, boolean impactGuard) {
        if (attacker instanceof Player player) {
            if (defender instanceof Player target && defender != attacker) {
                pvp.onGuarded(player, target, impact, isProjectile(source), impactGuard);
            }
            return;
        }
        mobs.onGuarded(attacker, isProjectile(source));
    }

    public void applyNaturalStaminaChange(PlayerPatch<?> patch, float value) {
        if (value <= patch.getStamina() || !pvp.blocksRegeneration((Player) patch.getOriginal())) {
            patch.setStamina(value);
        }
    }
}
