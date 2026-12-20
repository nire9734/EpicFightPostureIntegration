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
        if (ended || !owned || now < started
                || now - started >= NeutralizeWatchdog.MAX_ABNORMAL_TICKS) ended = true;
        return !ended;
    }

    boolean retain(long now, boolean owned, GuardBreakPlayback.Sample sample) {
        if (!withinLifetime(now, owned)) return false;
        if (sample == null || !sample.active() || sample.player() == null || sample.realClip() == null
                || sample.repeating() || !Float.isFinite(sample.elapsed())
                || !Float.isFinite(sample.duration()) || sample.duration() <= 0F) {
            ended = true;
            return false;
        }
        if (player != null) {
            boolean sameIdentity = player.get() == sample.player() && realClip.get() == sample.realClip();
            // ServerAnimator promotes its link to the same real clip through
            // one setPlayAnimation invocation. Any other epoch change ends ownership.
            boolean forwardLink = link && !sample.link() && sample.epoch() == epoch + 1L;
            boolean samePlayback = link == sample.link() && sample.epoch() == epoch
                    && sample.elapsed() + 0.00001F >= elapsed;
            if (!sameIdentity || (!forwardLink && !samePlayback)) {
                ended = true;
                return false;
            }
        } else {
            player = new WeakReference<>(sample.player());
            realClip = new WeakReference<>(sample.realClip());
        }
        epoch = sample.epoch();
        link = sample.link();
        elapsed = sample.elapsed();
        return true;
    }
}
