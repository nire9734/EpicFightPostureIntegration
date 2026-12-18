package dev.nire9734.epicfightposture;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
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

    /** The wrapped native consumeForSkill call; invoked at most once per payment. */
    @FunctionalInterface public interface NativePayment {
        boolean pay(float amount);
    }

    /** The wrapped native setStamina call. */
    @FunctionalInterface public interface NativeStaminaSetter {
        void set(float value);
    }

    // Scoped to the one native guard payment. Nested calls restore their
    // parent context; canceled consumption never reaches the predicate.
    private static final ThreadLocal<Payment> PAYMENT = new ThreadLocal<>();
    private static final class Payment {
        final ServerPlayerPatch patch;
        final Skill skill;
        boolean staminaRejected;
        Payment(ServerPlayerPatch patch, Skill skill) { this.patch = patch; this.skill = skill; }
    }

    /** Records the native resource predicate result; never changes it. */
    public static boolean observePaymentPredicate(Skill.Resource.ResourcePredicate predicate,
            SkillContainer container, PlayerPatch<?> patch, boolean allowed) {
        Payment payment = PAYMENT.get();
        if (payment != null && payment.patch == patch && payment.skill == container.getSkill()
                && predicate == Skill.Resource.STAMINA.predicate && !allowed) {
            payment.staminaRejected = true;
        }
        return allowed;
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
        return attacker instanceof Player player && ExecutionRange.allowsExecution(player, defender)
                && pvp.replacesGuardCost(player, defender, isProjectile(source));
    }

    private static boolean isEffectiveImpactGuard(boolean advanced, Skill skill) {
        return advanced && skill instanceof ImpactGuardSkill;
    }

    public boolean payGuard(ServerPlayerPatch patch, Skill skill, Skill.Resource resource, float nativeCost,
                            NativePayment nativePayment, Entity attacker, DamageSource source, float impact, boolean advanced, boolean parried) {
        if (parried || resource != Skill.Resource.STAMINA) return nativePayment.pay(nativeCost);
        Player defender;
        float cost, before;
        try {
            defender = patch.getOriginal();
            if (replacesGuardCost(attacker, defender, source)) {
                cost = pvp.guardCost(defender, impact, isProjectile(source), isEffectiveImpactGuard(advanced, skill));
                before = patch.getStamina();
            } else {
                cost = Float.NaN;
                before = 0;
            }
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("PvP guard preparation", failure);
            cost = Float.NaN;
            before = 0;
            defender = null;
        }
        if (!Float.isFinite(cost) || cost < 0 || !Float.isFinite(before)) {
            return nativePayment.pay(nativeCost);
        }
        Payment parent = PAYMENT.get();
        Payment payment = new Payment(patch, skill);
        boolean paid;
        PAYMENT.set(payment);
        try {
            // Never retry the native consumer: it may already have spent a
            // resource before throwing, and invoking it twice is unsafe.
            paid = nativePayment.pay(cost);
        } finally {
            if (parent == null) PAYMENT.remove(); else PAYMENT.set(parent);
        }
        try {
            return pvp.afterGuardPayment(defender, before, paid, payment.staminaRejected);
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("PvP guard finalization", failure);
            return paid;
        }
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
        onParriedAndReportMobBreak(attacker, defender, source, damage);
    }

    /** PvP defers its break to tick; never report that pending state as a confirmed mob break. */
    public boolean onParriedAndReportMobBreak(LivingEntity attacker, LivingEntity defender, DamageSource source, float damage) {
        if (attacker instanceof Player player) {
            if (defender instanceof Player target && ExecutionRange.allowsExecution(player, target) && pvp.eligible(target)) {
                pvp.onParried(player, impactResolver.resolve(source, damage), isProjectile(source));
            }
            return false;
        }
        return mobs.onParriedAndReportBreak(attacker, isProjectile(source));
    }

    private void onGuarded(LivingEntity attacker, LivingEntity defender, DamageSource source, float impact, boolean impactGuard) {
        if (attacker instanceof Player player) {
            if (defender instanceof Player target && ExecutionRange.allowsExecution(player, target)) {
                pvp.onGuarded(player, target, impact, isProjectile(source), impactGuard);
            }
            return;
        }
        mobs.onGuarded(attacker, isProjectile(source));
    }

    public void applyNaturalStaminaChange(PlayerPatch<?> patch, float value, NativeStaminaSetter setter) {
        boolean blocked = false;
        try {
            blocked = value > patch.getStamina() && pvp.blocksRegeneration((Player) patch.getOriginal());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("PvP stamina regeneration", failure);
        }
        if (!blocked) setter.set(value);
    }
}
