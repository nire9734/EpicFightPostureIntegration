package dev.nire9734.epicfightposture;

import java.util.List;

/** Pure, conservative admission rules. No mod-specific entity IDs. */
final class ExecutionRidePolicy {
    static boolean canCancelSpawn(boolean hasPassengers) { return !hasPassengers; }

    static boolean blockMount(boolean player, boolean forced, boolean sameLevel,
            boolean exactVehicle, boolean alreadyMounted, boolean protectedActor, boolean nativeOrigin) {
        return player && forced && sameLevel && exactVehicle && !alreadyMounted && protectedActor && nativeOrigin;
    }

    static boolean dismount(boolean player, boolean sameLevel, boolean directVictim,
            boolean admittedStart, boolean alive) {
        return player && sameLevel && directVictim && admittedStart && alive;
    }

    record Frame(String owner, String method, boolean vehicleConstructor, boolean actorHierarchy) {}

    /** Skip only the mount entrypoint and exact new vehicle constructor chain;
     * all other calls still have to satisfy the native tick provenance rule. */
    static boolean nativeMount(List<Frame> frames) {
        int i = 0;
        while (i < frames.size()) {
            Frame f = frames.get(i);
            boolean hook = f.owner().equals("dev.nire9734.epicfightposture.ExecutionIndependentActions")
                    || f.owner().equals("dev.nire9734.epicfightposture.ExecutionRideSafety");
            boolean entry = (f.owner().equals("net.minecraft.world.entity.Entity")
                    || f.owner().equals("net.minecraft.world.entity.LivingEntity")
                    || f.owner().equals("net.minecraft.world.entity.player.Player")
                    || f.owner().equals("net.minecraft.server.level.ServerPlayer"))
                    && (f.method().contains("efpi$independentMount") || f.method().equals("startRiding")
                        || f.method().equals("m_7998_") || f.method().equals("m_20329_"));
            if (!hook && !entry && !f.vehicleConstructor()) break;
            i++;
        }
        return ExecutionActionOrigin.ownTickAction(frames.subList(i, frames.size()).stream()
                .map(f -> new ExecutionActionOrigin.Frame(f.owner(), f.method(), f.actorHierarchy())).toList());
    }

    private ExecutionRidePolicy() {}
}
