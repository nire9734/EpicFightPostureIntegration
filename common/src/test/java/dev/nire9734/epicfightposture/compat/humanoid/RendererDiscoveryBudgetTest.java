package dev.nire9734.epicfightposture.compat.humanoid;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class RendererDiscoveryBudgetTest {
    @Test void allocationRequiresRemainingFrameAndBudget() {
        RendererDiscoveryUpload.requireCategoryBudget(5, 10, 10);
        assertThrows(IllegalArgumentException.class, () -> RendererDiscoveryUpload.requireCategoryBudget(8192, 4, 24000));
        assertThrows(IllegalArgumentException.class, () -> RendererDiscoveryUpload.requireCategoryBudget(5, 10, 9));
    }
    @Test void cumulativeWireBudgetIncludesAllCategories() {
        int remaining = RendererDiscoveryUpload.consumeIdBudget(24000, 12000);
        assertEquals(0, RendererDiscoveryUpload.consumeIdBudget(remaining, 12000));
        assertThrows(IllegalArgumentException.class, () -> RendererDiscoveryUpload.consumeIdBudget(remaining, 12001));
    }
    @Test void splitterCannotEmitOversizedSingleId() {
        assertThrows(IllegalArgumentException.class, () -> RendererDiscoveryUpload.split(Set.of("x".repeat(24000)),
                Set.of(), Set.of(), Set.of(), x -> x, 24000));
    }
}
