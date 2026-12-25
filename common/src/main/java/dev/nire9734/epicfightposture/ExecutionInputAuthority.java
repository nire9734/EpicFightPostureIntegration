package dev.nire9734.epicfightposture;

import net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** No new combat lease: reuse the confirmed CE task and actual non-ended playback. */
public final class ExecutionInputAuthority {
    private ExecutionInputAuthority(){}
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
            // The client has no authoritative task. Only the synchronized CE
            // executor clip and inaction qualify, not any arbitrary addon animation.
            return clip.registryName().getNamespace().equals("combat_evolution")
                    &&clip.get().getClass()==ExecutionAttackAnimation.class&&patch.getEntityState().inaction();
        }catch(RuntimeException|LinkageError failure){return false;}
    }
}
