package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import java.util.Map;

/**
 * Observes CE's own task registration and synchronous start calls without
 * taking ownership of its task map. No entity or task survives an invocation.
 * A normal return from a void playback call is not proof of actual playback.
 */
public final class ExecutionStartObservation {
    private static final ThreadLocal<Registration> REGISTRATION = new ThreadLocal<>();
    private static final ThreadLocal<Start> START = new ThreadLocal<>();
    // CE owns this map. Never copy its entries or keep it alive after CE releases it.
    private static volatile WeakReference<Map<?, ?>> nativeTasks = new WeakReference<>(null);

    /** The map is observed at CE's native putIfAbsent, even outside a confirmation frame. */
    public static boolean hasObservedTaskRegistry() {
        return nativeTasks.get() != null;
    }

    public static Object observedTask(Object key) {
        Map<?, ?> map = nativeTasks.get();
        return map == null ? null : map.get(key);
    }

    private static final class Registration {
        final Object task;
        final Registration parent;
        Map<?, ?> map;
        Object key;
        boolean claimed;
        Runnable confirmed;
        Runnable failed;

        Registration(Object task, Registration parent) { this.task = task; this.parent = parent; }
    }

    private static final class Start {
        final Object task;
        int playbackCalls;
        Start(Object task) { this.task = task; }
    }

    /** Wrap addTask, preserving its original return/exception and nesting. */
    public static void register(Object task, Runnable original) {
        Registration parent = REGISTRATION.get();
        Registration frame = new Registration(task, parent);
        REGISTRATION.set(frame);
        boolean normalReturn = false;
        try {
            original.run();
            normalReturn = true;
        } finally {
            if (parent == null) REGISTRATION.remove();
            else REGISTRATION.set(parent);
            // No diagnostic callback until the native invocation has ended
            // and the parent observation has been restored.
            if (normalReturn && frame.confirmed != null && frame.map.get(frame.key) == task) {
                frame.confirmed.run();
            } else if (frame.failed != null) {
                frame.failed.run();
            }
        }
    }

    /** Exact, newly adopted registration in the current thread, not a UUID lookup. */
    static boolean registeredHere(Object task, Object key) {
        for (Registration frame = REGISTRATION.get(); frame != null; frame = frame.parent) {
            if (frame.task == task && frame.map != null && java.util.Objects.equals(frame.key, key)
                    && frame.map.get(frame.key) == task) return true;
        }
        return false;
    }

    /** Observe the result of CE's original putIfAbsent, not a replacement. */
    public static void registered(Map<?, ?> map, Object key, Object value, Object previous) {
        // This is the actual native registry, not a copy maintained by EFPI.
        // Record it independently of whether the start observation was adopted.
        if (nativeTasks.get() != map) nativeTasks = new WeakReference<>(map);
        Registration frame = REGISTRATION.get();
        if (frame != null && frame.task == value && previous == null
                && map.get(key) == value && frame.map == null) {
            frame.map = map;
            frame.key = key;
        }
    }

    /** Wrap ExecutionTask.onStart, including direct/nested calls and exceptions. */
    public static void start(Object task, Runnable original, Runnable confirmed) {
        start(task, original, confirmed, () -> {});
    }

    public static void start(Object task, Runnable original, Runnable confirmed, Runnable failed) {
        start(task, original, confirmed, failed, () -> {});
    }

    public static void start(Object task, Runnable original, Runnable confirmed, Runnable failed,
            Runnable beforeAdoptedStart) {
        Registration registration = REGISTRATION.get();
        if (registration != null && registration.task == task && registration.failed == null) {
            registration.failed = failed;
        }
        boolean adopted = registration != null && registration.task == task
                && registration.map != null && !registration.claimed
                && registration.map.get(registration.key) == task;
        if (adopted) registration.claimed = true;
        Start parent = START.get();
        Start frame = new Start(task);
        START.set(frame);
        try {
            if (adopted) beforeAdoptedStart.run();
            original.run();
        } finally {
            if (parent == null) START.remove();
            else START.set(parent);
        }
        if (adopted && frame.playbackCalls == 2) {
            registration.confirmed = confirmed;
        }
    }

    /** Called immediately after each of the two native playback invocations. */
    public static void playbackReturned(Object task, int ordinal) {
        Start frame = START.get();
        if (frame == null || frame.task != task) return;
        if (frame.playbackCalls == ordinal && ordinal >= 0 && ordinal < 2) {
            frame.playbackCalls++;
        } else {
            // Unexpected order or repetition: fail closed for this invocation.
            frame.playbackCalls = -1;
        }
    }

    private ExecutionStartObservation() {}
}


