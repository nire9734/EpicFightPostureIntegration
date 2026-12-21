package dev.nire9734.epicfightposture.animation.registry;

/** Per explicit live comparison, never a per-tick or model-eligibility budget. */
final class TrialClipBudget {
    private int remainingClips=8;
    private long remainingKeys=200_000;
    boolean beginClip(){
        if(remainingClips<=0||remainingKeys<=0)return false;
        remainingClips--;return true;
    }
    /** Consume inspection work including failed/partial clips. Saturate on excess. */
    boolean consumeKeys(long keys){
        if(keys<0||keys>remainingKeys){remainingKeys=0;return false;}
        remainingKeys-=keys;return true;
    }
}
