package dev.nire9734.epicfightposture;

/** Pure one-shot state for the executor's own CE effect; never infers completion from a clip switch. */
final class ExecutionExecutorTailPolicy {
    private final long started;
    private final int initialDuration;
    private int lastDuration;
    private long lastTick;
    private boolean completed, released, invalid;
    ExecutionExecutorTailPolicy(long tick,int duration){
        started=lastTick=tick;initialDuration=lastDuration=duration;
        invalid=duration<=0;
    }
    void complete(){if(!invalid&&!released)completed=true;}
    boolean observe(long tick,int duration,boolean sameInstance,boolean sameAmplifier){
        if(released)return false;
        // A renewal, replacement, clock jump backwards or unowned effect is not ours to remove.
        if(!sameInstance||!sameAmplifier||duration<=0||tick<lastTick||duration>lastDuration
                ||tick-started>initialDuration+1L||duration>initialDuration-(tick-started)+1L){
            invalid=true;
        }
        lastDuration=duration;lastTick=tick;
        return completed&&!invalid;
    }
    void released(){released=true;}
    boolean isReleased(){return released;}
    boolean isCompleted(){return completed;}
    boolean invalid(){return invalid;}
}
