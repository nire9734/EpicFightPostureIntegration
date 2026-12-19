package dev.nire9734.epicfightposture;

/** Distance ordering for the debug command's server-side Mob raycast. */
final class PostureCommandRayPolicy {
    static final double RANGE = 32.0D;

    // Squared distances: a wall wins ties, a hit at exactly 32 blocks is valid.
    static boolean isCloserVisibleHit(double distance, double wallDistance, double nearestDistance) {
        return distance >= 0.0D && distance <= RANGE * RANGE
                && distance < wallDistance && distance < nearestDistance;
    }

    private PostureCommandRayPolicy() {}
}
