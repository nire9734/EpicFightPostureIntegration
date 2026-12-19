package dev.nire9734.epicfightposture;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionActionOriginTest {
    private static ExecutionActionOrigin.Frame f(String owner, String method, boolean mob) {
        return new ExecutionActionOrigin.Frame(owner, method, mob);
    }
    private static final ExecutionActionOrigin.Frame SET = f("net.minecraft.world.entity.Entity", "m_20256_", true);
    private static final ExecutionActionOrigin.Frame CUSTOM = f("example.CustomBoss", "jump", true);
    private static final ExecutionActionOrigin.Frame TICK = f("net.minecraft.world.entity.LivingEntity", "tick", true);
    private static final ExecutionActionOrigin.Frame DISPATCH = f("net.minecraft.server.level.ServerLevel", "m_8647_", false);

    @Test void directCustomTickAccepted() {
        assertTrue(ExecutionActionOrigin.ownTickAction(List.of(SET, CUSTOM, TICK, DISPATCH)));
    }
    @Test void vanillaTravelAndExternalAttackerRejected() {
        assertFalse(ExecutionActionOrigin.ownTickAction(List.of(SET,
                f("net.minecraft.world.entity.LivingEntity", "travel", true), CUSTOM, TICK, DISPATCH)));
        assertFalse(ExecutionActionOrigin.ownTickAction(List.of(SET,
                f("example.OtherMob", "attack", false), TICK, DISPATCH)));
    }
    @Test void animationAndOtherCallbackRejectedEvenIfCallingEntityMethod() {
        assertFalse(ExecutionActionOrigin.ownTickAction(List.of(SET, CUSTOM,
                f("yesman.epicfight.api.animation.Animation", "tick", false), TICK, DISPATCH)));
        assertFalse(ExecutionActionOrigin.ownTickAction(List.of(SET, CUSTOM,
                f("example.EventBus", "dispatch", false), TICK, DISPATCH)));
        assertFalse(ExecutionActionOrigin.ownTickAction(List.of(SET, CUSTOM, TICK)));
    }
    @Test void directClientParticleFromCustomEntityAccepted() {
        assertTrue(ExecutionActionOrigin.ownTickAction(List.of(
                f("net.minecraft.client.multiplayer.ClientLevel", "m_7106_", false),
                CUSTOM, TICK, f("net.minecraft.client.multiplayer.ClientLevel", "m_104639_", false))));
    }
}
