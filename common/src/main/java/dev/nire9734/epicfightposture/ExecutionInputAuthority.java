package dev.nire9734.epicfightposture;

import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** No new combat lease: reuse the confirmed CE task and actual non-ended playback. */
public final class ExecutionInputAuthority {
    private ExecutionInputAuthority(){}
    /**
     * Exact CE class, regardless of which addon registers the asset.
     * Subclasses can have independent rotation or action semantics.
     */
    public static boolean isNativeExecutorAnimation(Object animation){
        return animation!=null&&isNativeExecutorClass(animation.getClass());
    }

    static boolean isNativeExecutorClass(Class<?> animationClass){
        return animationClass==ExecutionAttackAnimation.class;
    }

    public static boolean active(PlayerPatch<?> patch){
        if(patch==null)return false;
        try{
            var actor=patch.getOriginal();
            if(actor==null||!actor.isAlive()||actor.isRemoved())return false;
            var player=patch.getAnimator().getPlayerFor(null);
            if(player==null||player.isEnd())return false;
            var clip=player.getRealAnimation();
            if(clip==null||clip.isEmpty()||clip.registryName()==null)return false;
            if(!actor.level().isClientSide())
                return ExecutionTaskState.confirmedExecutorClip(actor,clip.registryName().toString());
            // The client has no authoritative task. Only the synchronized
            // exact CE executor class and inaction qualify; an addon namespace
            // alone neither grants nor excludes authority.
            return isNativeExecutorAnimation(clip.get())&&patch.getEntityState().inaction();
        }catch(RuntimeException|LinkageError failure){return false;}
    }
}
