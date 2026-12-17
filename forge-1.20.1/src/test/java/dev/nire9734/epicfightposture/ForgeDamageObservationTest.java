package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ForgeDamageObservationTest {
    private static class Mob {
        float hp = 20F;
        final Object data = new Object(), health = new Object(), source = new Object();
        void set(float next) { set(next, () -> {}); }
        void set(float next, Runnable notification) {
            ForgeDamageObservation.standardSetter(this, () ->
                ForgeDamageObservation.standardStorage(this, data, health, () -> 20F, () ->
                    ForgeDamageObservation.dataSet(data, health, () -> {
                        if (hp != next) ForgeDamageObservation.dataItemWrite(health, () -> hp, () -> hp = next);
                        notification.run();
                    })));
        }
        ForgeDamageObservation.Loss write(Runnable original) {
            return ForgeDamageObservation.measure(this, source, true, original);
        }
    }

    @Test void actualLossIsFrozenAcrossLaterHealAndMultipleHits() {
        Mob mob = new Mob();
        AtomicInteger writes = new AtomicInteger();
        var first = mob.write(() -> { writes.incrementAndGet(); mob.set(15F); });
        mob.set(20F);
        var second = mob.write(() -> { writes.incrementAndGet(); mob.set(18F); });
        assertEquals(2, writes.get());
        assertEquals(5F, first.amount());
        assertEquals(2F, second.amount());
        assertEquals(20F, first.before());
    }

    @Test void noLossOrLethalWriteCannotCreatePostureDamage() {
        Mob mob = new Mob();
        assertNull(mob.write(() -> {}));
        assertNull(mob.write(() -> mob.set(20F)));
        assertNull(mob.write(() -> mob.set(0F, () -> mob.set(1F))));
        assertNull(mob.write(() -> mob.set(5F)));
    }

    @Test void auditCounterexampleChildThreeIndependentHealThreeOuterFive() {
        Mob mob = new Mob();
        var outer = mob.write(() -> {
            assertEquals(3F, mob.write(() -> mob.set(17F)).amount());
            mob.set(20F);
            mob.set(15F);
        });
        // Two directly invoked setters in one unproven call are ambiguous.
        assertNull(outer);

        mob.hp = 20F;
        // Model actual standard setter notification, where nested independent
        // damage and recovery occur outside the committed HP boundary.
        var observed = mob.write(() -> mob.set(15F, () -> {
            assertEquals(3F, mob.write(() -> mob.set(12F)).amount());
            mob.set(15F);
        }));
        assertEquals(5F, observed.amount());
        assertEquals(20F, observed.before());
    }

    @Test void auditCounterexampleBeforeOuterCommitWithinStandardSetter() {
        Mob mob = new Mob();
        var outer = mob.write(() -> ForgeDamageObservation.standardSetter(mob, () -> {
            assertEquals(3F, mob.write(() -> mob.set(17F)).amount());
            mob.set(20F);
            ForgeDamageObservation.standardStorage(mob, mob.data, mob.health, () -> 20F,
                    () -> ForgeDamageObservation.dataSet(mob.data, mob.health,
                            () -> ForgeDamageObservation.dataItemWrite(mob.health, () -> mob.hp, () -> mob.hp = 15F)));
        }));
        assertEquals(5F, outer.amount());
        assertEquals(20F, outer.before());
    }

    @Test void nestedOtherTargetDoesNotAffectOuterLoss() {
        Mob mob = new Mob(), player = new Mob();
        var outer = mob.write(() -> mob.set(16F, () ->
                assertEquals(6F, player.write(() -> player.set(14F)).amount())));
        assertEquals(4F, outer.amount());
    }

    @Test void notificationCanHealWithoutChangingOriginalLoss() {
        Mob mob = new Mob();
        var outer = mob.write(() -> mob.set(14F, () -> mob.set(16F)));
        assertEquals(6F, outer.amount());
        assertEquals(16F, mob.hp);
    }

    @Test void nativeExceptionPreservedAndFrameCleared() {
        Mob mob = new Mob();
        IllegalStateException failure = new IllegalStateException("native");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> mob.write(() -> mob.set(19F, () -> { throw failure; }))));
        assertFalse(ForgeDamageObservation.inNativeDamage());
        assertEquals(2F, mob.write(() -> mob.set(17F)).amount());
    }

    @Test void failedNestedWriteDoesNotInflateParent() {
        Mob mob = new Mob();
        var outer = mob.write(() -> mob.set(18F, () ->
            assertThrows(IllegalStateException.class, () -> mob.write(() ->
                mob.set(15F, () -> { throw new IllegalStateException(); })))));
        assertEquals(2F, outer.amount());
    }

    @Test void unavailableObservationStillCallsNativeWriteOnce() {
        AtomicInteger writes = new AtomicInteger();
        assertNull(ForgeDamageObservation.measure(this, new Object(), false, writes::incrementAndGet));
        assertEquals(1, writes.get());
        assertFalse(ForgeDamageObservation.inNativeDamage());
    }

    @Test void ambiguousMultipleCommitsAndUnknownSetterAreDiscardedThenNormalHitWorks() {
        Mob mob = new Mob();
        assertNull(mob.write(() -> ForgeDamageObservation.standardSetter(mob, () ->
                ForgeDamageObservation.standardStorage(mob, mob.data, mob.health, () -> 20F,
                        () -> ForgeDamageObservation.dataSet(mob.data, mob.health, () -> {
                            ForgeDamageObservation.dataItemWrite(mob.health, () -> mob.hp, () -> mob.hp = 19F);
                            ForgeDamageObservation.dataItemWrite(mob.health, () -> mob.hp, () -> mob.hp = 18F);
                        })))));
        assertNull(ForgeDamageObservation.measure(mob, mob.source, false, () -> mob.set(17F)));
        assertEquals(2F, mob.write(() -> mob.set(15F)).amount());
    }

    @Test void unexpectedDataItemDoesNotGetAttributed() {
        Mob mob = new Mob();
        assertNull(mob.write(() -> ForgeDamageObservation.standardSetter(mob, () ->
                ForgeDamageObservation.standardStorage(mob, mob.data, mob.health, () -> 20F,
                        () -> ForgeDamageObservation.dataSet(mob.data, mob.health,
                                () -> ForgeDamageObservation.dataItemWrite(new Object(), () -> mob.hp, () -> mob.hp = 18F))))));
        assertEquals(18F, mob.hp);
        assertEquals(2F, mob.write(() -> mob.set(16F)).amount());
    }

    @Test void publicationWaitsForHurtReturnAndNestedEventCannotFlush() {
        Mob mob = new Mob();
        List<String> published = new ArrayList<>();
        assertTrue(ForgeDamageObservation.hurt(mob, () -> {
            assertTrue(ForgeDamageObservation.canFlushPrevious(mob));
            ForgeDamageObservation.publishAfterHurt(mob, () -> {
                assertFalse(ForgeDamageObservation.inNativeDamage());
                published.add("outer");
            });
            ForgeDamageObservation.hurt(mob, () -> {
                assertFalse(ForgeDamageObservation.canFlushPrevious(mob));
                return true;
            });
            assertTrue(published.isEmpty());
            return true;
        }));
        assertEquals(List.of("outer"), published);
    }

    @Test void failedHurtDiscardsStagedPublication() {
        AtomicInteger publications = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> ForgeDamageObservation.hurt(this, () -> {
            ForgeDamageObservation.publishAfterHurt(this, publications::incrementAndGet);
            throw new IllegalStateException();
        }));
        assertEquals(0, publications.get());
        assertFalse(ForgeDamageObservation.inNativeDamage());
    }
}
