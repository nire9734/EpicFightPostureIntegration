package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Read-only track metadata. Track presence is not a semantic or playback certificate. */
public record ClipRequirements(State state, Set<String> tracks, double seconds, String detail) {
    public enum State { AVAILABLE, UNAVAILABLE, INVALID }
    public ClipRequirements {
        Objects.requireNonNull(state); tracks = Set.copyOf(tracks); Objects.requireNonNull(detail);
        if (state == State.AVAILABLE && (tracks.isEmpty() || !Double.isFinite(seconds) || seconds <= 0
                || tracks.stream().anyMatch(String::isBlank)))
            throw new IllegalArgumentException("invalid available track metadata");
    }
    public static ClipRequirements available(Set<String> tracks, double seconds) {
        return new ClipRequirements(State.AVAILABLE, tracks, seconds, "track names and clip duration only");
    }
    public static ClipRequirements unavailable(String reason) {
        return new ClipRequirements(State.UNAVAILABLE, Set.of(), 0, reason);
    }
    public static ClipRequirements invalid(String reason) {
        return new ClipRequirements(State.INVALID, Set.of(), 0, reason);
    }

    @FunctionalInterface
    public interface Reader { ClipRequirements read(AnimationAssetRegistry.Asset asset); }
}
