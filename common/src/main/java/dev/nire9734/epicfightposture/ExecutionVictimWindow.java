package dev.nire9734.epicfightposture;

/** Bounded, one-way protection lifetime, independent of the Posture pool. */
final class ExecutionVictimWindow {
    private final long started;
    private final long deadline;
    private long tailStarted = -1L;
    private boolean ended;

    ExecutionVictimWindow(long started, int declaredTicks) {
        this.started = started;
        this.deadline = started + Math.max(1L, declaredTicks)
                + PostureTuning.MAX_POST_EXECUTION_ANIMATION_WAIT_TICKS;
    }

    boolean retain(long now, boolean validPair, boolean replacedTask,
            boolean activeTask, boolean matchingPlayback) {
        if (ended || !validPair || replacedTask || now < started || now >= deadline) {
            ended = true;
            return false;
        }
        if (activeTask && tailStarted < 0L) return true;
        if (tailStarted < 0L) tailStarted = now;
        if (!matchingPlayback || now - tailStarted >= PostureTuning.MAX_POST_EXECUTION_ANIMATION_WAIT_TICKS) {
            ended = true;
            return false;
        }
        return true;
    }
}
