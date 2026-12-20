package dev.nire9734.epicfightposture.neoforge.compat;

import dev.nire9734.epicfightposture.PatchInitialization;
import net.minecraft.world.level.Level;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.Faction;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
/** Minimal spider bridge: leave ordinary Mob AI/renderer unmodified. */
public final class NeoForgeLightweightSpiderPatch<T extends LivingEntity> extends LivingEntityPatch<T>
        implements CustomExecuteEntity, NeoForgeOwnedPatch {
    public NeoForgeLightweightSpiderPatch(T mob) { super(mob); }
    private final PatchInitialization efpiInitialization = new PatchInitialization();
    private NeoForgeRigContract.Proof efpiRigProof;
    @Override public PatchInitialization initialization() { return efpiInitialization; }
    @Override public NeoForgeRigContract.Proof rigProof() { return efpiRigProof; }

    @Override public void onConstructed(T entity) {
        efpiInitialization.construct(() -> {
            long before = NeoForgeAutoCompatibility.rigGeneration(entity.getType());
            super.onConstructed(entity);
            if (before != NeoForgeAutoCompatibility.rigGeneration(entity.getType()))
                throw new IllegalStateException("EFPI rig changed during construction");
            efpiRigProof = new NeoForgeRigContract.Proof(getArmature());
        });
    }

    @Override public void onJoinWorld(T entity, Level level, boolean worldgenSpawn) {
        efpiInitialization.join(() -> super.onJoinWorld(entity, level, worldgenSpawn));
    }

    @Override protected void initAnimator(Animator animator) {
        super.initAnimator(animator);
        animator.addLivingAnimation(LivingMotions.IDLE, Animations.SPIDER_IDLE);
        animator.addLivingAnimation(LivingMotions.DEATH, Animations.SPIDER_DEATH);
    }
    @Override public void updateMotion(boolean considerInaction) {
        currentLivingMotion = original.getHealth() <= 0 ? LivingMotions.DEATH : LivingMotions.IDLE;
        currentCompositeMotion = currentLivingMotion;
    }
    @Override public boolean applyStun(StunType type, float time) {
        return type == StunType.NEUTRALIZE && NeoForgeAutoCompatibility.canUsePatch(this)
                && super.applyStun(type, time);
    }
    @Override public AssetAccessor<? extends StaticAnimation> getHitAnimation(StunType type) {
        return type == StunType.NEUTRALIZE && NeoForgeAutoCompatibility.canUsePatch(this)
                ? Animations.SPIDER_NEUTRALIZED : null;
    }
    @Override public boolean overrideRender() {
        boolean allowed = NeoForgeAutoCompatibility.canUsePatch(this)
                && NeoForgeHumanoidRenderGate.shouldOverride(original);
        return dev.nire9734.epicfightposture.client.ClientSpecialPlaybackDiagnostics.gate(original, allowed);
    }
    @Override public Faction getFaction() { return Factions.NEUTRAL; }

    @Override public boolean canBeExecuted(LivingEntityPatch<?> executorPatch) {
        return executionCompatible();
    }
    @Override public boolean canUseCustomType(LivingEntityPatch<?> executorPatch,
                                               ExecutionTypeManager.Type originalType) {
        return originalType != null && executionCompatible();
    }
    @Override public ExecutionTypeManager.Type getExecutionType(LivingEntityPatch<?> executorPatch,
                                                                  ExecutionTypeManager.Type originalType) {
        return executionCompatible()
                ? NeoForgeSpiderExecutionSupport.replaceVictimAnimation(this, originalType)
                : originalType;
    }
    @Override public boolean canBeAssassinate(LivingEntityPatch<?> executorPatch,
                                               LivingEntityPatch<?> targetPatch) {
        return false;
    }

    private boolean executionCompatible() {
        return original != null && NeoForgeAutoCompatibility.canUsePatch(this)
                && NeoForgeSpiderExecutionSupport.isCompatible(this);
    }
}

