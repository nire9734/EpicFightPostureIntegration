package dev.nire9734.epicfightposture.client;

/** Render-thread sampling only; a trace never grants a render override. */
final class ClientPlaybackTraceWindow {
    private static final int INTERVAL = 5;
    private boolean sampled, drawPending;
    private int lastTick, lastFlags;

    boolean sample(int tick, int flags) {
        if (sampled && tick == lastTick && flags == lastFlags) return false;
        if (sampled && flags == lastFlags && tick > lastTick
                && (long) tick - lastTick < INTERVAL) return false;
        sampled = true;
        lastTick = tick;
        lastFlags = flags;
        drawPending = true;
        return true;
    }

    boolean takeDraw() {
        if (!drawPending) return false;
        drawPending = false;
        return true;
    }
}
