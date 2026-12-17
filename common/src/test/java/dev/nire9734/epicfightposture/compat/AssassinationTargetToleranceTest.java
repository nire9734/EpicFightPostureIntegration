package dev.nire9734.epicfightposture.compat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AssassinationTargetToleranceTest {
    @Test
    void slightMissCanReachPaddedBoxWithoutChangingActualBox() {
        AABB target = new AABB(0.1, 0, 1, 0.7, 2, 1.6);
        Vec3 eye = new Vec3(0, 1.6, 0);
        Vec3 end = new Vec3(0, 1.6, 2);
        assertNull(AssassinationTargetTolerance.intersection(target, eye, end));
        Vec3 padded = AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING), eye, end);
        assertNotNull(padded);
        Vec3 actual = AssassinationTargetTolerance.closestPoint(target, padded);
        assertEquals(0.1, actual.x, 1e-8);
        assertEquals(1.0, actual.z, 1e-8);
        assertTrue(AssassinationTargetTolerance.withinRange(eye.distanceToSqr(actual), 2.5));
    }

    @Test
    void largeMissRemainsOutsideTolerance() {
        AABB target = new AABB(0.36, 0, 1, 0.96, 2, 1.6);
        assertNull(AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING),
                new Vec3(0, 1.6, 0), new Vec3(0, 1.6, 2)));
    }

    @Test
    void paddedHitCannotExtendPhysicalReach() {
        AABB target = new AABB(0.1, 0, 2.6, 0.7, 2, 3.2);
        Vec3 eye = new Vec3(0, 1.6, 0);
        Vec3 hit = AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING), eye, new Vec3(0, 1.6, 2.5));
        assertNotNull(hit);
        assertFalse(AssassinationTargetTolerance.withinRange(
                eye.distanceToSqr(AssassinationTargetTolerance.closestPoint(target, hit)), 2.5));
        assertTrue(AssassinationTargetTolerance.withinRange(6.25, 2.5));
        assertFalse(AssassinationTargetTolerance.withinRange(Double.NaN, 2.5));
    }

    @Test
    void candidateDistanceUsesTheSuppliedWeaponRangeNotFixedTwoPointFive() {
        double dist = 2.8 * 2.8;
        assertFalse(AssassinationTargetTolerance.withinRange(dist, 2.5));
        assertTrue(AssassinationTargetTolerance.withinRange(dist, 3.0));
        assertFalse(AssassinationTargetTolerance.withinRange(9.001, 3.0));
        assertFalse(AssassinationTargetTolerance.withinRange(dist, Double.NaN));
    }

    @Test
    void holdPaddingOnlyCoversASecondBoundedNearMiss() {
        AABB target = new AABB(0.45, 0, 1, 1.05, 2, 1.6);
        Vec3 eye = new Vec3(0, 1.6, 0);
        Vec3 end = new Vec3(0, 1.6, 2.5);
        assertNull(AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING), eye, end));
        assertNotNull(AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.HOLD_PADDING), eye, end));
        assertNull(AssassinationTargetTolerance.intersection(
                target.move(0.16, 0, 0).inflate(AssassinationTargetTolerance.HOLD_PADDING), eye, end));
    }

    private record SameId(int id) {}

    @Test
    void selectionHistoryExpiresAfterFiveTicksWithoutRenewalAndUsesIdentity() {
        var memory = new AssassinationTargetTolerance.SelectionMemory<SameId, SameId>();
        SameId player = new SameId(1), otherPlayer = new SameId(1);
        SameId target = new SameId(2), next = new SameId(2);
        memory.remember(player, target, 100);
        assertNull(memory.recent(otherPlayer, 101));
        memory.clear(otherPlayer);
        assertSame(target, memory.recent(player, 101));
        assertSame(target, memory.recent(player, 105));
        assertNull(memory.recent(player, 106));
        memory.remember(player, next, 110);
        assertSame(next, memory.recent(player, 110));
        memory.clear(player);
        assertNull(memory.recent(player, 111));
        memory.remember(player, target, 120);
        assertNull(memory.recent(player, 119));
    }

    @Test
    void exactIntersectionAndEyeInsideRemainObstructionCandidates() {
        AABB box = new AABB(-0.3, 0, 0.5, 0.3, 2, 1.1);
        Vec3 eye = new Vec3(0, 1.6, 0);
        assertNotNull(AssassinationTargetTolerance.intersection(box, eye, new Vec3(0, 1.6, 2)));
        Vec3 inside = new Vec3(0, 1.6, 0.8);
        assertSame(inside, AssassinationTargetTolerance.intersection(box, inside, new Vec3(0, 1.6, 2)));
    }
}
