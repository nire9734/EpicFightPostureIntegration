package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;

/**
 * One-way combat lease; PostureEngine remains the only watchdog owner.
 * The absolute ceiling reuses the existing abnormal-playback budget.
 * Exact player/clip identity and epoch distinguish even same-name restarts.
 */
final class GuardBreakControlWindow {
    private final long started;
    private WeakReference<Object> player, realClip;
    private long epoch;
    private float elapsed;
    private boolean link, ended;

    GuardBreakControlWindow(long started) { this.started = started; }

    boolean withinLifetime(long now, boolean owned) {
        if (!withinLifetimeReadOnly(now, owned)) ended = true;
        return !ended;
    }

    private boolean withinLifetimeReadOnly(long now, boolean owned) {
        return !ended && owned && now >= started
                && now - started < NeutralizeWatchdog.MAX_ABNORMAL_TICKS;
    }

    /** Arbitration may inspect the existing grant without refreshing or ending it. */
    boolean canRetain(long now, boolean owned, GuardBreakPlayback.Sample sample) {
        if (!withinLifetimeReadOnly(now, owned) || sample == null || !sample.active()
                || sample.player() == null || sample.realClip() == null
                || sample.repeating() || !Float.isFinite(sample.elapsed())
                || !Float.isFinite(sample.duration()) || sample.duration() <= 0F) return false;
        if (player == null) return true;
        boolean sameIdentity = player.get() == sample.player() && realClip.get() == sample.realClip();
        // The link-to-real promotion is the only permitted epoch change.
        boolean forwardLink = link && !sample.link() && sample.epoch() == epoch + 1L;
        boolean samePlayback = link == sample.link() && sample.epoch() == epoch
                && sample.elapsed() + 0.00001F >= elapsed;
        return sameIdentity && (forwardLink || samePlayback);
    }

    boolean retain(long now, boolean owned, GuardBreakPlayback.Sample sample) {
        if (!canRetain(now, owned, sample)) {
            ended = true;
            return false;
        }
        if (player == null) {
            player = new WeakReference<>(sample.player());
            realClip = new WeakReference<>(sample.realClip());
        }
        epoch = sample.epoch();
        link = sample.link();
        elapsed = sample.elapsed();
        return true;
    }
}
