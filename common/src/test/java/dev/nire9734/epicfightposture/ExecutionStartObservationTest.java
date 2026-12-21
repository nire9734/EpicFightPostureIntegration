package dev.nire9734.epicfightposture;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionStartObservationTest {
    private final Map<String, Object> tasks = new HashMap<>();
    private final AtomicInteger effects = new AtomicInteger();

    private void insert(String key, Object task) {
        Object previous = tasks.putIfAbsent(key, task);
        ExecutionStartObservation.registered(tasks, key, task, previous);
    }

    private void playback(Object task) {
        ExecutionStartObservation.playbackReturned(task, 0);
        ExecutionStartObservation.playbackReturned(task, 1);
    }

    private void attempt(String key, Object task, Runnable body) {
        ExecutionStartObservation.register(task, () -> {
            insert(key, task);
            ExecutionStartObservation.start(task, body, effects::incrementAndGet);
        });
    }

    @Test void nativeLookupDoesNotDependOnConfirmationAndTracksRemovalAndDuplicates() {
        Object first = new Object(), duplicate = new Object();
        // Simulate the native insertion hook without the wrapping start frame.
        insert("target", first);
        assertSame(first, ExecutionStartObservation.observedTask("target"));
        insert("target", duplicate);
        assertSame(first, ExecutionStartObservation.observedTask("target"));
        assertEquals(0, effects.get());
        tasks.remove("target");
        assertNull(ExecutionStartObservation.observedTask("target"));
    }

    @Test void commitsOnceOnlyAfterBothCallsAndRegistrationReturn() {
        Object task = new Object();
        ExecutionStartObservation.register(task, () -> {
            insert("a", task);
            ExecutionStartObservation.start(task, () -> {
                playback(task);
                assertEquals(0, effects.get());
            }, effects::incrementAndGet);
            assertEquals(0, effects.get());
        });
        assertEquals(1, effects.get());
        attempt("a", task, () -> playback(task));
        assertEquals(1, effects.get());
    }

    @Test void duplicateStillRunsNativeStartWithoutEffect() {
        Object first = new Object(), duplicate = new Object();
        attempt("a", first, () -> playback(first));
        AtomicInteger nativeStarts = new AtomicInteger();
        attempt("a", duplicate, () -> {
            nativeStarts.incrementAndGet();
            playback(duplicate);
        });
        assertEquals(1, nativeStarts.get());
        assertEquals(1, effects.get());
        assertSame(first, tasks.get("a"));
    }

    @Test void earlyReturnAndMissingSecondCallDoNotCommit() {
        Object first = new Object(), second = new Object();
        attempt("a", first, () -> {});
        attempt("b", second, () -> ExecutionStartObservation.playbackReturned(second, 0));
        assertEquals(0, effects.get());
    }

    @Test void exceptionsAfterBothCallsOrAfterStartDoNotCommitAndScopesRecover() {
        Object first = new Object(), second = new Object(), third = new Object();
        assertThrows(IllegalStateException.class, () -> attempt("a", first, () -> {
            playback(first);
            throw new IllegalStateException();
        }));
        assertThrows(IllegalStateException.class, () -> ExecutionStartObservation.register(second, () -> {
            insert("b", second);
            ExecutionStartObservation.start(second, () -> playback(second), effects::incrementAndGet);
            throw new IllegalStateException();
        }));
        assertEquals(0, effects.get());
        attempt("c", third, () -> playback(third));
        assertEquals(1, effects.get());
    }

    @Test void nestedDirectStartCannotSupplyOuterPlaybackEvidence() {
        Object task = new Object();
        attempt("a", task, () -> ExecutionStartObservation.start(task,
                () -> playback(task), effects::incrementAndGet));
        assertEquals(0, effects.get());
    }

    @Test void independentNestedRegistrationDoesNotOverwriteOuterFrame() {
        Object outer = new Object(), inner = new Object();
        attempt("a", outer, () -> {
            ExecutionStartObservation.playbackReturned(outer, 0);
            attempt("b", inner, () -> playback(inner));
            assertEquals(1, effects.get());
            ExecutionStartObservation.playbackReturned(outer, 1);
        });
        assertEquals(2, effects.get());
    }

    @Test void noLongerAdoptedAndStandaloneStartsDoNotCommit() {
        Object task = new Object();
        ExecutionStartObservation.start(task, () -> playback(task), effects::incrementAndGet);
        attempt("a", task, () -> {
            playback(task);
            tasks.remove("a"); // simulate a third-party change, not EFPI behavior
        });
        assertEquals(0, effects.get());
    }

    @Test void failedStartIsReportedOnceAndNeverChangesNativeException() {
        Object task = new Object();
        AtomicInteger failures = new AtomicInteger();
        IllegalStateException nativeFailure = new IllegalStateException("native");
        IllegalStateException caught = assertThrows(IllegalStateException.class,
                () -> ExecutionStartObservation.register(task, () -> {
                    insert("a", task);
                    ExecutionStartObservation.start(task, () -> {
                        throw nativeFailure;
                    }, effects::incrementAndGet, failures::incrementAndGet);
                }));
        assertSame(nativeFailure, caught);
        assertEquals(1, failures.get());
        assertEquals(0, effects.get());
    }

    @Test void duplicateAndIncompleteStartReportFailureButSuccessDoesNot() {
        AtomicInteger failures = new AtomicInteger();
        Object first = new Object(), duplicate = new Object(), incomplete = new Object();
        for (Object task : new Object[]{first, duplicate, incomplete}) {
            ExecutionStartObservation.register(task, () -> {
                insert(task == incomplete ? "b" : "a", task);
                ExecutionStartObservation.start(task, () -> {
                    if (task != incomplete) playback(task);
                }, effects::incrementAndGet, failures::incrementAndGet);
            });
        }
        assertEquals(1, effects.get());
        assertEquals(2, failures.get());
    }

    @Test void wrongOrderAndWrongTaskAreNotEvidence() {
        Object task = new Object(), other = new Object();
        attempt("a", task, () -> {
            playback(other);
            ExecutionStartObservation.playbackReturned(task, 1);
            ExecutionStartObservation.playbackReturned(task, 0);
        });
        assertEquals(0, effects.get());
    }

    @Test void handoffRequiresExactNewRegistrationAndLiveNativeMapEntry() {
        Object outer = new Object(), inner = new Object(), duplicate = new Object();
        assertFalse(ExecutionStartObservation.registeredHere(outer, "a"));
        ExecutionStartObservation.register(outer, () -> {
            assertFalse(ExecutionStartObservation.registeredHere(outer, "a"));
            insert("a", outer);
            assertTrue(ExecutionStartObservation.registeredHere(outer, "a"));
            assertFalse(ExecutionStartObservation.registeredHere(outer, "b"));
            ExecutionStartObservation.register(duplicate, () -> {
                insert("a", duplicate);
                assertFalse(ExecutionStartObservation.registeredHere(duplicate, "a"));
                assertTrue(ExecutionStartObservation.registeredHere(outer, "a"));
            });
            ExecutionStartObservation.register(inner, () -> {
                insert("b", inner);
                assertTrue(ExecutionStartObservation.registeredHere(inner, "b"));
                assertTrue(ExecutionStartObservation.registeredHere(outer, "a"));
                tasks.put("a", duplicate);
                assertFalse(ExecutionStartObservation.registeredHere(outer, "a"));
            });
            assertFalse(ExecutionStartObservation.registeredHere(inner, "b"));
        });
        assertFalse(ExecutionStartObservation.registeredHere(outer, "a"));
    }
    @Test void preStartRunsOnceBeforeNativePlaybackOnlyForNewAdoption() {
        Object first = new Object(), duplicate = new Object();
        AtomicInteger before = new AtomicInteger();
        ExecutionStartObservation.register(first, () -> {
            insert("ride", first);
            ExecutionStartObservation.start(first, () -> {
                assertEquals(1, before.get());
                ExecutionStartObservation.start(first, () -> playback(first), () -> {}, () -> {}, before::incrementAndGet);
                playback(first);
            }, effects::incrementAndGet, () -> {}, before::incrementAndGet);
        });
        ExecutionStartObservation.register(duplicate, () -> {
            insert("ride", duplicate);
            ExecutionStartObservation.start(duplicate, () -> playback(duplicate),
                    effects::incrementAndGet, () -> {}, before::incrementAndGet);
        });
        ExecutionStartObservation.start(new Object(), () -> {}, () -> {}, () -> {}, before::incrementAndGet);
        assertEquals(1, before.get());
    }
}


