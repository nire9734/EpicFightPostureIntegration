package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AutomaticPatchPreparationPolicyTest {
    @Test
    void preparationBeforeClientPolicyDoesNotRequireActivation() {
        assertTrue(PostureConfigPolicy.canPreparePatch(true, true, false));
        assertTrue(PostureConfigPolicy.canPreparePatch(true, false, true));
    }

    @Test
    void knownDenialsAndServerPolicyAreNeverBypassed() {
        assertFalse(PostureConfigPolicy.canPreparePatch(true, false, false));
    }

    @Test
    void localSafetyVetoesEvenPendingOrAllowedPolicy() {
        for (boolean pending : new boolean[]{false, true}) {
            for (boolean active : new boolean[]{false, true}) {
                assertFalse(PostureConfigPolicy.canPreparePatch(false, pending, active));
            }
        }
    }

    @Test
    void earlySafeEntityCanKeepItsPatchWhenPermissionArrives() {
        boolean prepared = PostureConfigPolicy.canPreparePatch(true, true, false);
        assertTrue(prepared);
        // Before settings, activation remains false; after settings, the existing
        // attachment can be used without constructing the entity again.
        boolean allowed = PostureConfigPolicy.allowsAutomatic(true, "cataclysm",
                java.util.Set.of(), java.util.Set.of());
        assertTrue(prepared && allowed);
        assertFalse(PostureConfigPolicy.allowsAutomatic(false, "cataclysm",
                java.util.Set.of(), java.util.Set.of()));
        assertFalse(PostureConfigPolicy.allowsAutomatic(true, "cataclysm",
                java.util.Set.of(), java.util.Set.of("cataclysm")));
    }
}
