package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drives the shared Posture flow through a fake loader host. */
class PostureEngineTest {
    private static final PostureSettings DEFAULTS = new PostureSettings(
            0.22F, 0.10F, 0.5F, 2.0F, 300, 0.02F, false, 0.25F, 0.0F);

    static final class Mob {
        boolean alive = true;
        float health = 20.0F;
        float maxHealth = 20.0F;
        int tick;
        boolean blacklisted;
        boolean retainConfirmed;
        boolean eligible = true;
        boolean executing;
        boolean activeTask;
        boolean confirmedTaskAbsent;
        boolean independentExecutionPlayback;
        boolean independentExecutionStalled;
        boolean executionVictimAnimationActive;
        boolean executionExecutorAnimationActive;
        boolean neutralizeSucceeds = true;
        boolean neutralizeActive;
        boolean neutralizeStalled;
        boolean neutralizeEnded;
        boolean usingItem = true;
    }

    static final class FakeHost implements PostureHost<Mob> {
        PostureSettings settings = DEFAULTS;
        float attackMultiplier = 1.0F;
        final List<String> events = new ArrayList<>();
        int syncs;
        int removals;
        Runnable stopCallback;
        Runnable neutralizeCallback;
        Object confirmedGeneration;
        Object releasedGeneration;
        int controlConfirmations, controlReleases;
        @Override public GuardBreakPlayback.Sample neutralizeControlSample(Mob m) {
            return m.neutralizeActive ? new GuardBreakPlayback.Sample(m, 1, m, false, true, 0F, 2F, false)
                    : GuardBreakPlayback.Sample.inactive();
        }
        @Override public void guardBreakConfirmed(Mob m, Object generation) {
            confirmedGeneration = generation;
            controlConfirmations++;
        }
        @Override public void guardBreakReleased(Mob m, Object generation) {
            releasedGeneration = generation;
            controlReleases++;
        }

        @Override public boolean isServerEntity(Mob m) { return true; }
        @Override public boolean isAlive(Mob m) { return m.alive; }
        @Override public float health(Mob m) { return m.health; }
        @Override public int tickCount(Mob m) { return m.tick; }
        @Override public int entityId(Mob m) { return 1; }
        @Override public boolean isBlacklisted(Mob m) { return m.blacklisted; }
        @Override public boolean retainConfirmedExecutionWhileExcluded(Mob m) { return m.retainConfirmed; }
        @Override public boolean isEligible(Mob m) { return m.eligible && !m.blacklisted && m.alive; }
        @Override public boolean isExecuting(Mob m) { return m.executing; }
        @Override public boolean hasActiveExecutionTask(Mob m) { return m.activeTask; }
        @Override public boolean hasConfirmedAbsentExecutionTask(Mob m) { return m.confirmedTaskAbsent; }
        @Override public boolean hasIndependentExecutionPlayback(Mob m) { return m.independentExecutionPlayback; }
        @Override public NeutralizeWatchdog.Sample independentExecutionSample(Mob m) {
            if (!m.independentExecutionPlayback) return NeutralizeWatchdog.Sample.inactive();
            return new NeutralizeWatchdog.Sample(true, false, "external", m.independentExecutionStalled ? 0F : m.tick / 20F, 120F, false);
        }
        @Override public boolean isExecutionVictimAnimationActive(Mob m) { return m.executionVictimAnimationActive; }
        @Override public boolean isExecutionPlaybackActive(Mob m) {
            return m.executionVictimAnimationActive || m.executionExecutorAnimationActive;
        }
        @Override public PostureInputs liveInputs(Mob m) {
            return PostureInputs.of(m.maxHealth, 0.0F, 0.0F, PostureTuning.MINIMUM_POSTURE, true);
        }
        @Override public float innateEffectiveHealth(Mob m) {
            return PostureBalance.referenceEffectiveHealth(m.maxHealth, 0.0F, 0.0F);
        }
        @Override public void stopUsingItem(Mob m) {
            m.usingItem = false;
            Runnable callback = stopCallback; stopCallback = null;
            if (callback != null) callback.run();
        }
        @Override public NeutralizeResult applyNeutralize(Mob m) {
            Runnable callback = neutralizeCallback; neutralizeCallback = null;
            if (callback != null) callback.run();
            m.neutralizeActive = m.neutralizeSucceeds;
            return m.neutralizeSucceeds ? NeutralizeResult.success() : NeutralizeResult.failure("STUN_NOT_APPLIED");
        }
        @Override public boolean isNeutralizeActive(Mob m) { return m.neutralizeActive; }
        @Override public boolean isNeutralizeActiveForOwnership(Mob m) {
            return m.neutralizeActive && !m.neutralizeEnded;
        }
        @Override public NeutralizeWatchdog.Sample neutralizeSample(Mob m) {
            return m.neutralizeActive ? new NeutralizeWatchdog.Sample(true, false, "clip",
                    m.neutralizeStalled ? 0F : m.tick * .01F, 1000F, false) : NeutralizeWatchdog.Sample.inactive();
        }
        @Override public void syncNow(Mob m) { syncs++; }
        @Override public void syncRemove(Mob m) { removals++; }
        @Override public void observeExecution(Mob m, String stage) { events.add("execution:" + stage); }
        @Override public void observeGuardBreak(Mob m, boolean active, String reason) {
            events.add("break:" + active + ":" + reason);
        }
        @Override public PostureSettings settings() { return settings; }
        @Override public float attackCoefficient(Mob m) { return PostureTuning.BASE_ATTACK_POSTURE_COEFFICIENT * attackMultiplier; }
        @Override public float parryMultiplier(Mob m) { return 1.0F; }
    }

