package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.DoubleSupplier;

/**
 * Observes only the native actuallyHurt HP write. Frames are invocation-local;
 * no game object or DamageSource is retained in a thread-local after return.
 */
public final class ForgeDamageObservation {
    public record Loss(float before, float max, float amount) {}

    private static final ThreadLocal<Write> WRITE = new ThreadLocal<>();
    private static final ThreadLocal<Hurt> HURT = new ThreadLocal<>();

    private static final ThreadLocal<Setter> SETTER = new ThreadLocal<>();
    private static final ThreadLocal<Storage> STORAGE = new ThreadLocal<>();
    private static final ThreadLocal<Commit> COMMIT = new ThreadLocal<>();

    private static final class Write {
        final Object target;
        final Object source;
        final boolean standard;
        int setters, storageCalls, commits;
        boolean ambiguous;
        Loss loss;
        Write(Object target, Object source, boolean standard) {
            this.target = target;
            this.source = source;
            this.standard = standard;
        }
    }

    private record Setter(Write write, Setter parent) {}
    private static final class Storage {
        final Write write;
        final Object data, accessor;
        final DoubleSupplier max;
        boolean claimed;
        Storage(Write write, Object data, Object accessor, DoubleSupplier max) {
            this.write = write;
            this.data = data;
            this.accessor = accessor;
            this.max = max;
        }
    }
    private record Commit(Storage storage) {}

    private static final class Hurt {
        final Object target;
        final Hurt parent;
        final List<Runnable> publication = new ArrayList<>();
        Hurt(Object target, Hurt parent) { this.target = target; this.parent = parent; }
    }

    /**
     * Native hurt includes the death and totem checks. A write can be measured
     * inside it, but publish its immutable result only after normal return.
     * Independent nested hurt invocations have separate publication lists.
     */
    public static boolean hurt(Object target, BooleanSupplier nativeHurt) {
        Hurt parent = HURT.get();
        Hurt frame = new Hurt(target, parent);
        HURT.set(frame);
        boolean result;
        try {
            result = nativeHurt.getAsBoolean();
        } finally {
            if (parent == null) HURT.remove();
            else HURT.set(parent);
        }
        for (Runnable publish : frame.publication) publish.run();
        return result;
    }

    /** No posture effects while any native hurt or observed write is active. */
    public static boolean inNativeDamage() {
        return HURT.get() != null || WRITE.get() != null;
    }

    /** The original LOWEST event is safe for previous completed hits only. */
    public static boolean canFlushPrevious(Object target) {
        Hurt frame = HURT.get();
        return frame != null && frame.parent == null && frame.target == target && WRITE.get() == null;
    }

    /** Direct actuallyHurt invocations without hurt are deferred by the caller. */
    public static void publishAfterHurt(Object target, Runnable publication) {
        for (Hurt frame = HURT.get(); frame != null; frame = frame.parent) {
            if (frame.target == target) {
                frame.publication.add(publication);
                return;
            }
        }
        publication.run();
    }

    /** Cheap bypass for ordinary tracked data updates outside a damage write. */
    public static boolean observingHealthWrite() { return WRITE.get() != null; }

    /** Bound to the single actuallyHurt callsite and its captured DamageSource. */
    public static Loss measure(Object target, Object source, boolean standard, Runnable nativeWrite) {
        Write parent = WRITE.get();
        Write frame = new Write(target, source, standard);
        WRITE.set(frame);
        try {
            nativeWrite.run();
        } finally {
            restore(WRITE, parent);
        }
        return !frame.ambiguous && frame.setters == 1 && frame.storageCalls == 1
                && frame.commits == 1 ? frame.loss : null;
    }

    /** A nested direct heal gets an empty setter frame, not its parent's damage scope. */
    public static void standardSetter(Object target, Runnable original) {
        Write write = WRITE.get();
        Setter parent = SETTER.get();
        if (write != null && write.standard && write.target == target) {
            for (Setter cursor = parent; cursor != null; cursor = cursor.parent()) {
                if (cursor.write() == write) { write = null; break; }
            }
        } else write = null;
        if (write != null) write.setters++;
        SETTER.set(new Setter(write, parent));
        try { original.run(); } finally { restore(SETTER, parent); }
    }

    /** Only the actual vanilla setHealth -> HEALTH data set callsite arms a commit. */
    public static void standardStorage(Object target, Object data, Object accessor,
                                       DoubleSupplier max, Runnable original) {
        Setter setter = SETTER.get();
        Write write = setter == null ? null : setter.write();
        if (write != null && (write.target != target || WRITE.get() != write)) write = null;
        if (write != null) write.storageCalls++;
        Storage parent = STORAGE.get();
        STORAGE.set(new Storage(write, data, accessor, max));
        try { original.run(); } finally { restore(STORAGE, parent); }
    }

    /** The three-argument SynchedEntityData.set is the notification-owning invocation. */
    public static void dataSet(Object data, Object accessor, Runnable original) {
        Storage storage = STORAGE.get();
        if (storage == null || storage.write == null || storage.claimed
                || storage.data != data || storage.accessor != accessor) {
            storage = null;
        } else storage.claimed = true;
        Commit parent = COMMIT.get();
        COMMIT.set(new Commit(storage));
        try { original.run(); } finally { restore(COMMIT, parent); }
    }

    /** Observe the actual DataItem.setValue call before SynchedEntityData notifies its entity. */
    public static void dataItemWrite(Object accessor, Supplier<?> value, Runnable original) {
        Commit frame = COMMIT.get();
        Storage storage = frame == null ? null : frame.storage();
        if (storage == null || WRITE.get() != storage.write) {
            original.run();
            return;
        }
        Write write = storage.write;
        if (storage.accessor != accessor) {
            write.ambiguous = true;
            original.run();
            return;
        }
        write.commits++;
        Float before = read(value);
        float max = readMax(storage.max);
        original.run();
        Float after = read(value);
        if (before == null || after == null || !Float.isFinite(max) || max <= 0F) {
            write.ambiguous = true;
            return;
        }
        if (before > 0F && after > 0F && after < before) {
            write.loss = new Loss(before, max, before - after);
        }
        // No-op, heal, and lethal writes cannot create posture damage.
    }

    private static Float read(Supplier<?> value) {
        try {
            Object v = value.get();
            return v instanceof Float f && Float.isFinite(f) ? f : null;
        } catch (VirtualMachineError fatal) { throw fatal; }
        catch (Throwable ignored) { return null; }
    }

    private static float readMax(DoubleSupplier value) {
        try { return (float) value.getAsDouble(); }
        catch (VirtualMachineError fatal) { throw fatal; }
        catch (Throwable ignored) { return Float.NaN; }
    }

    private static <T> void restore(ThreadLocal<T> local, T parent) {
        if (parent == null) local.remove(); else local.set(parent);
    }

    private ForgeDamageObservation() {}
}
