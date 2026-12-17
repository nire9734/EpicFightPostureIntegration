package dev.nire9734.epicfightposture;

/** EFPI ownership only; never modifies native playback or CE eligibility. */
public final class NeutralizeWatchdog {
    static final int MAX_NO_PROGRESS_TICKS = 200;
    static final int MAX_ABNORMAL_TICKS = 600;
    static final int NORMAL_PHASE_CHANGES = 4;
    private static final float ENDPOINT_EPSILON = 0.00001F;

    public record Sample(boolean active, boolean ended, String phase,
                         float elapsed, float duration, boolean repeating) {
        public static Sample inactive() { return new Sample(false, false, null, 0F, 0F, false); }
        public static Sample unknown() { return new Sample(true, false, null, Float.NaN, Float.NaN, false); }
    }

    enum Outcome { WAIT, ENDED, STALLED, REPEATING, PHASE_CHURN, UNOBSERVABLE }

    private String phase;
    private float duration, low, high, previous;
    private int direction;
    private int noProgress, abnormalTicks, phaseChanges;

    private Outcome abnormal(Outcome reason) {
        // Shared cumulative budget: alternating malformed, repeating and
        // churning samples cannot each acquire a fresh 600-tick allowance.
        return ++abnormalTicks >= MAX_ABNORMAL_TICKS ? reason : Outcome.WAIT;
    }

    Outcome tick(Sample sample) {
        if (sample == null) sample = Sample.unknown();
        if (!sample.active() || sample.ended()) return Outcome.ENDED;
        if (sample.phase() == null || !Float.isFinite(sample.elapsed())
                || !Float.isFinite(sample.duration()) || sample.duration() <= 0F) {
            return abnormal(Outcome.UNOBSERVABLE);
        }
        boolean changed = !sample.phase().equals(phase);
        float bound = changed ? sample.duration() : duration;
        // Pin the observed clip/link interval for its lifetime. Duration
        // extensions (even when elapsed remains inside) cannot renew progress.
        float tolerance = Math.min(ENDPOINT_EPSILON, bound * .125F);
        if ((!changed && Math.abs(sample.duration() - bound) > tolerance)
                || sample.elapsed() < -tolerance
                || (double) sample.elapsed() > (double) bound + tolerance) {
            return abnormal(Outcome.UNOBSERVABLE);
        }
        // Tolerance is for validating the interval only. Clamp outside
        // rounding noise, but preserve every representable in-range advance.
        float elapsed = Math.max(0F, Math.min(bound, sample.elapsed()));
        boolean jitter = false;
        if (changed) {
            if (phase != null && phaseChanges <= NORMAL_PHASE_CHANGES) phaseChanges++;
            phase = sample.phase();
            duration = bound;
            low = high = previous = elapsed;
            direction = 0;
            noProgress = 0;
        } else {
            int delta = Float.compare(elapsed, previous);
            boolean nearEndpoint = (elapsed <= tolerance && previous <= tolerance)
                    || (elapsed >= bound - tolerance && previous >= bound - tolerance);
            jitter = nearEndpoint && delta != 0 && direction != 0 && delta != direction;
            if (delta != 0) direction = delta;
            previous = elapsed;
            boolean advanced = elapsed > high || elapsed < low;
            low = Math.min(low, elapsed);
            high = Math.max(high, elapsed);
            if (advanced && !jitter) noProgress = 0;
            else if (++noProgress >= MAX_NO_PROGRESS_TICKS) return Outcome.STALLED;
        }
        if (sample.repeating()) return abnormal(Outcome.REPEATING);
        if (phaseChanges > NORMAL_PHASE_CHANGES) return abnormal(Outcome.PHASE_CHURN);
        if (jitter) return abnormal(Outcome.UNOBSERVABLE);
        return Outcome.WAIT;
    }
}
