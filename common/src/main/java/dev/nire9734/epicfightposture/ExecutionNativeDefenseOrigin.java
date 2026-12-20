package dev.nire9734.epicfightposture;

import java.util.List;

/** Conservative proof of a direct victim hurt call from the observed Player hurt bridge. */
final class ExecutionNativeDefenseOrigin {
    record Frame(String owner, String method) {}
    private static final String TRACKER = "dev.nire9734.epicfightposture.ExecutionDamageTracker";
    private static final String PLAYER = "net.minecraft.world.entity.player.Player";

    static boolean direct(List<Frame> frames, String targetClass, String adapterClass, String handlerMarker) {
        boolean handler = false, hurt = false, bridge = false;
        for (Frame f : frames) {
            String owner = f.owner(), method = f.method();
            if (!handler) {
                if (owner.equals(ExecutionNativeDefenseAdapter.class.getName())
                        || owner.equals(ExecutionNativeDefenseDecision.class.getName())
                        || owner.equals(adapterClass)) continue;
                if (!owner.equals(targetClass) || !method.contains(handlerMarker)) return false;
                handler = true;
                continue;
            }
            if (!hurt) {
                if (!owner.equals(targetClass) || !(method.equals("hurt") || method.equals("m_6469_"))) return false;
                hurt = true;
                continue;
            }
            if (owner.equals(TRACKER) && method.equals("nativeHurt")) return bridge;
            if (owner.equals(PLAYER) && (method.contains("mixinextras$")
                    || method.contains("efpi$observeExecutionHurt"))) {
                bridge = true;
                continue;
            }
            if (owner.startsWith("com.llamalad7.mixinextras.injector.wrapoperation.")
                    && method.equals("call")) continue;
            // A second hurt, actor, custom callback or unknown transformed bridge fails closed.
            return false;
        }
        return false;
    }

    private ExecutionNativeDefenseOrigin() {}
}
