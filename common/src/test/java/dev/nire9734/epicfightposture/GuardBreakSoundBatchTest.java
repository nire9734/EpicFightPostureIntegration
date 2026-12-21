package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuardBreakSoundBatchTest {
    @Test void selectsBossOnlyFromPositiveEvidence() {
        assertFalse(GuardBreakSoundBatch.isBoss(false, false, false));
        assertTrue(GuardBreakSoundBatch.isBoss(true, false, false));
        assertTrue(GuardBreakSoundBatch.isBoss(false, true, false));
        assertTrue(GuardBreakSoundBatch.isBoss(false, false, true));
        assertTrue(GuardBreakSoundBatch.isBoss(true, true, true));
    }

    @Test void confirmedBreakQueuesOnceAndDrainDoesNotRepeat() {
        var batch = new GuardBreakSoundBatch<Object>();
        Object mob = new Object();
        batch.confirm(mob, true);
        batch.confirm(mob, false);
        var sounds = batch.drain();
        assertEquals(1, sounds.size());
        assertEquals(Boolean.TRUE, sounds.get(mob));
        assertTrue(batch.drain().isEmpty());
    }

    @Test void nativeSoundBeforeConfirmationSuppressesOnlySameMob() {
        var batch = new GuardBreakSoundBatch<Object>();
        Object mob = new Object(), other = new Object();
        batch.observeNative(mob);
        batch.confirm(mob, true);
        batch.confirm(other, false);
        var sounds = batch.drain();
        assertFalse(sounds.containsKey(mob));
        assertEquals(Boolean.FALSE, sounds.get(other));
    }

    @Test void nativeSoundAfterConfirmationSuppressesFallbackAndExpires() {
        var batch = new GuardBreakSoundBatch<Object>();
        Object mob = new Object();
        batch.confirm(mob, true);
        batch.observeNative(mob);
        assertTrue(batch.drain().isEmpty());
        batch.confirm(mob, true);
        assertEquals(Boolean.TRUE, batch.drain().get(mob));
    }

    @Test void nativeOnlyNeverCreatesFallback() {
        var batch = new GuardBreakSoundBatch<Object>();
        batch.observeNative(new Object());
        assertTrue(batch.drain().isEmpty());
    }

    @Test void identityNotEqualityOrPositionDeterminesOwner() {
        var batch = new GuardBreakSoundBatch<String>();
        String a = new String("same"), b = new String("same");
        batch.observeNative(a);
        batch.confirm(b, false);
        var sounds = batch.drain();
        assertFalse(sounds.containsKey(a));
        assertEquals(Boolean.FALSE, sounds.get(b));
    }
}
