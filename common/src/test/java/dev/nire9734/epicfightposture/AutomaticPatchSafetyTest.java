package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutomaticPatchSafetyTest {
    @Test
    void diagnosticDecisionPreservesShortCircuitAndReportsFailure() {
        AtomicInteger probes = new AtomicInteger();
        assertEquals(AutomaticPatchSafety.AttachmentDecision.STRUCTURAL_MULTIPART,
                AutomaticPatchSafety.attachmentDecision(true, true, () -> {
                    probes.incrementAndGet(); return false;
                }));
        assertEquals(0, probes.get());
        assertEquals(AutomaticPatchSafety.AttachmentDecision.RUNTIME_MULTIPART,
                AutomaticPatchSafety.attachmentDecision(true, false, () -> {
                    probes.incrementAndGet(); return true;
                }));
        assertEquals(1, probes.get());
        assertEquals(AutomaticPatchSafety.AttachmentDecision.PROBE_FAILED,
                AutomaticPatchSafety.attachmentDecision(true, false, () -> {
                    throw new NullPointerException();
                }));
        String evidence = MoreHitboxesMultipartCompatibility.describe(
                OrdinaryBridgeMob.class, BaseEntity.class, SharedBridgeMob.class);
        assertTrue(evidence.contains("implementsMarker=false"));
        assertTrue(evidence.contains("isMultipart=" + SharedBridgeMob.class.getName()));
        assertTrue(evidence.contains("mixin=absent,verified=false"));
    }

    @Test
    void ordinaryLivingEntityIsEligible() {
        assertTrue(AutomaticPatchSafety.canAttach(true, false, () -> false));
    }

    @Test
    void multipartParentIsExcludedEvenWhenLiving() {
        assertFalse(AutomaticPatchSafety.canAttach(true, false, () -> true));
    }

    @Test
    void nonLivingPartWithParentEntityTypeIsExcluded() {
        assertFalse(AutomaticPatchSafety.canAttach(false, false, () -> false));
        assertFalse(AutomaticPatchSafety.canAttach(false, false, () -> true));
    }

    @Test
    void neverCallsMultipartOverrideOnNonLivingEntity() {
        assertFalse(AutomaticPatchSafety.canAttach(false, false,
                () -> { throw new AssertionError("non-living entity should not be inspected"); }));
    }

    @Test
    void failsClosedWhenMultipartProbeRunsBeforeSubclassInitialization() {
        assertFalse(AutomaticPatchSafety.canAttach(true, false, () -> {
            throw new NullPointerException("subclass field not initialized yet");
        }));
        assertFalse(AutomaticPatchSafety.canAttach(true, false, () -> {
            throw new NoClassDefFoundError("optional mod class unavailable");
        }));
        assertFalse(AutomaticPatchSafety.canAttach(true, false, null));
    }

    static class BaseEntity {
        public boolean isMultipartEntity() { return false; }
        public Object[] getParts() { return null; }
    }

    static class OrdinaryMob extends BaseEntity {}

    static class PrematureMultipartMob extends BaseEntity {
        // During Entity's constructor, an uninitialized field could produce false.
        @Override public boolean isMultipartEntity() { return false; }
    }

    static class PartsOnlyMob extends BaseEntity {
        @Override public Object[] getParts() { return null; }
    }

    static class InheritedMultipartMob extends PrematureMultipartMob {}

    @Test
    void structureVetoesMultipartOverridesEvenIfRuntimeProbeWouldSayFalse() {
        assertFalse(AutomaticPatchSafety.hasCustomMultipartContract(OrdinaryMob.class, BaseEntity.class));
        assertTrue(AutomaticPatchSafety.hasCustomMultipartContract(PrematureMultipartMob.class, BaseEntity.class));
        assertTrue(AutomaticPatchSafety.hasCustomMultipartContract(PartsOnlyMob.class, BaseEntity.class));
        assertTrue(AutomaticPatchSafety.hasCustomMultipartContract(InheritedMultipartMob.class, BaseEntity.class));
        assertTrue(AutomaticPatchSafety.hasCustomMultipartContract(Object.class, BaseEntity.class));
        assertFalse(AutomaticPatchSafety.canAttach(true, true,
                () -> { throw new AssertionError("Structural veto must run before virtual probe"); }));
    }

    @Test
    void forgeProviderDoesNotConstructPatchForMultipartOrNonLivingChildren() {
        AtomicInteger creations = new AtomicInteger();
        Supplier<Object> factory = () -> {
            creations.incrementAndGet();
            return new Object();
        };
        assertNull(AutomaticPatchSafety.guardedSupplier(false, false, () -> false, factory).get());
        assertNull(AutomaticPatchSafety.guardedSupplier(true, false, () -> true, factory).get());
        assertNull(AutomaticPatchSafety.guardedSupplier(true, true, () -> false, factory).get());
        assertNull(AutomaticPatchSafety.guardedSupplier(true, false,
                () -> { throw new IllegalStateException("part state not ready"); }, factory).get());
        assertEquals(0, creations.get());
        AutomaticPatchSafety.guardedSupplier(true, false, () -> false, factory).get();
        assertEquals(1, creations.get());
    }

    interface PartsMarker {}
    interface DerivedPartsMarker extends PartsMarker {}

    static class SharedBridgeMob extends BaseEntity {
        @Override public boolean isMultipartEntity() { return false; }
        @Override public Object[] getParts() { return null; }
    }

    static class OrdinaryBridgeMob extends SharedBridgeMob {}
    static class AnotherOrdinaryBridgeMob extends OrdinaryBridgeMob {}
    static class RealMultipartBridgeMob extends SharedBridgeMob implements PartsMarker {
        @Override public boolean isMultipartEntity() {
            throw new AssertionError("Must not inspect uninitialized parts");
        }
    }
    static class InheritedMarkerMob extends SharedBridgeMob implements DerivedPartsMarker {}
    static class InheritedMarkerChild extends InheritedMarkerMob {}
    static class CustomPartsBridgeMob extends SharedBridgeMob {
        @Override public Object[] getParts() { return null; }
    }
    static class CustomMultipartBridgeMob extends SharedBridgeMob {
        @Override public boolean isMultipartEntity() { return false; }
    }

    private static boolean structural(Class<?> type, Class<?> marker, Predicate<Method> provenance) {
        return AutomaticPatchSafety.hasCustomMultipartContract(type, BaseEntity.class,
                SharedBridgeMob.class, marker, provenance);
    }

    @Test
    void sharedBridgeAllowsAllNonMultipartMobSubclassesRatherThanSpecificEntityIds() {
        assertFalse(structural(OrdinaryBridgeMob.class, PartsMarker.class, method -> true));
        assertFalse(structural(AnotherOrdinaryBridgeMob.class, PartsMarker.class, method -> true));
        assertTrue(AutomaticPatchSafety.canAttach(true,
                structural(OrdinaryBridgeMob.class, PartsMarker.class, method -> true), () -> false));
        assertFalse(AutomaticPatchSafety.canAttach(true,
                structural(OrdinaryBridgeMob.class, PartsMarker.class, method -> true), () -> true));
    }

    @Test
    void realMultipartMarkersAndSubclassOverridesRemainExcluded() {
        assertTrue(structural(RealMultipartBridgeMob.class, PartsMarker.class, method -> true));
        assertTrue(structural(InheritedMarkerMob.class, PartsMarker.class, method -> true));
        assertTrue(structural(InheritedMarkerChild.class, PartsMarker.class, method -> true));
        assertTrue(structural(CustomPartsBridgeMob.class, PartsMarker.class, method -> true));
        assertTrue(structural(CustomMultipartBridgeMob.class, PartsMarker.class, method -> true));
        assertFalse(AutomaticPatchSafety.canAttach(true,
                structural(RealMultipartBridgeMob.class, PartsMarker.class, method -> true),
                () -> { throw new AssertionError("No virtual call to real multipart parent"); }));
    }

    @Test
    void missingOrIncompleteBridgeEvidencePreservesOriginalVeto() {
        assertTrue(structural(OrdinaryBridgeMob.class, null, method -> true));
        assertTrue(structural(OrdinaryBridgeMob.class, Object.class, method -> true));
        assertTrue(structural(OrdinaryBridgeMob.class, PartsMarker.class, null));
        assertTrue(structural(OrdinaryBridgeMob.class, PartsMarker.class, method -> false));
        assertTrue(structural(OrdinaryBridgeMob.class, PartsMarker.class,
                method -> method.getName().equals("getParts")));
        assertTrue(structural(OrdinaryBridgeMob.class, PartsMarker.class,
                method -> method.getName().equals("isMultipartEntity")));
        assertTrue(structural(OrdinaryBridgeMob.class, PartsMarker.class,
                method -> { throw new NoClassDefFoundError("changed bridge"); }));
        assertTrue(AutomaticPatchSafety.hasCustomMultipartContract(OrdinaryBridgeMob.class, BaseEntity.class));
        assertFalse(AutomaticPatchSafety.hasCustomMultipartContract(OrdinaryMob.class, BaseEntity.class));
        // The production bridge also rejects this fixture: it has no verified Mixin metadata.
        assertTrue(MoreHitboxesMultipartCompatibility.hasCustomMultipartContract(
                OrdinaryBridgeMob.class, BaseEntity.class, SharedBridgeMob.class));
        assertFalse(MoreHitboxesMultipartCompatibility.hasCustomMultipartContract(
                OrdinaryMob.class, BaseEntity.class, SharedBridgeMob.class));
    }

    @Test
    void sharedOverrideProvenanceUsesExactAuditedMixinNames() {
        assertTrue(MoreHitboxesMultipartCompatibility.isKnownMixin(
                "com.github.darkpred.morehitboxes.mixin.MobMixin"));
        assertTrue(MoreHitboxesMultipartCompatibility.isKnownMixin(
                "com.github.darkpred.morehitboxes.mixin.NeoForgeMobMixin"));
        assertFalse(MoreHitboxesMultipartCompatibility.isKnownMixin("other.mod.MobMixin"));
        assertFalse(MoreHitboxesMultipartCompatibility.isKnownMixin(
                "com.github.darkpred.morehitboxes.mixin.OtherMobMixin"));
        assertFalse(MoreHitboxesMultipartCompatibility.isKnownMixin(null));
    }
}
