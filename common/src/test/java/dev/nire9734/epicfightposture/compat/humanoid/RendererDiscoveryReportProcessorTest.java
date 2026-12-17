package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RendererDiscoveryReportProcessorTest {
    @TempDir Path configDirectory;

    private static final String FINGERPRINT = "a".repeat(64);

    private static RendererDiscoveryReportProcessor.Revoked revoke(String key,
            RendererDiscoverySessions sessions, RendererDiscoveryUpload.Assembler<ResourceLocation> uploads) {
        return RendererDiscoveryReportProcessor.revoke(key, sessions, uploads,
                (id, kind) -> true, ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
    }

    @Test
    void durableRevocationCancelsOnlyOldAuthorizationAndPartialUpload() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        UUID first = UUID.randomUUID(), other = UUID.randomUUID();
        var sessions = new RendererDiscoverySessions();
        var uploads = new RendererDiscoveryUpload.Assembler<ResourceLocation>();
        var id = ResourceLocation.tryParse("example:mob");
        RendererDiscoveryStore.acceptOperatorReport(first, FINGERPRINT, Set.of(id), Set.of(id), Set.of(), Set.of());
        UUID old = sessions.issueAfterReload(first, 100), otherNonce = sessions.issue(other);
        assertEquals(RendererDiscoveryUpload.Status.INCOMPLETE, uploads.accept(first, old, FINGERPRINT,
                0, 2, Set.of(id), Set.of(id), Set.of(), Set.of()).status());
        uploads.accept(other, otherNonce, FINGERPRINT, 0, 2, Set.of(id), Set.of(id), Set.of(), Set.of());
        String key = FINGERPRINT + "@" + first;
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED, revoke(key, sessions, uploads).status());
        assertFalse(sessions.isPending(first, old)); // loader rejects delayed chunk before assembler
        assertFalse(uploads.hasPending(first));
        assertNull(sessions.issueAfterReload(first, 101)); // cooldown survives
        assertTrue(sessions.isPending(other, otherNonce));
        assertEquals(RendererDiscoveryUpload.Status.COMPLETE, uploads.accept(other, otherNonce, FINGERPRINT,
                1, 2, Set.of(), Set.of(), Set.of(), Set.of()).status());
        assertFalse(RendererDiscoveryStore.bootstrap("server", configDirectory).vanillaHumanoid().contains(id));
        UUID fresh = sessions.issue(first);
        assertNotEquals(old, fresh);
        assertTrue(sessions.isPending(first, fresh));
        assertEquals(RendererDiscoveryUpload.Status.COMPLETE, uploads.accept(first, fresh, FINGERPRINT,
                0, 1, Set.of(id), Set.of(id), Set.of(), Set.of()).status());
        assertTrue(sessions.consume(first, fresh));
        assertTrue(RendererDiscoveryReportProcessor.process(first, FINGERPRINT, Set.of(id), Set.of(id),
                Set.of(), Set.of(), x -> true, (x, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0)).accepted());
    }

    @Test
    void missingLegacyAndFailedSaveDoNotCancelAnyOperator() throws Exception {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        UUID op = UUID.randomUUID();
        var sessions = new RendererDiscoverySessions();
        var uploads = new RendererDiscoveryUpload.Assembler<ResourceLocation>();
        var id = ResourceLocation.tryParse("example:mob");
        RendererDiscoveryStore.acceptOperatorReport(op, FINGERPRINT, Set.of(id), Set.of(id), Set.of(), Set.of());
        RendererDiscoveryStore.acceptReport("b".repeat(64), Set.of(id), Set.of(id), Set.of(), Set.of());
        UUID nonce = sessions.issueAfterReload(op, 100);
        uploads.accept(op, nonce, FINGERPRINT, 0, 2, Set.of(id), Set.of(id), Set.of(), Set.of());
        assertEquals(RendererDiscoveryStore.Revocation.NOT_FOUND, revoke("missing", sessions, uploads).status());
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED, revoke("b".repeat(64), sessions, uploads).status());
        Path cache = configDirectory.resolve("epicfight_posture_integration/cache/renderer-discovery.json");
        java.nio.file.Files.delete(cache);
        java.nio.file.Files.createDirectory(cache);
        java.nio.file.Files.writeString(cache.resolve("block"), "not replaceable");
        assertEquals(RendererDiscoveryStore.Revocation.SAVE_FAILED,
                revoke(FINGERPRINT + "@" + op, sessions, uploads).status());
        assertTrue(sessions.isPending(op, nonce));
        assertTrue(uploads.hasPending(op));
        assertNull(sessions.issueAfterReload(op, 101));
        assertTrue(RendererDiscoveryStore.reportKeys().contains(FINGERPRINT + "@" + op));
        assertTrue(RendererDiscoveryStore.isRuntimeApproved(id));
    }

    @Test
    void processingAndNoticesAreIdenticalForBothLoaderAdapters() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        UUID operator = UUID.randomUUID();
        ResourceLocation golem = ResourceLocation.tryParse("cataclysm:coral_golem");
        ResourceLocation nonexistent = ResourceLocation.tryParse("example:missing");
        AtomicInteger refreshes = new AtomicInteger();
        AtomicInteger registrations = new AtomicInteger();

        var first = RendererDiscoveryReportProcessor.process(
                operator, "a".repeat(64), Set.of(golem, nonexistent), Set.of(golem, nonexistent),
                Set.of(), Set.of(), golem::equals, (id, kind) -> {
                    registrations.incrementAndGet(); return true;
                },
                affected -> {
                    assertEquals(Set.of(golem), affected);
                    refreshes.incrementAndGet(); return new RendererDiscoveryRuntime.LiveRefresh(3, 0);
                });
        assertTrue(first.accepted());
        assertEquals(1, first.report().pendingCount());
        assertEquals(1, first.activation().newlyReady());
        assertTrue(first.operatorNotice().english().contains("3 existing mobs patched"));
        assertTrue(first.acceptanceSummary("Operator").contains("3 existing mobs updated, 0 failed"));

        var repeat = RendererDiscoveryReportProcessor.process(
                operator, "a".repeat(64), Set.of(golem, nonexistent), Set.of(golem, nonexistent),
                Set.of(), Set.of(), golem::equals, (id, kind) -> {
                    registrations.incrementAndGet(); return true;
                },
                affected -> { refreshes.incrementAndGet(); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertTrue(repeat.accepted());
        assertNull(repeat.operatorNotice());
        assertEquals(1, refreshes.get());
        assertEquals(1, registrations.get());
        assertEquals(1, repeat.activation().ready());

        var conflicting = RendererDiscoveryReportProcessor.process(
                UUID.randomUUID(), "a".repeat(64), Set.of(golem), Set.of(), Set.of(), Set.of(),
                id -> true, (id, kind) -> true,
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertTrue(conflicting.accepted());
        assertEquals(1, conflicting.report().conflictCount());
        assertTrue(conflicting.operatorNotice().english().contains("renderer conflicts"));
        assertFalse(RendererDiscoveryStore.isRuntimeApproved(golem));
    }

    @Test
    void rejectedReportsDoNotRegisterOrRefreshAnything() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        AtomicInteger calls = new AtomicInteger();
        var outcome = RendererDiscoveryReportProcessor.process(
                UUID.randomUUID(), "invalid", Set.of(), Set.of(), Set.of(), Set.of(),
                id -> { calls.incrementAndGet(); return true; },
                (id, kind) -> { calls.incrementAndGet(); return true; },
                affected -> { calls.incrementAndGet(); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertFalse(outcome.accepted());
        assertEquals(RendererDiscoveryShared.ValidationError.INVALID_FINGERPRINT, outcome.validationError());
        assertEquals(0, calls.get());
    }

    @Test
    void scansOnlyNewlyApprovedTypesAndRetainsIndependentOperatorReports() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation golem = ResourceLocation.tryParse("example:golem");
        ResourceLocation knight = ResourceLocation.tryParse("example:knight");
        AtomicInteger registrations = new AtomicInteger();
        AtomicInteger refreshes = new AtomicInteger();

        var first = RendererDiscoveryReportProcessor.process(
                UUID.randomUUID(), "a".repeat(64), Set.of(golem), Set.of(golem), Set.of(), Set.of(),
                id -> true, (id, kind) -> { registrations.incrementAndGet(); return true; },
                affected -> { assertEquals(Set.of(golem), affected); refreshes.incrementAndGet();
                    return new RendererDiscoveryRuntime.LiveRefresh(1, 0); });
        assertTrue(first.accepted());

        var second = RendererDiscoveryReportProcessor.process(
                UUID.randomUUID(), "a".repeat(64), Set.of(golem), Set.of(golem), Set.of(), Set.of(),
                id -> true, (id, kind) -> { registrations.incrementAndGet(); return true; },
                affected -> { refreshes.incrementAndGet(); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertTrue(second.accepted());
        assertNull(second.operatorNotice());
        assertEquals(1, registrations.get());
        assertEquals(1, refreshes.get());

        var third = RendererDiscoveryReportProcessor.process(
                UUID.randomUUID(), "a".repeat(64), Set.of(golem, knight),
                Set.of(golem, knight), Set.of(), Set.of(), id -> true,
                (id, kind) -> { registrations.incrementAndGet(); return true; },
                affected -> { assertEquals(Set.of(knight), affected); refreshes.incrementAndGet();
                    return new RendererDiscoveryRuntime.LiveRefresh(2, 0); });
        assertTrue(third.accepted());
        assertEquals(2, third.activation().ready());
        assertEquals(1, third.activation().newlyReady());
        assertEquals(2, registrations.get());
        assertEquals(2, refreshes.get());
    }

    @Test
    void failedRegistrationsAndLiveRefreshesAreRetriedOnUnchangedReports() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation id = ResourceLocation.tryParse("example:recoverable");
        UUID operator = UUID.randomUUID();
        AtomicInteger registrations = new AtomicInteger();
        AtomicInteger refreshes = new AtomicInteger();

        for (int attempt = 1; attempt <= 3; attempt++) {
            var outcome = RendererDiscoveryReportProcessor.process(
                    operator, "a".repeat(64), Set.of(id), Set.of(id), Set.of(), Set.of(),
                    ignored -> true, (target, kind) -> registrations.incrementAndGet() > 1,
                    affected -> {
                        assertEquals(Set.of(id), affected);
                        return new RendererDiscoveryRuntime.LiveRefresh(0, refreshes.incrementAndGet() == 1 ? 1 : 0);
                    });
            assertTrue(outcome.accepted());
        }

        assertEquals(2, registrations.get());
        assertEquals(2, refreshes.get());
        // After both steps succeeded, the unchanged fourth report is a no-op.
        var unchanged = RendererDiscoveryReportProcessor.process(
                operator, "a".repeat(64), Set.of(id), Set.of(id), Set.of(), Set.of(),
                ignored -> true, (target, kind) -> { fail("Unexpected registration"); return false; },
                affected -> { fail("Unexpected refresh"); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertNull(unchanged.operatorNotice());
    }

    @Test
    void serverBootstrapInvalidatesSuccessEvenWhenApprovedTargetsStayTheSame() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation id = ResourceLocation.tryParse("example:retained");
        UUID operator = UUID.randomUUID();
        AtomicInteger calls = new AtomicInteger();
        RendererDiscoveryReportProcessor.process(operator, "a".repeat(64), Set.of(id), Set.of(id),
                Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { calls.incrementAndGet(); return true; },
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertEquals(1, calls.get());

        RendererDiscoveryStore.bootstrap("server", configDirectory);
        RendererDiscoveryReportProcessor.process(operator, "a".repeat(64), Set.of(id), Set.of(id),
                Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { calls.incrementAndGet(); return true; },
                affected -> { assertEquals(Set.of(id), affected); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertEquals(2, calls.get());
    }

    @Test
    void registryRebuildInvalidatesRegistrationAndForcesLiveRefresh() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation id = ResourceLocation.tryParse("example:rebuild");
        UUID operator = UUID.randomUUID();
        AtomicInteger registrations = new AtomicInteger();
        AtomicInteger refreshes = new AtomicInteger();
        for (int index = 0; index < 2; index++) {
            RendererDiscoveryReportProcessor.process(operator, "a".repeat(64), Set.of(id),
                    Set.of(id), Set.of(), Set.of(), ignored -> true,
                    (target, kind) -> { registrations.incrementAndGet(); return true; },
                    affected -> { assertEquals(Set.of(id), affected); refreshes.incrementAndGet();
                        return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        }
        assertEquals(1, registrations.get());
        assertEquals(1, refreshes.get());

        RendererDiscoveryReportProcessor.invalidateRuntimeValidation();
        RendererDiscoveryReportProcessor.process(operator, "a".repeat(64), Set.of(id),
                Set.of(id), Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { registrations.incrementAndGet(); return true; },
                affected -> { assertEquals(Set.of(id), affected); refreshes.incrementAndGet();
                    return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertEquals(2, registrations.get());
        assertEquals(2, refreshes.get());
    }

    @Test
    void conflictsAreStillReportedWhenNoMobTypeWasEverApproved() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation id = ResourceLocation.tryParse("example:unsupported");
        RendererDiscoveryReportProcessor.process(UUID.randomUUID(), "a".repeat(64),
                Set.of(id), Set.of(), Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { fail("No target was approved"); return false; },
                affected -> { fail("No live refresh needed"); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });

        var conflict = RendererDiscoveryReportProcessor.process(UUID.randomUUID(), "a".repeat(64),
                Set.of(id), Set.of(id), Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { fail("Conflicted targets must not register"); return false; },
                affected -> { fail("Conflicted targets must not refresh"); return new RendererDiscoveryRuntime.LiveRefresh(0, 0); });
        assertTrue(conflict.accepted());
        assertFalse(RendererDiscoveryStore.isRuntimeApproved(id));
        assertTrue(conflict.operatorNotice().english().contains("renderer conflicts"));
    }

    @Test
    void unexpectedAdapterFailuresAreReportedAndRemainRetryable() {
        RendererDiscoveryStore.bootstrap("server", configDirectory);
        ResourceLocation id = ResourceLocation.tryParse("example:unstable");
        UUID operator = UUID.randomUUID();
        var failed = RendererDiscoveryReportProcessor.process(operator, "a".repeat(64),
                Set.of(id), Set.of(id), Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { throw new IllegalStateException("registration exception"); },
                affected -> { throw new IllegalStateException("refresh exception"); });
        assertTrue(failed.accepted());
        assertEquals(1, failed.activation().skipped());
        assertEquals(1, failed.refresh().failed());
        assertTrue(failed.operatorNotice().english().contains("patch failures"));

        AtomicInteger callbacks = new AtomicInteger();
        var recovered = RendererDiscoveryReportProcessor.process(operator, "a".repeat(64),
                Set.of(id), Set.of(id), Set.of(), Set.of(), ignored -> true,
                (target, kind) -> { callbacks.incrementAndGet(); return true; },
                affected -> { callbacks.incrementAndGet(); return new RendererDiscoveryRuntime.LiveRefresh(1, 0); });
        assertTrue(recovered.accepted());
        assertEquals(2, callbacks.get());
        assertEquals(1, recovered.activation().ready());
    }
}
