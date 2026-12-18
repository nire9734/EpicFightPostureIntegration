package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;

/** Exact invocation scope for the added EF parry repel call. All native calls
 * execute outside the error barrier and are never retried. No tick-based flags. */
public final class ParryRepelScope {
    private static final ThreadLocal<Frame> CURRENT = new ThreadLocal<>();

    private static final class Frame {
        final Object patch, defender, offender;
        boolean consumed;
        Frame(Object patch, Object defender, Object offender) {
            this.patch = patch;
            this.defender = defender;
            this.offender = offender;
        }
    }

    public static void run(Object patch, Object defender, Object offender, Runnable nativeRepel) {
        Frame parent = CURRENT.get();
        // Even an unowned nested repel must mask its parent's receipt.
        CURRENT.set(new Frame(patch, defender, offender));
        try {
            nativeRepel.run();
        } finally {
            if (parent == null) CURRENT.remove(); else CURRENT.set(parent);
        }
    }

    public static boolean suppressShort(Object patch, Object defender, Object offender,
                                        boolean shortStun, BooleanSupplier stillActive) {
        Frame frame = CURRENT.get();
        if (frame == null || frame.consumed || patch == null || !shortStun
                || frame.patch != patch || frame.defender != defender || frame.offender != offender) return false;
        frame.consumed = true;
        // A failed check must not suppress native stun. The caller invokes native once.
        boolean[] active = {false};
        HookGuard.run("parry repel revalidation", () -> active[0] = stillActive.getAsBoolean());
        return active[0];
    }

    private ParryRepelScope() {}
}