    private FakeHost host;
    private PostureEngine<Mob> engine;
    private Mob mob;

    @BeforeEach
    void setUp() {
        host = new FakeHost();
        engine = new PostureEngine<>(host);
        mob = new Mob();
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            mob.tick++;
            engine.tick(mob);
        }
    }

    private PostureRuntimeState state() {
        return engine.stateForTests(mob);
    }

    /** Removes the whole bar with a direct hit at Impact 3. */
    private void breakWithHits() {
        for (int i = 0; i < 20 && (state() == null || state().postureState == PostureState.NORMAL); i++) {
            engine.applyAttack(mob, 20.0F, 20.0F, 20.0F, 3.0F);
        }
    }

    private void assertThirtyTickRecovery() {
        assertEquals(30, PostureTuning.BREAK_RECOVERY_TICKS);
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertEquals(0.0F, state().current);
        assertEquals(30, state().recoveryTicksRemaining);
        tick(15);
        float half = state().max / 2.0F;
        assertEquals(half, state().current, 1.0E-5F);
        assertFalse(engine.acceptsAttack(mob));
        engine.applyAttack(mob, 20.0F, 20.0F, 20.0F, 3.0F);
        engine.onParried(mob, false);
        assertEquals(half, state().current, 1.0E-5F);
        tick(14);
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertFalse(engine.acceptsAttack(mob));
        assertEquals(state().max * 29.0F / 30.0F, state().current, 1.0E-5F);
        tick(1);
        assertEquals(PostureState.NORMAL, state().postureState);
        assertEquals(state().max, state().current, 1.0E-5F);
        assertTrue(engine.acceptsAttack(mob));
    }

    @Test
    void activeTaskSuppressesAllMobPressureWithoutAdoptingOrAllocating() {
        mob.activeTask = true;
        host.attackMultiplier = 100.0F;
        assertFalse(engine.acceptsAttack(mob));
        engine.applyAttack(mob, 20F, 20F, 20F, 100F);
        engine.onParried(mob, false);
        engine.onGuarded(mob, false);
        assertNull(state());
        assertTrue(mob.usingItem);
        assertFalse(host.events.contains("execution:CONFIRMED"));
        mob.activeTask = false;
        breakWithHits();
        assertEquals(PostureState.BROKEN, state().postureState);
        assertEquals(1, state().completedBreaks);
    }

    @Test
    void realTaskKeepsExistingBrokenRenderGrantWithoutConfirming() {
        breakWithHits();
        mob.activeTask = true;
        mob.neutralizeActive = false;
        tick(200);
        assertEquals(PostureState.BROKEN, state().postureState);
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        assertFalse(host.events.contains("execution:CONFIRMED"));
        mob.activeTask = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void executionConfirmationInsideBreakCallbacksCannotBeOverwritten() {
        host.stopCallback = () -> engine.onExecutionConfirmed(mob);
        breakWithHits();
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0, state().completedBreaks);
        assertFalse(mob.neutralizeActive);
        mob = new Mob();
        host.neutralizeCallback = () -> engine.onExecutionConfirmed(mob);
        breakWithHits();
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0, state().completedBreaks);
    }

    @Test
    void taskStartingDuringBreakRestoresUnconfirmedNormalBar() {
        host.stopCallback = () -> mob.activeTask = true;
        breakWithHits();
        assertEquals(PostureState.NORMAL, state().postureState);
        assertTrue(state().current > 0F);
        assertEquals(0, state().completedBreaks);
        assertFalse(mob.neutralizeActive);
    }

    @Test
    void externalExecutionArbitrationRequiresConfirmedActiveOwnedBreak() {
        assertFalse(engine.ownsActiveGuardBreak(null));
        mob.neutralizeActive = true; // native break with no EFPI state
        assertFalse(engine.ownsActiveGuardBreak(mob));
        assertFalse(engine.hasState(mob));
        mob.neutralizeActive = false;
        engine.applyAttack(mob, 20F, 20F, 1F, 3F);
        mob.neutralizeActive = true; // native break with ordinary posture damage
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.neutralizeActive = false;
        breakWithHits();
        assertTrue(engine.ownsActiveGuardBreak(mob));
        // Execution-state branch may retain BROKEN for the render grant.
        // That must not count as an active EFPI guard-break window.
        mob.activeTask = true;
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.activeTask = false;
        mob.independentExecutionPlayback = true;
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.independentExecutionPlayback = false;
        mob.executing = true;
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.executing = false;
        int syncs = host.syncs;
        int events = host.events.size();
        assertTrue(engine.ownsActiveGuardBreak(mob));
        assertEquals(syncs, host.syncs);
        assertEquals(events, host.events.size());
        mob.blacklisted = true;
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.blacklisted = false;
        mob.alive = false;
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.alive = true;
        mob.neutralizeEnded = true; // current animation reference may still identify a break
        assertFalse(engine.ownsActiveGuardBreak(mob));
        mob.neutralizeEnded = false;
        mob.neutralizeActive = false; // before next tick
        assertFalse(engine.ownsActiveGuardBreak(mob));
        tick(1);
        mob.neutralizeActive = true; // unrelated native break during recovery
        assertFalse(engine.ownsActiveGuardBreak(mob));
        engine.forget(mob, false);
        assertFalse(engine.ownsActiveGuardBreak(mob));
    }

    @Test
    void externalExecutionArbitrationExcludesFailedBreakAndConfirmedExecution() {
        mob.neutralizeSucceeds = false;
        breakWithHits();
        assertFalse(engine.ownsActiveGuardBreak(mob));
        engine.forget(mob, false);
        mob.neutralizeSucceeds = true;
        breakWithHits();
        assertTrue(engine.ownsActiveGuardBreak(mob));
        engine.onExecutionConfirmed(mob);
        assertFalse(engine.ownsActiveGuardBreak(mob));
    }

    @Test
    void attackReducesPostureAndSynchronizes() {
        engine.applyAttack(mob, 20.0F, 20.0F, 4.0F, 3.0F);
        assertNotNull(state());
        assertTrue(state().current < state().max);
        assertEquals(PostureState.NORMAL, state().postureState);
        assertEquals(1, host.syncs);
    }

    @Test
    void zeroPostureBreaksIntoNeutralizeThenRecovers() {
        breakWithHits();
        assertEquals(PostureState.BROKEN, state().postureState);
        assertEquals(1, state().completedBreaks);
        assertFalse(mob.usingItem, "a guard break interrupts item use");
        assertTrue(host.events.contains("break:true:none"));

        tick(5);
        assertEquals(PostureState.BROKEN, state().postureState, "stays broken while NEUTRALIZE plays");

        mob.neutralizeActive = false;
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertThirtyTickRecovery();
        assertTrue(engine.hasState(mob), "break resistance is kept after recovery");
    }

    @Test
    void stalledOrdinaryBreakRecoversWithoutNativeAnimationMutation() {
        breakWithHits();
        mob.neutralizeStalled = true;
        tick(NeutralizeWatchdog.MAX_NO_PROGRESS_TICKS);
        assertEquals(PostureState.BROKEN, state().postureState);
        tick(1);
        assertTrue(host.events.contains("execution:BROKEN_STALLED"));
        assertTrue(mob.neutralizeActive);
        assertThirtyTickRecovery();
    }

    @Test
    void confirmedExecutionAtWatchdogBoundaryTakesPriority() {
        breakWithHits();
        mob.neutralizeStalled = true;
        tick(NeutralizeWatchdog.MAX_NO_PROGRESS_TICKS);
        mob.executing = true;
        engine.onExecutionConfirmed(mob);
        tick(1);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertFalse(host.events.contains("execution:BROKEN_STALLED"));
        mob.executing = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void rejectedNeutralizeRecoversWithoutCountingABreak() {
        mob.neutralizeSucceeds = false;
        breakWithHits();
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertEquals(0, state().completedBreaks);
        assertTrue(host.events.contains("break:false:STUN_NOT_APPLIED"));
        assertThirtyTickRecovery();
    }

    @Test
    void lockedStatesIgnoreFurtherDamage() {
        breakWithHits();
        float before = state().current;
        engine.applyAttack(mob, 20.0F, 20.0F, 20.0F, 3.0F);
        assertEquals(before, state().current);
        assertEquals(1, state().completedBreaks);
    }

    @Test
    void executionIsConfirmedAndRecoversAfterItEnds() {
        breakWithHits();
        engine.onExecutionConfirmed(mob);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertTrue(host.events.contains("execution:STARTED"));

        mob.executing = true;
        tick(1);
        assertTrue(host.events.contains("execution:CONFIRMED"));
        assertEquals(PostureState.EXECUTING, state().postureState);

        mob.executing = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void victimAnimationOutlastingTaskDelaysRecoveryUntilItEnds() {
        breakWithHits();
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.executionVictimAnimationActive = true;
        tick(10);
        mob.executing = false;
        tick(27);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0.0F, state().current);
        assertFalse(engine.acceptsAttack(mob));
        assertTrue(engine.snapshot(mob, false).broken());
        mob.executionVictimAnimationActive = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void independentExecutionRejectsDamageWithoutCeOwnershipOrStateAllocation() {
        mob.independentExecutionPlayback = true;
        assertFalse(engine.acceptsAttack(mob));
        engine.applyAttack(mob, 100F, 100F, 99F, 100F);
        engine.onParried(mob, false);
        engine.onGuarded(mob, false);
        assertFalse(engine.hasState(mob));
        mob.independentExecutionPlayback = false;
        assertTrue(engine.acceptsAttack(mob));
    }

    @Test
    void independentExecutionAfterOrdinaryBreakCannotBeBrokenAgain() {
        breakWithHits();
        mob.independentExecutionPlayback = true;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        mob.neutralizeActive = false;
        tick(1);
        tick(130);
        assertEquals(PostureState.BROKEN, state().postureState);
        assertTrue(engine.snapshot(mob, false).broken());
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        float before = state().current;
        host.attackMultiplier = 100F;
        assertFalse(engine.acceptsAttack(mob));
        engine.applyAttack(mob, 100F, 100F, 99F, 100F);
        engine.onParried(mob, false);
        engine.onGuarded(mob, false);
        assertEquals(before, state().current);
        assertEquals(PostureState.BROKEN, state().postureState);
        mob.independentExecutionPlayback = false;
        tick(1);
        assertThirtyTickRecovery();
        assertTrue(engine.acceptsAttack(mob));
        breakWithHits();
        assertEquals(PostureState.BROKEN, state().postureState);
    }

    @Test
    void stalledIndependentPlaybackReleasesRenderGrantWithoutAuthorizingDamage() {
        breakWithHits();
        mob.independentExecutionPlayback = true;
        mob.independentExecutionStalled = true;
        mob.neutralizeActive = false;
        tick(201);
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertFalse(engine.snapshot(mob, false).broken());
        tick(30);
        assertFalse(engine.acceptsAttack(mob));
        mob.independentExecutionPlayback = false;
        assertTrue(engine.acceptsAttack(mob));
    }

    @Test
    void executorPlaybackOutlastingTaskAndVictimProtectsAgainstRepeatedBreak() {
        breakWithHits();
        engine.onExecutionConfirmed(mob);
        mob.activeTask = true;
        mob.executionExecutorAnimationActive = true;
        tick(10);
        mob.activeTask = false;
        tick(35);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertFalse(engine.acceptsAttack(mob));
        engine.applyAttack(mob, 100F, 100F, 99F, 100F);
        engine.onParried(mob, false);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0F, state().current);
        mob.executionExecutorAnimationActive = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void stalledVictimAnimationCannotLockPostureIndefinitely() {
        breakWithHits();
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.executionVictimAnimationActive = true;
        tick(200);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0, state().postExecutionAnimationWaitTicks);
        mob.executing = false;
        assertEquals(100, PostureTuning.MAX_POST_EXECUTION_ANIMATION_WAIT_TICKS);
        tick(99);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0.0F, state().current);
        assertFalse(engine.acceptsAttack(mob));
        tick(1);
        assertTrue(host.events.contains("execution:VICTIM_ANIMATION_TIMEOUT"));
        assertThirtyTickRecovery();
        tick(200);
        assertEquals(PostureState.NORMAL, state().postureState);
        assertTrue(engine.acceptsAttack(mob));
        assertEquals(1, state().completedBreaks);
    }

    @Test
    void renewedExecutionTaskResetsPostTaskAnimationWait() {
        breakWithHits();
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.executionVictimAnimationActive = true;
        tick(1);
        mob.executing = false;
        tick(99);
        assertEquals(99, state().postExecutionAnimationWaitTicks);
        mob.executing = true;
        tick(1);
        assertEquals(0, state().postExecutionAnimationWaitTicks);
        mob.executing = false;
        tick(99);
        assertEquals(PostureState.EXECUTING, state().postureState);
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void victimAnimationEndingBeforeTaskStillWaitsForTask() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.executionVictimAnimationActive = true;
        tick(1);
        mob.executionVictimAnimationActive = false;
        tick(35);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0.0F, state().current);
        mob.executing = false;
        tick(1);
        assertThirtyTickRecovery();
    }

    @Test
    void uuidAloneDoesNotConfirmBrokenMob() {
        breakWithHits();
        mob.executing = true;
        tick(1);
        assertEquals(PostureState.BROKEN, state().postureState);
        assertFalse(host.events.contains("execution:CONFIRMED"));
        mob.neutralizeActive = false;
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
    }

    @Test
    void unconfirmedExecutionLeavesExistingPostureAndItemUseIntact() {
        engine.applyAttack(mob, 20.0F, 20.0F, 4.0F, 3.0F);
        float before = state().current;
        mob.executing = true;
        assertEquals(PostureState.NORMAL, state().postureState);
        assertEquals(before, state().current);
        assertTrue(mob.usingItem);
        assertFalse(host.events.contains("execution:STARTED"));
    }

    @Test
    void assassinationOfAnUnhurtMobCreatesItsState() {
        assertFalse(engine.hasState(mob));
        engine.onExecutionConfirmed(mob);
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertEquals(0.0F, state().current);
    }

    @Test
    void survivingAssassinationUsesTheSameThirtyTickRecovery() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        tick(10);
        assertEquals(0.0F, state().current);
        assertEquals(PostureState.EXECUTING, state().postureState);
        mob.executing = false;
        tick(1);
        assertThirtyTickRecovery();
        assertEquals(0, state().completedBreaks);
    }

    @Test
    void deathForgetsTheStateUnlessAConfirmedExecutionIsRunning() {
        engine.onExecutionConfirmed(mob);
        mob.alive = false;
        mob.health = 0.0F;
        mob.executing = true;
        tick(1);
        assertTrue(engine.hasState(mob), "an execution may outlive the killing blow");

        mob.executing = false;
        tick(1);
        assertFalse(engine.hasState(mob));
        assertEquals(1, host.removals);
    }

    @Test
    void blacklistingDropsTheState() {
        engine.applyAttack(mob, 20.0F, 20.0F, 4.0F, 3.0F);
        mob.blacklisted = true;
        tick(1);
        assertFalse(engine.hasState(mob));
        assertEquals(1, host.removals);
        assertNull(engine.snapshot(mob, true));
    }

    @Test
    void fullyRegeneratedUnbrokenStateIsReleased() {
        host.settings = new PostureSettings(0.22F, 0.10F, 0.5F, 2.0F, 0, 1.0F, false, 0.25F, 0.0F);
        engine.applyAttack(mob, 20.0F, 20.0F, 2.0F, 3.0F);
        assertTrue(engine.hasState(mob));
        int syncsBefore = host.syncs;
        tick(40);
        assertFalse(engine.hasState(mob));
        assertTrue(host.syncs > syncsBefore, "a final full snapshot was sent");
    }

    @Test
    void parryAppliesAndProjectileDefenseIsOffByDefault() {
        engine.onParried(mob, true);
        assertFalse(engine.hasState(mob) && state().current < state().max, "projectile parry: none by default");

        engine.onParried(mob, false);
        assertTrue(state().current < state().max);
    }

    @Test
    void parryReportsOnlyTheNewConfirmedBreak() {
        assertFalse(engine.onParriedAndReportBreak(mob, true));
        assertFalse(engine.onParriedAndReportBreak(mob, false));
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        int attempts = 0;
        while (state().postureState == PostureState.NORMAL && attempts++ < 30) {
            boolean confirmed = engine.onParriedAndReportBreak(mob, false);
            assertEquals(state().postureState == PostureState.BROKEN, confirmed);
        }
        assertEquals(PostureState.BROKEN, state().postureState);
        assertEquals(1, state().completedBreaks);
        assertTrue(engine.hasActiveConfirmedBreak(mob));
        int syncs = host.syncs;
        assertFalse(engine.onParriedAndReportBreak(mob, false));
        assertEquals(syncs, host.syncs);
        assertEquals(1, state().completedBreaks);
        mob.neutralizeActive = false;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
    }

    @Test
    void rejectedParryBreakNeverReportsSuccess() {
        mob.neutralizeSucceeds = false;
        for (int i = 0; i < 30; i++) assertFalse(engine.onParriedAndReportBreak(mob, false));
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertEquals(0, state().completedBreaks);
        assertFalse(engine.hasActiveConfirmedBreak(mob));
    }

    @Test
    void foreignNativeBreakAndIneligibleMobNeverGiveReceipt() {
        mob.neutralizeActive = true;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        assertFalse(engine.onParriedAndReportBreak(mob, false));
        mob.eligible = false;
        for (int i = 0; i < 30; i++) assertFalse(engine.onParriedAndReportBreak(mob, false));
        assertFalse(engine.hasActiveConfirmedBreak(mob));
    }

    @Test
    void ownedBreakRevalidationRejectsExecutionAndExcludedOrDeadEntity() {
        breakWithHits();
        assertTrue(engine.hasActiveConfirmedBreak(mob));
        // Direct-hit-owned break alone does not yield a receipt to a later parry.
        assertFalse(engine.onParriedAndReportBreak(mob, false));
        mob.executing = true;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        mob.executing = false;
        mob.blacklisted = true;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        mob.blacklisted = false;
        mob.alive = false;
        assertFalse(engine.hasActiveConfirmedBreak(mob));
    }

    @Test
    void normalGuardOnlyWhenEnabled() {
        engine.onGuarded(mob, false);
        assertFalse(engine.hasState(mob), "no guard Posture while the setting is disabled");

        host.settings = new PostureSettings(0.22F, 0.10F, 0.5F, 2.0F, 300, 0.02F, true, 0.25F, 0.0F);
        engine.onGuarded(mob, false);
        assertTrue(state().current < state().max);
    }

    @Test
    void unconfirmedTaskCannotRetainDeadBrokenStateOrHud() {
        breakWithHits();
        mob.executing = true;
        mob.alive = false;
        mob.health = 0F;
        assertNull(engine.snapshot(mob, true));
        tick(1);
        assertFalse(engine.hasState(mob));
        assertEquals(1, host.removals);
    }

    @Test
    void temporaryRigRevalidationRetainsOnlyPreviouslyConfirmedExecution() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.blacklisted = true;
        mob.retainConfirmed = true;
        tick(20);
        assertTrue(engine.hasState(mob));
        assertNotNull(engine.snapshot(mob, false));
        assertEquals(PostureState.EXECUTING, state().postureState);
        assertFalse(engine.acceptsAttack(mob));
        mob.executing = false;
        mob.executionVictimAnimationActive = true;
        tick(99);
        assertEquals(PostureState.EXECUTING, state().postureState);
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
        mob.blacklisted = false;
        tick(30);
        assertEquals(PostureState.NORMAL, state().postureState);
    }

    @Test
    void temporaryRigRevalidationDoesNotPromoteOrdinaryBreak() {
        breakWithHits();
        mob.blacklisted = true;
        mob.retainConfirmed = true;
        mob.executing = true;
        tick(1);
        assertFalse(engine.hasState(mob));
    }

    @Test
    void leavingDuringConfirmedExecutionDropsOnlyEfpiState() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        engine.forget(mob, false);
        assertFalse(engine.hasState(mob));
        assertTrue(mob.executing);
        assertEquals(0, host.removals);
    }

    @Test
    void ineligibleOrDeadEntitiesAreIgnored() {
        mob.eligible = false;
        engine.applyAttack(mob, 20.0F, 20.0F, 4.0F, 3.0F);
        engine.onParried(mob, false);
        engine.onExecutionConfirmed(mob);
        assertFalse(engine.hasState(mob));

        mob.eligible = true;
        mob.health = 0.0F;
        engine.applyAttack(mob, 20.0F, 20.0F, 4.0F, 3.0F);
        assertFalse(engine.hasState(mob));
    }

    @Test
    void snapshotsReportPristineExistingAndDeadStates() {
        PostureEngine.SyncState pristine = engine.snapshot(mob, true);
        assertNotNull(pristine);
        assertEquals(pristine.max(), pristine.current());
        assertFalse(engine.hasState(mob), "a pristine snapshot allocates no state");
        assertNull(engine.snapshot(mob, false));

        engine.onExecutionConfirmed(mob);
        mob.alive = false;
        mob.health = 0.0F;
        PostureEngine.SyncState dead = engine.snapshot(mob, true);
        assertNotNull(dead, "a viewer joining mid-execution still sees the state");
        assertTrue(dead.broken());
    }

    @Test
    void debugBreakUsesNormalGuardBreakWithoutHealthLossOrAttackDamage() {
        host.attackMultiplier = 0.0F;
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        assertEquals(20.0F, mob.health);
        assertFalse(mob.usingItem);
        assertEquals(0.0F, state().current);
        assertEquals(PostureState.BROKEN, state().postureState);
        assertEquals(1, state().completedBreaks);
        assertTrue(engine.hasActiveConfirmedBreak(mob));
        assertEquals(List.of("break:true:none"), host.events);
        assertEquals(1, host.syncs);
        assertEquals(PostureEngine.DebugBreakResult.ALREADY_BROKEN, engine.debugBreak(mob));
        assertEquals(1, state().completedBreaks);
        assertEquals(1, host.syncs);
        mob.neutralizeActive = false;
        tick(1);
        assertEquals(PostureEngine.DebugBreakResult.RECOVERING, engine.debugBreak(mob));
        tick(30);
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        assertEquals(2, state().completedBreaks);
    }

    @Test
    void debugBreakRefusesInvalidAndExternallyOwnedTargetsWithoutState() {
        mob.alive = false;
        assertEquals(PostureEngine.DebugBreakResult.NOT_ALIVE, engine.debugBreak(mob));
        mob.alive = true;
        mob.health = 0;
        assertEquals(PostureEngine.DebugBreakResult.NOT_ALIVE, engine.debugBreak(mob));
        mob.health = 20;
        mob.eligible = false;
        assertEquals(PostureEngine.DebugBreakResult.UNSUPPORTED, engine.debugBreak(mob));
        mob.eligible = true;
        mob.blacklisted = true;
        assertEquals(PostureEngine.DebugBreakResult.UNSUPPORTED, engine.debugBreak(mob));
        mob.blacklisted = false;
        mob.executing = true;
        assertEquals(PostureEngine.DebugBreakResult.EXECUTING, engine.debugBreak(mob));
        mob.executing = false;
        mob.activeTask = true;
        assertEquals(PostureEngine.DebugBreakResult.EXECUTING, engine.debugBreak(mob));
        mob.activeTask = false;
        mob.independentExecutionPlayback = true;
        assertEquals(PostureEngine.DebugBreakResult.EXECUTING, engine.debugBreak(mob));
        mob.independentExecutionPlayback = false;
        mob.executionVictimAnimationActive = true;
        assertEquals(PostureEngine.DebugBreakResult.EXECUTING, engine.debugBreak(mob));
        mob.executionVictimAnimationActive = false;
        mob.neutralizeActive = true;
        assertEquals(PostureEngine.DebugBreakResult.ALREADY_BROKEN, engine.debugBreak(mob));
        assertFalse(engine.hasState(mob));
        assertTrue(mob.usingItem);
        assertEquals(0, host.syncs);
        assertTrue(host.events.isEmpty());
    }

    @Test
    void debugBreakNativeFailureUsesRecoveryAndDoesNotReportSuccess() {
        mob.neutralizeSucceeds = false;
        assertEquals(PostureEngine.DebugBreakResult.BREAK_REJECTED, engine.debugBreak(mob));
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertEquals(0, state().completedBreaks);
        assertEquals(List.of("break:false:STUN_NOT_APPLIED"), host.events);
        assertFalse(engine.hasActiveConfirmedBreak(mob));
        assertEquals(20.0F, mob.health);
    }

    @Test
    void debugBreakInterruptedByExecutionRestoresNormalPool() {
        host.stopCallback = () -> mob.activeTask = true;
        assertEquals(PostureEngine.DebugBreakResult.BREAK_REJECTED, engine.debugBreak(mob));
        assertEquals(PostureState.NORMAL, state().postureState);
        assertEquals(state().max, state().current);
        assertEquals(0, state().regenDelay);
        assertFalse(mob.neutralizeActive);
    }

    @Test
    void acceptsAttackOnlyForUnlockedEligibleEntities() {
        assertTrue(engine.acceptsAttack(mob));
        breakWithHits();
        assertFalse(engine.acceptsAttack(mob));
        Mob ineligible = new Mob();
        ineligible.eligible = false;
        assertFalse(engine.acceptsAttack(ineligible));
    }

    @Test void controlGenerationIsConfirmedAndReleasedOnlyForOwnBreak() {
        mob.neutralizeActive = true;
        assertFalse(engine.ownsGuardBreakGeneration(mob, new Object()));
        mob.neutralizeActive = false;
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        Object first = host.confirmedGeneration;
        assertNotNull(first);
        assertEquals(1, host.controlConfirmations);
        assertTrue(engine.ownsGuardBreakGeneration(mob, first));
        assertTrue(engine.guardBreakControlSample(mob, first).active());
        mob.neutralizeActive = false;
        assertFalse(engine.guardBreakControlSample(mob, first).active());
        tick(1);
        assertEquals(first, host.releasedGeneration);
        assertFalse(engine.ownsGuardBreakGeneration(mob, first));
        assertEquals(1, host.controlReleases);
        tick(PostureTuning.BREAK_RECOVERY_TICKS);
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        assertFalse(first == host.confirmedGeneration);
        assertFalse(engine.ownsGuardBreakGeneration(mob, first));
    }

    @Test void controlGenerationDoesNotAdoptForeignTaskOrRejectedBreak() {
        mob.neutralizeSucceeds = false;
        assertEquals(PostureEngine.DebugBreakResult.BREAK_REJECTED, engine.debugBreak(mob));
        assertEquals(0, host.controlConfirmations);
        tick(PostureTuning.BREAK_RECOVERY_TICKS);
        mob.neutralizeSucceeds = true;
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        Object token = host.confirmedGeneration;
        mob.activeTask = true;
        assertTrue(engine.ownsGuardBreakGeneration(mob, token));
        assertFalse(engine.guardBreakControlSample(mob, token).active());
        engine.onExecutionConfirmed(mob);
        assertFalse(engine.ownsGuardBreakGeneration(mob, token));
        assertEquals(token, host.releasedGeneration);
    }

    @Test void forgettingOrWatchdogReleasesControlGeneration() {
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        Object token = host.confirmedGeneration;
        engine.forget(mob, false);
        assertEquals(token, host.releasedGeneration);
        assertFalse(engine.ownsGuardBreakGeneration(mob, token));
        mob.neutralizeActive = false;
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        token = host.confirmedGeneration;
        mob.neutralizeStalled = true;
        tick(NeutralizeWatchdog.MAX_NO_PROGRESS_TICKS + 1);
        assertEquals(token, host.releasedGeneration);
        assertFalse(engine.ownsGuardBreakGeneration(mob, token));
    }

    @Test void reentrantDebugBreakCannotStartAnotherNativeStun() {
        host.stopCallback = () -> assertEquals(PostureEngine.DebugBreakResult.BREAK_IN_PROGRESS, engine.debugBreak(mob));
        host.neutralizeCallback = () -> assertEquals(PostureEngine.DebugBreakResult.BREAK_IN_PROGRESS, engine.debugBreak(mob));
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        assertEquals(1, host.controlConfirmations);
        assertEquals(1, state().completedBreaks);
        assertFalse(state().breakInProgress);
    }

    @Test void reentrantCombatPressureCannotReenterBreakTransaction() {
        host.stopCallback = () -> engine.onParried(mob, false);
        host.neutralizeCallback = () -> engine.applyAttack(mob, 20, 20, 20, 100);
        assertEquals(PostureEngine.DebugBreakResult.SUCCESS, engine.debugBreak(mob));
        assertEquals(1, host.controlConfirmations);
        assertEquals(1, state().completedBreaks);
    }

    @Test void staleNativeSignalRecoversOnlyAfterProvenRegistryAbsenceAndGrace() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        tick(200);
        assertEquals(PostureState.EXECUTING, state().postureState);
        mob.confirmedTaskAbsent = true;
        tick(PostureTuning.MAX_POST_EXECUTION_ANIMATION_WAIT_TICKS - 1);
        assertEquals(PostureState.EXECUTING, state().postureState);
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
        assertTrue(mob.executing); // EFPI must never clear CE's state.
    }

    @Test void liveTaskOrUnknownRegistryDoesNotConsumeStaleSignalGrace() {
        engine.onExecutionConfirmed(mob);
        mob.executing = true;
        mob.confirmedTaskAbsent = true;
        tick(50);
        mob.activeTask = true;
        tick(200);
        assertEquals(PostureState.EXECUTING, state().postureState);
        mob.activeTask = false;
        mob.confirmedTaskAbsent = false;
        tick(200);
        assertEquals(PostureState.EXECUTING, state().postureState);
        mob.executing = false;
        tick(1);
        assertEquals(PostureState.RECOVERING, state().postureState);
    }
}
