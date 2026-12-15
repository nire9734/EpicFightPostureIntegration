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
        assertTrue(AssassinationTargetTolerance.withinRange(eye.distanceToSqr(actual)));
    }

    @Test
    void largeMissRemainsOutsideTolerance() {
        AABB target = new AABB(0.26, 0, 1, 0.86, 2, 1.6);
        assertNull(AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING),
                new Vec3(0, 1.6, 0), new Vec3(0, 1.6, 2)));
    }

    @Test
    void paddedHitCannotExtendPhysicalReach() {
        AABB target = new AABB(0.1, 0, 2.1, 0.7, 2, 2.7);
        Vec3 eye = new Vec3(0, 1.6, 0);
        Vec3 hit = AssassinationTargetTolerance.intersection(
                target.inflate(AssassinationTargetTolerance.PADDING), eye, new Vec3(0, 1.6, 2));
        assertNotNull(hit);
        assertFalse(AssassinationTargetTolerance.withinRange(
                eye.distanceToSqr(AssassinationTargetTolerance.closestPoint(target, hit))));
        assertTrue(AssassinationTargetTolerance.withinRange(4.0));
        assertFalse(AssassinationTargetTolerance.withinRange(Double.NaN));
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
