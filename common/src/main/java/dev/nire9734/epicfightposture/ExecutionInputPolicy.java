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
    public static boolean freshReply(long now,long received,boolean samePlayer,boolean sameTarget,boolean allowed){
        return samePlayer&&sameTarget&&allowed&&now>=received&&now-received<=16;
    }
}
