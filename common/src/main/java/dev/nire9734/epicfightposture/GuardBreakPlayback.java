package dev.nire9734.epicfightposture;

/** Read-only animation-player epoch and exact playback evidence for combat control. */
public interface GuardBreakPlayback {
    long efpi$playbackEpoch();

    record Sample(Object player, long epoch, Object realClip, boolean link,
                  boolean active, float elapsed, float duration, boolean repeating) {
        public static Sample inactive() {
            return new Sample(null, 0, null, false, false, 0F, 0F, false);
        }
    }
}
