package dev.nire9734.epicfightposture;

/** The dynamic extent of a native goal-selector call, not an animation tick. */
final class ExecutionNativeAiScope<T> {
    private final ThreadLocal<T> owner = new ThreadLocal<>();

    T owner() { return owner.get(); }

    void run(T current, Runnable nativeCall) {
        T previous = owner.get();
        if (current == null) owner.remove();
        else owner.set(current);
        try {
            nativeCall.run();
        } finally {
            if (previous == null) owner.remove();
            else owner.set(previous);
        }
    }
}
