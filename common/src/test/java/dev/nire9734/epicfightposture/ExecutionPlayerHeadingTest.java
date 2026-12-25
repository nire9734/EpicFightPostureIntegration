package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionPlayerHeadingTest {
    @Test void serverRequiresConfirmedTaskAndActiveAction() {
        assertFalse(ExecutionPlayerHeading.retain(false, true, false, true));
        assertFalse(ExecutionPlayerHeading.retain(false, true, true, false));
        assertTrue(ExecutionPlayerHeading.retain(false, true, true, true));
    }

    @Test void exactCeClassNotAnArbitraryAddonClass() {
        assertTrue(ExecutionInputAuthority.isNativeExecutorClass(
                net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation.class));
        assertFalse(ExecutionInputAuthority.isNativeExecutorClass(Object.class));
        assertFalse(ExecutionInputAuthority.isNativeExecutorClass(null));
    }

    @Test void clientUsesExactExecutorClassAndReleasesAtEnd() {
        // The class gate is independent of an animation provider's registry namespace.
        assertTrue(ExecutionPlayerHeading.retain(true, true, false, true));
        assertFalse(ExecutionPlayerHeading.retain(true, false, false, true));
        assertFalse(ExecutionPlayerHeading.retain(false, false, true, true));
        assertFalse(ExecutionPlayerHeading.retain(true, true, false, false));
    }
}
