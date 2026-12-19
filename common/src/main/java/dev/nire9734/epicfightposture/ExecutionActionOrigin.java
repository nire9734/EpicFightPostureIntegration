package dev.nire9734.epicfightposture;

import java.util.List;

/** Conservative call-origin proof. Unknown frames fail open, not a global velocity lock. */
final class ExecutionActionOrigin {
    record Frame(String owner, String method, boolean entityHierarchy) {}

    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String SERVER_LEVEL = "net.minecraft.server.level.ServerLevel";
    private static final String CLIENT_LEVEL = "net.minecraft.client.multiplayer.ClientLevel";
    private static final String LEVEL = "net.minecraft.world.level.Level";

    static boolean ownTickAction(List<Frame> frames) {
        boolean origin = false;
        for (Frame f : frames) {
            if (!origin) {
                if (dedicatedHook(f)) continue;
                if (!f.entityHierarchy() || f.owner().startsWith("net.minecraft.")
                        || f.owner().startsWith("java.") || f.owner().startsWith("yesman.epicfight.")
                        || f.owner().startsWith("net.shelmarow.combat_evolution.")
                        || f.owner().startsWith("dev.nire9734.epicfightposture.")) return false;
                origin = true;
            } else {
                // A callback through EF, CE, another mod, a goal, or an event bus
                // is not proof of an action from the entity's own ordinary tick.
                if (dispatch(f)) return true;
                if (!f.entityHierarchy()) return false;
            }
        }
        return false;
    }

    private static boolean dedicatedHook(Frame f) {
        String owner = f.owner(), name = f.method();
        if (owner.equals("dev.nire9734.epicfightposture.ExecutionIndependentActions")) return true;
        if (owner.equals(ENTITY)) {
            return name.contains("efpi$independent") || switch (name) {
                case "setDeltaMovement", "m_20256_", "m_20334_", "addDeltaMovement",
                        "m_246865_", "push", "m_5997_", "m_339673_" -> true;
                default -> false;
            };
        }
        if (owner.equals(SERVER_LEVEL) || owner.equals(CLIENT_LEVEL) || owner.equals(LEVEL)) {
            return name.contains("efpi$independent") || switch (name) {
                case "addParticle", "m_7106_", "m_7107_", "addAlwaysVisibleParticle",
                        "m_6493_", "m_6485_", "sendParticles", "m_8767_", "m_8624_",
                        "addFreshEntity", "m_7967_" -> true;
                default -> false;
            };
        }
        return false;
    }

    private static boolean dispatch(Frame f) {
        return (f.owner().equals(SERVER_LEVEL) || f.owner().equals(CLIENT_LEVEL))
                && switch (f.method()) {
                    case "tickNonPassenger", "m_8647_", "m_104639_" -> true;
                    default -> false;
                };
    }

    private ExecutionActionOrigin() {}
}
