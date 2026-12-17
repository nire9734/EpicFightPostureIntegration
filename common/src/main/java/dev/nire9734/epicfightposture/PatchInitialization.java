package dev.nire9734.epicfightposture;

/** Per-instance proof of completion, independent of Epic Fight's early initialized flag. */
public final class PatchInitialization {
    public enum State { NEW, CONSTRUCTING, CONSTRUCTED, JOINING, READY, FAILED }
    private State state = State.NEW;
    public State state() { return state; }
    public boolean ready() { return state == State.READY; }
    public boolean failed() { return state == State.FAILED; }

    public void construct(Runnable original) {
        if (state != State.NEW) return;
        state = State.CONSTRUCTING;
        try {
            original.run();
            state = State.CONSTRUCTED;
        } finally {
            if (state == State.CONSTRUCTING) state = State.FAILED;
        }
    }

    public void join(Runnable original) {
        // Native repeat join on an already initialized entity is preserved.
        if (state != State.CONSTRUCTED && state != State.READY) return;
        state = State.JOINING;
        try {
            original.run();
            state = State.READY;
        } finally {
            if (state == State.JOINING) state = State.FAILED;
        }
    }
}
