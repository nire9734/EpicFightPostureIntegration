package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutionRangePolicyTest {
    private static final double EPS = 1.0E-9;

    /** Epic Fight ColliderPreset values: half size (x, y, z), then center (x, y, z). */
    private static double reach(double hx, double hy, double hz, double cx, double cy, double cz) {
        return ExecutionRangePolicy.colliderReach(cx, cy, cz, hx, hy, hz);
    }

    private static final double SWORD = reach(0.4, 0.4, 0.7, 0, 0, -0.35);
    private static final double DAGGER = reach(0.4, 0.4, 0.6, 0, 0, -0.1);
    private static final double LONGSWORD = reach(0.4, 0.4, 0.8, 0, 0, -0.75);
    private static final double TACHI = reach(0.4, 0.4, 0.95, 0, 0, -0.95);
    private static final double SPEAR = reach(0.6, 0.6, 1.0, 0, 0, -1.0);
    private static final double GREATSWORD = reach(0.5, 0.8, 1.0, 0, 0, -1.0);
    private static final double FIST = reach(0.4, 0.4, 0.4, 0, 0, 0);

    @Test
    void surfaceRangeIsIndependentOfWidth() {
        for (double width : new double[]{0.4, 0.6, 1.4, 4.0, 8.0, 20.0}) {
            double half = width / 2.0;
            double reach = ExecutionRangePolicy.surfaceRange(2.5);
            double x = half + reach;
            assertEquals(reach * reach, ExecutionRangePolicy.surfaceDistanceSquared(
                    x, 0, 0, -half, 0, -half, half, 3, half), EPS);
            assertEquals(x, ExecutionRangePolicy.equivalentCenterRange(x, reach, reach), EPS);
            assertFalse(ExecutionRangePolicy.rearDistanceAllowed(
                    ExecutionRangePolicy.surfaceDistanceSquared(x + 0.01, 0, 0,
                            -half, 0, -half, half, 3, half), reach));
        }
    }

    @Test
    void surfaceDistanceHandlesCornersHeightAndInside() {
        assertEquals(2.0, ExecutionRangePolicy.surfaceDistanceSquared(
                2, 1, 2, -1, 0, -1, 1, 2, 1), EPS);
        assertEquals(4.0, ExecutionRangePolicy.surfaceDistanceSquared(
                0, 4, 0, -1, 0, -1, 1, 2, 1), EPS);
        assertEquals(0.0, ExecutionRangePolicy.surfaceDistanceSquared(
                0, 1, 0, -1, 0, -1, 1, 2, 1), EPS);
        assertEquals(3.7, ExecutionRangePolicy.surfaceRange(4.0), EPS);
        assertEquals(1.825, ExecutionRangePolicy.surfaceRange(2.125), EPS);
        assertEquals(2.95, ExecutionRangePolicy.surfaceRange(3.25), EPS);
    }

    @Test
    void malformedAabbCannotPassSurfaceDistance() {
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(ExecutionRangePolicy.surfaceDistanceSquared(
                0, 0, 0, Double.NEGATIVE_INFINITY, 0, -1, Double.POSITIVE_INFINITY, 2, 1), 3.7));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(ExecutionRangePolicy.surfaceDistanceSquared(
                0, 0, 0, 1, 0, -1, -1, 2, 1), 3.7));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(ExecutionRangePolicy.surfaceDistanceSquared(
                Double.NaN, 0, 0, -1, 0, -1, 1, 2, 1), 3.7));
        assertEquals(-1.0, ExecutionRangePolicy.equivalentCenterRange(2, Double.NaN, 3.7), EPS);
    }

    @Test
    void genericExecutionTravelIsBoundedInThreeDimensions() {
        assertEquals(8.0, ExecutionRangePolicy.MAX_GENERIC_EXECUTION_TRAVEL, EPS);
        assertTrue(ExecutionRangePolicy.genericExecutionTravelAllowed(8, 0, 0));
        assertTrue(ExecutionRangePolicy.genericExecutionTravelAllowed(3, 4, 0));
        assertTrue(ExecutionRangePolicy.genericExecutionTravelAllowed(0, 0, 0));
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(8.0001, 0, 0));
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(8, 0.1, 0));
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(6, 0, 6));
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(Double.NaN, 0, 0));
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(Double.POSITIVE_INFINITY, 0, 0));
        // Audit counterexample: a width-10 target, approached from behind.
        double destination = ExecutionRangePolicy.longitudinalOffset(1.35, 10);
        assertEquals(11.15, destination + 5.1, EPS);
        assertFalse(ExecutionRangePolicy.genericExecutionTravelAllowed(destination + 5.1, 0, 0));
        // A same-side placement can remain valid even on a large target.
        assertTrue(ExecutionRangePolicy.genericExecutionTravelAllowed(destination - 5.1, 0, 0));
    }

    @Test
    void placementPreservesLongitudinalSignAndStandardWidth() {
        assertEquals(1.35, ExecutionRangePolicy.longitudinalOffset(1.35, 0.6), EPS);
        assertEquals(1.25, ExecutionRangePolicy.longitudinalOffset(1.35, 0.4), EPS);
        assertEquals(1.75, ExecutionRangePolicy.longitudinalOffset(1.35, 1.4), EPS);
        assertEquals(-1.05, ExecutionRangePolicy.longitudinalOffset(-0.65, 1.4), EPS);
        assertEquals(3.05, ExecutionRangePolicy.longitudinalOffset(1.35, 4.0), EPS);
        assertEquals(0.0, ExecutionRangePolicy.longitudinalOffset(0.0, 4.0), EPS);
        assertEquals(1.35, ExecutionRangePolicy.longitudinalOffset(1.35, Double.NaN), EPS);
    }

    @Test
    void vanillaPvpOffVetoesPlayerExecutionEvenWhenEfpiPvpIsOn() {
        for (boolean efpi : new boolean[] {false, true}) {
            for (boolean vanilla : new boolean[] {false, true}) {
                boolean enabled = ExecutionRangePolicy.effectivePvp(efpi, vanilla);
                assertEquals(efpi && vanilla, enabled);
                assertEquals(efpi && vanilla, ExecutionRangePolicy.allowsExecution(true, true, enabled));
                assertTrue(ExecutionRangePolicy.allowsExecution(true, false, enabled));
                assertTrue(ExecutionRangePolicy.allowsExecution(false, true, enabled));
            }
        }
    }

    @Test
    void rearAssassinationIsIndependentOfGuardBreakExecution() {
        assertFalse(ExecutionRangePolicy.DEFAULT_PVP_ASSASSINATION);
        for (boolean pvp : new boolean[] {false, true}) {
            for (boolean assassination : new boolean[] {false, true}) {
                assertEquals(pvp && assassination, ExecutionRangePolicy.allowsAssassination(true, true, pvp, assassination));
                assertEquals(pvp, ExecutionRangePolicy.allowsExecution(true, true, pvp));
                assertTrue(ExecutionRangePolicy.allowsAssassination(true, false, pvp, assassination));
                assertTrue(ExecutionRangePolicy.allowsAssassination(false, true, pvp, assassination));
            }
        }
    }

    @Test
    void rearGeometryChangeIsLimitedToPlayerAgainstMob() {
        assertTrue(ExecutionRangePolicy.useMobRearGeometry(true, false));
        assertFalse(ExecutionRangePolicy.useMobRearGeometry(true, true));
        assertFalse(ExecutionRangePolicy.useMobRearGeometry(false, true));
        assertFalse(ExecutionRangePolicy.useMobRearGeometry(false, false));
    }

    @Test
    void mobRearAngleUsesBodyYawAndIgnoresHeight() {
        float nativeHead = 1.2F;
        assertEquals(0.0F, ExecutionRangePolicy.mobRearYawRadians(nativeHead, 0.0F), 1E-6F);
        assertEquals((float) Math.PI / 2, ExecutionRangePolicy.mobRearYawRadians(nativeHead, 90.0F), 1E-6F);
        assertEquals(-(float) Math.PI / 2, ExecutionRangePolicy.mobRearYawRadians(nativeHead, -90.0F), 1E-6F);
        assertEquals(nativeHead, ExecutionRangePolicy.mobRearYawRadians(nativeHead, Float.NaN), 1E-6F);
        for (double y : new double[] {-2, 0, 2}) {
            assertEquals(0.0D, ExecutionRangePolicy.mobRearVerticalComponent(y), EPS);
        }
    }

    @Test
    void rearDotUsesHorizontalBodyFacingAndRejectsInvalidVectors() {
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        assertTrue(ExecutionRangePolicy.rearAnglePasses(0, -1, 0, entry));
        assertTrue(ExecutionRangePolicy.rearAnglePasses(1, 0, (float) (Math.PI / 2), entry));
        assertFalse(ExecutionRangePolicy.rearAnglePasses(0, 1, 0, entry));
        assertFalse(ExecutionRangePolicy.rearAnglePasses(0, 0, 0, entry));
        assertFalse(ExecutionRangePolicy.rearAnglePasses(Double.NaN, -1, 0, entry));
        for (int sign : new int[]{-1, 1}) {
            for (int angle : new int[]{44, 46, 59, 61}) {
                double r = Math.toRadians(sign * angle);
                assertEquals(angle <= 45, ExecutionRangePolicy.rearAnglePasses(
                        Math.sin(r), -Math.cos(r), 0, entry));
                assertEquals(angle <= 60, ExecutionRangePolicy.rearAnglePasses(
                        Math.sin(r), -Math.cos(r), 0, hold));
            }
        }
    }

    @Test
    void diagnosticMobRangeExtendsNativeBaseBeforeWeaponScaling() {
        assertEquals(2.5, ExecutionRangePolicy.mobAssassinationBaseRange(2.0), EPS);
        assertEquals(2.5, ExecutionRangePolicy.range(2.5, 1.0, SWORD), EPS);
        assertEquals(5.0, ExecutionRangePolicy.range(2.5, 2.0, SWORD), EPS);
        assertTrue(ExecutionRangePolicy.rearDistanceAllowed(6.25, 2.5));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(6.251, 2.5));
    }

    @Test
    void mobAssassinationCompressesWeaponDifferencesWithoutChangingExecution() {
        assertEquals(2.2083333333333333, ExecutionRangePolicy.mobAssassinationRange(2, 1, DAGGER, 0.6), EPS);
        assertEquals(2.5, ExecutionRangePolicy.mobAssassinationRange(2, 1, SWORD, 0.6), EPS);
        assertEquals(2.9166666666666667, ExecutionRangePolicy.mobAssassinationRange(2, 1, LONGSWORD, 0.6), EPS);
        assertEquals(3.2083333333333333, ExecutionRangePolicy.mobAssassinationRange(2, 1, TACHI, 0.6), EPS);
        assertEquals(3.25, ExecutionRangePolicy.mobAssassinationRange(2, 1, SPEAR, 0.6), EPS);
        assertEquals(3.25, ExecutionRangePolicy.mobAssassinationRange(2, 1, GREATSWORD, 0.6), EPS);
        assertEquals(2.125, ExecutionRangePolicy.mobAssassinationRange(2, 1, FIST, 0.6), EPS);
        assertEquals(3.25, ExecutionRangePolicy.mobAssassinationRange(2, 1, 100, 0.6), EPS);
        assertEquals(6.0, ExecutionRangePolicy.range(4, 1, SPEAR), EPS);
    }

    @Test
    void mobAssassinationUsesConfiguredMultiplierAndBoundedSizeAllowance() {
        assertEquals(6.5, ExecutionRangePolicy.mobAssassinationRange(2, 2, SPEAR, 0.6), EPS);
        assertEquals(1.625, ExecutionRangePolicy.mobAssassinationRange(2, 0.5, SPEAR, 0.6), EPS);
        assertEquals(2.5, ExecutionRangePolicy.mobAssassinationRange(2, 0, SPEAR, 20), EPS);
        assertEquals(2.5, ExecutionRangePolicy.mobAssassinationRange(2, 1, Double.NaN, 0.6), EPS);
        assertEquals(3.175, ExecutionRangePolicy.mobAssassinationRange(2, 1, SWORD, 1.95), EPS);
        assertEquals(9.5, ExecutionRangePolicy.mobAssassinationRange(2, 2, SPEAR, 20), EPS);
    }

    @Test
    void rearGraceCannotOverrideExecutionPositionDistance() {
        assertTrue(ExecutionRangePolicy.rearDistanceAllowed(4.0, 2.0));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(4.01, 2.0));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(Double.NaN, 2.0));
        assertFalse(ExecutionRangePolicy.rearDistanceAllowed(0.0, -1.0));
    }

    @Test
    void rearGraceRequiresStrictEntryAndExpiresFifteenTicksAfterLastStrictPass() {
        var grace = new ExecutionRangePolicy.RearGrace<Object>();
        Object target = new Object();
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        assertEquals(Math.toRadians(45), entry, 1E-6);
        assertEquals(Math.toRadians(60), hold, 1E-6);
        assertEquals(entry, grace.angleLimit(target, 100, entry));
        grace.observe(target, 100, true, false);
        assertEquals(entry, grace.angleLimit(target, 100, entry));
        grace.observe(target, 100, true, true);
        assertEquals(hold, grace.angleLimit(target, 105, entry));
        grace.observe(target, 105, true, false);
        assertEquals(hold, grace.angleLimit(target, 115, entry));
        grace.observe(target, 115, true, false);
        assertEquals(entry, grace.angleLimit(target, 116, entry));
    }

    @Test
    void rearGraceRefreshesOnlyOnStrictPassAndRevokesOnFailureOrTargetSwitch() {
        var grace = new ExecutionRangePolicy.RearGrace<Object>();
        Object a = new Object(), b = new Object();
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        grace.observe(a, 10, true, true);
        grace.observe(a, 18, true, true);
        assertEquals(hold, grace.angleLimit(a, 28, entry));
        grace.observe(a, 28, false, false);
        assertEquals(entry, grace.angleLimit(a, 28, entry));
        grace.observe(a, 29, true, true);
        assertEquals(entry, grace.angleLimit(b, 30, entry));
        assertEquals(entry, grace.angleLimit(a, 30, entry));
        grace.observe(a, 31, true, true);
        assertEquals(entry, grace.angleLimit(a, 30, entry), "clock rewind must not carry grace");
    }

    // Mirrors Entity equality: distinct live objects with equal numeric IDs.
    private record EqualEntity(int id) {}

    @Test
    void graceCannotBeClearedOrBorrowedByEqualExecutorOnSameSide() {
        var registry = new ExecutionRangePolicy.RearGraceRegistry<EqualEntity>();
        var a = new EqualEntity(1);
        var b = new EqualEntity(1);
        var target = new EqualEntity(2);
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        assertEquals(a, b);
        assertEquals(0L, registry.observe(a, target, 100, true, true));
        assertEquals(entry, registry.angleLimit(b, target, 101, entry));
        assertFalse(registry.clear(b));
        assertEquals(hold, registry.angleLimit(a, target, 101, entry));
        assertEquals(-1L, registry.observe(b, target, 101, true, false));
        assertEquals(hold, registry.angleLimit(a, target, 102, entry));
    }

    @Test
    void integratedClientAndServerGraceRemainIndependent() {
        var client = new ExecutionRangePolicy.RearGraceRegistry<EqualEntity>();
        var server = new ExecutionRangePolicy.RearGraceRegistry<EqualEntity>();
        var clientPlayer = new EqualEntity(1);
        var serverPlayer = new EqualEntity(1);
        var clientMob = new EqualEntity(2);
        var serverMob = new EqualEntity(2);
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        assertEquals(0L, server.observe(serverPlayer, serverMob, 200, true, true));
        assertEquals(0L, client.observe(clientPlayer, clientMob, 211, true, true));
        assertTrue(client.clear(clientPlayer));
        assertEquals(hold, server.angleLimit(serverPlayer, serverMob, 205, entry));
        assertEquals(5L, server.observe(serverPlayer, serverMob, 205, true, false));
        assertEquals(hold, server.angleLimit(serverPlayer, serverMob, 215, entry));
        assertEquals(entry, server.angleLimit(serverPlayer, serverMob, 216, entry));
    }

    @Test
    void registryDoesNotTransferGraceToReplacementTargetOrRenewWidenedPass() {
        var registry = new ExecutionRangePolicy.RearGraceRegistry<EqualEntity>();
        var player = new EqualEntity(1);
        var original = new EqualEntity(2);
        var replacement = new EqualEntity(2);
        float entry = ExecutionRangePolicy.REAR_ENTRY_RADIANS;
        float hold = ExecutionRangePolicy.REAR_HOLD_RADIANS;
        registry.observe(player, original, 30, true, true);
        assertEquals(entry, registry.angleLimit(player, replacement, 31, entry));
        assertEquals(entry, registry.angleLimit(player, original, 31, entry));
        registry.observe(player, replacement, 40, true, true);
        assertEquals(15L, registry.observe(player, replacement, 55, true, false));
        assertEquals(entry, registry.angleLimit(player, replacement, 56, entry));
        registry.observe(player, replacement, 60, true, true);
        assertEquals(hold, registry.angleLimit(player, replacement, 60, entry));
        assertEquals(-1L, registry.observe(player, replacement, 61, false, true));
        assertEquals(entry, registry.angleLimit(player, replacement, 61, entry));
    }

    @Test
    void vanillaFriendlyFireRestrictionCannotBeBypassed() {
        assertFalse(ExecutionRangePolicy.allowsExecution(true, true, true, false));
        assertTrue(ExecutionRangePolicy.allowsExecution(true, true, true, true));
        assertTrue(ExecutionRangePolicy.allowsExecution(true, false, true, false));
        assertTrue(ExecutionRangePolicy.allowsExecution(false, true, true, false));
    }

    @Test
    void pvpOffVetoesOnlyPlayerVersusPlayerExecution() {
        assertFalse(ExecutionRangePolicy.allowsExecution(true, true, false));
        assertTrue(ExecutionRangePolicy.allowsExecution(true, true, true));
        assertTrue(ExecutionRangePolicy.allowsExecution(true, false, false));
        assertTrue(ExecutionRangePolicy.allowsExecution(false, true, false));
        assertTrue(ExecutionRangePolicy.allowsExecution(false, false, false));
    }

    @Test
    void swordKeepsCombatEvolutionRangesExactly() {
        assertEquals(4.0, ExecutionRangePolicy.range(4.0, 1.0, SWORD), EPS);
        assertEquals(2.0, ExecutionRangePolicy.range(2.0, 1.0, SWORD), EPS);
    }

    @Test
    void longerWeaponsReachFartherAndShorterOnesLess() {
        double dagger = ExecutionRangePolicy.range(4.0, 1.0, DAGGER);
        double longsword = ExecutionRangePolicy.range(4.0, 1.0, LONGSWORD);
        double tachi = ExecutionRangePolicy.range(4.0, 1.0, TACHI);
        assertTrue(dagger < 4.0 && dagger >= 3.0, "dagger " + dagger);
        assertTrue(longsword > 4.0 && longsword < tachi, "longsword " + longsword);
        assertTrue(tachi <= 6.0, "tachi " + tachi);
    }

    @Test
    void weaponFactorIsBounded() {
        assertEquals(6.0, ExecutionRangePolicy.range(4.0, 1.0, SPEAR), EPS);
        assertEquals(6.0, ExecutionRangePolicy.range(4.0, 1.0, GREATSWORD), EPS);
        assertEquals(3.0, ExecutionRangePolicy.range(2.0, 1.0, 100.0), EPS);
        assertEquals(3.0, ExecutionRangePolicy.range(4.0, 1.0, FIST), EPS);
        assertEquals(1.5, ExecutionRangePolicy.range(2.0, 1.0, FIST), EPS);
    }

    @Test
    void multiplierScalesLinearlyAndZeroDisables() {
        assertEquals(8.0, ExecutionRangePolicy.range(4.0, 2.0, SWORD), EPS);
        assertEquals(2.0, ExecutionRangePolicy.range(4.0, 0.5, SWORD), EPS);
        assertEquals(4.0, ExecutionRangePolicy.range(4.0, 0.0, SPEAR), EPS, "switched off = Combat Evolution default");
        assertEquals(4.0, ExecutionRangePolicy.range(4.0, Double.NaN, SPEAR), EPS);
        assertEquals(4.0, ExecutionRangePolicy.range(4.0, -1.0, SPEAR), EPS);
        assertFalse(ExecutionRangePolicy.isEnabled(0.0));
        assertEquals(8.0, ExecutionRangePolicy.range(4.0, 100.0, SWORD), EPS, "multiplier capped at 2");
        assertEquals(2.0, ExecutionRangePolicy.range(4.0, 0.1, SWORD), EPS, "multiplier floored at 0.5");
        assertEquals(12.0, ExecutionRangePolicy.range(4.0, 2.0, SPEAR), EPS, "longest possible execution");
    }

    @Test
    void unknownWeaponsUseCombatEvolutionRange() {
        assertEquals(4.0, ExecutionRangePolicy.range(4.0, 1.0, Double.NaN), EPS);
        assertEquals(2.0, ExecutionRangePolicy.range(2.0, 1.0, 0.0), EPS);
    }

    @Test
    void largeMobsGetASurfaceAllowance() {
        assertEquals(0.0, ExecutionRangePolicy.sizeBonus(0.6, 1.0), EPS, "player-sized mobs unchanged");
        assertEquals(0.675, ExecutionRangePolicy.sizeBonus(1.95, 1.0), EPS, "ravager-sized");
        assertEquals(3.0, ExecutionRangePolicy.sizeBonus(20.0, 1.0), EPS, "capped");
        assertEquals(0.0, ExecutionRangePolicy.sizeBonus(1.95, 0.0), EPS, "disabled feature adds nothing");
        assertEquals(0.0, ExecutionRangePolicy.sizeBonus(Double.NaN, 1.0), EPS);
    }
}
