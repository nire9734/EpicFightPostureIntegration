package dev.nire9734.epicfightposture;

/** The shared-button router never claims an unknown or merely looked-at target. */
public final class ExecutionInputPolicy {
    public enum Route { ORIGINAL, EXECUTION, ASSASSINATION, ACTIVE_EXECUTION }
    private ExecutionInputPolicy(){}
    public static Route decide(boolean sharedButton, boolean gameplay, boolean activeExecution,
                               boolean ready, boolean normal, boolean rearConfirmed) {
        if(!sharedButton||!gameplay)return Route.ORIGINAL;
        if(activeExecution)return Route.ACTIVE_EXECUTION;
        if(!ready)return Route.ORIGINAL;
        // CE native packet remains the authority on final normal/rear ordering.
        if(rearConfirmed)return Route.ASSASSINATION;
        return normal?Route.EXECUTION:Route.ORIGINAL;
    }
    // Both supported CE server handlers use this exact action-state disjunction.
    // Inaction can overlap a permitted basic attack or skill.
    public static boolean actionReady(boolean battleMode, boolean canUseSkill, boolean canBasicAttack){
        return battleMode&&(canUseSkill||canBasicAttack);
    }
    public static boolean pendingNormalValid(long now,long pressed,boolean samePlayer,boolean sameTarget,
                                              boolean sameWeapon,boolean normalStillValid){
        return samePlayer&&sameTarget&&sameWeapon&&normalStillValid&&now>=pressed&&now-pressed<=12;
    }
    public static boolean freshReply(long now,long received,boolean samePlayer,boolean sameTarget,boolean allowed){
        return samePlayer&&sameTarget&&allowed&&now>=received&&now-received<=16;
    }
}
