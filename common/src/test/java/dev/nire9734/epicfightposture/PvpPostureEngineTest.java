package dev.nire9734.epicfightposture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PvpPostureEngineTest {
    static final class Fighter {
        float armor, stamina=15, max=15;
        boolean alive=true, stunned, executed, stunEnded;
    }
    static final class Host implements PvpPostureEngine.Host<Fighter> {
        boolean enabled=true, rejectNeutralize;
        public boolean isEnabled(){return enabled;}
        public boolean isAlive(Fighter p){return p.alive;}
        public float maxStamina(Fighter p){return p.max;}
        public float stamina(Fighter p){return p.stamina;}
        public void setStamina(Fighter p,float v){p.stamina=v;}
        public void resetActionTick(Fighter p){}
        public float stunArmor(Fighter p){return p.armor;}
        PvpPostureEngine.Settings settings = PvpPostureEngine.DEFAULT_SETTINGS;
        public PvpPostureEngine.Settings settings(){return settings;}
        public boolean applyNeutralize(Fighter p){if(rejectNeutralize)return false;p.stunned=true;return true;}
        public boolean isGuardBreakActive(Fighter p){return p.stunned;}
        public boolean isGuardBreakPlayingForOwnership(Fighter p){return p.stunned&&!p.stunEnded;}
        public boolean isBeingExecuted(Fighter p){return p.executed;}
    }
    @Test void externalExecutionArbitrationRequiresAdoptedActivePvpBreak(){
        var h=new Host();var e=new PvpPostureEngine<Fighter>(h);var a=new Fighter();
        a.stunned=true;assertFalse(e.ownsActiveGuardBreak(a));
        a.stunned=false;a.stamina=.1F;e.onParried(a,1.8F,false);
        assertFalse(e.ownsActiveGuardBreak(a)); // pending only
        e.tick(a);assertTrue(e.ownsActiveGuardBreak(a));assertEquals(0F,a.stamina);
        h.enabled=false;assertFalse(e.ownsActiveGuardBreak(a));h.enabled=true;
        a.alive=false;assertFalse(e.ownsActiveGuardBreak(a));a.alive=true;
        a.stunEnded=true;assertFalse(e.ownsActiveGuardBreak(a));a.stunEnded=false;
        a.stunned=false;assertFalse(e.ownsActiveGuardBreak(a));
        e.tick(a);a.stunned=true;assertFalse(e.ownsActiveGuardBreak(a));
        e.forget(a);assertFalse(e.ownsActiveGuardBreak(a));
    }
    @Test void externalExecutionArbitrationExcludesPvpExecutionAndExpiredOwnership(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();
        a.stamina=.2F;e.afterGuardPayment(a,.2F,false,true);
        a.stunned=true;assertFalse(e.ownsActiveGuardBreak(a)); // not yet adopted
        e.tick(a);assertTrue(e.ownsActiveGuardBreak(a));
        a.executed=true;assertFalse(e.ownsActiveGuardBreak(a));e.tick(a);
        a.executed=false;assertFalse(e.ownsActiveGuardBreak(a));
        var b=new Fighter();b.stamina=.1F;e.onParried(b,1.8F,false);e.tick(b);
        assertTrue(e.ownsActiveGuardBreak(b));
        for(int i=0;i<PvpPostureEngine.MAX_OWNED_BREAK_TICKS;i++)e.tick(b);
        assertFalse(e.ownsActiveGuardBreak(b));
    }
    @Test void readOnlySnapshotAndEligibilityNeverLockPveRecovery(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();
        assertTrue(e.accepts(a));e.snapshot(a);
        a.stunned=true;assertTrue(e.snapshot(a).broken());assertFalse(e.blocksRegeneration(a));
        a.stunned=false;a.executed=true;e.snapshot(a);assertFalse(e.blocksRegeneration(a));
    }
    @Test void failedNeutralizeReleasesOwnLockWithoutRefilling(){
        var h=new Host();h.rejectNeutralize=true;
        var e=new PvpPostureEngine<Fighter>(h);var a=new Fighter();a.stamina=.1F;
        e.onParried(a,1.8F,false);assertTrue(e.blocksRegeneration(a));
        e.tick(a);assertFalse(a.stunned);assertFalse(e.snapshot(a).broken());
        assertFalse(e.blocksRegeneration(a));assertEquals(0F,a.stamina);
    }
    @Test void cancelledOrOtherResourceGuardDoesNotDrainStamina(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.2F;
        assertFalse(e.afterGuardPayment(a,.2F,false,false));
        assertEquals(.2F,a.stamina);assertFalse(e.blocksRegeneration(a));
        a.stamina=0;assertTrue(e.afterGuardPayment(a,0F,true,false));
        assertFalse(e.blocksRegeneration(a));
    }
    @Test void confirmedNativePvpBreakOwnsRecoveryButRejectedBreakDoesNot(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.2F;
        assertFalse(e.afterGuardPayment(a,.2F,false,true));a.stunned=true;e.tick(a);
        assertTrue(e.blocksRegeneration(a));a.stunned=false;
        for(int i=0;i<100;i++)e.tick(a);
        a.stunned=true;assertFalse(e.blocksRegeneration(a));
        var b=new Fighter();b.stamina=.2F;e.afterGuardPayment(b,.2F,false,true);e.tick(b);
        assertFalse(e.blocksRegeneration(b));assertEquals(0F,b.stamina);
    }
    @Test void guardCostsAndNoDoubleCharge(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();var b=new Fighter();b.armor=15;
        assertEquals(.9F,e.guardCost(b,1.8F,false,false),.001F);
        assertEquals(.72F,e.guardCost(b,1.8F,false,true),.001F);
        float before=b.stamina,cost=e.guardCost(b,1.8F,false,false);b.stamina-=cost;
        assertTrue(e.afterGuardPayment(b,before,true,false));
        e.onGuarded(a,b,1.8F,false,false);
        assertEquals(14.46F,a.stamina,.001F);assertEquals(15-cost,b.stamina,.001F);
        e.onGuarded(a,b,1.8F,false,true);assertEquals(13.92F,a.stamina,.001F);
    }
    @Test void parryBreakAndBoundedWakeupRecovery(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.armor=15;
        for(int i=0;i<18;i++)e.onParried(a,1.8F,false);
        assertEquals(.42F,a.stamina,.001F);
        e.onParried(a,1.8F,false);e.tick(a);assertTrue(a.stunned);assertEquals(0F,a.stamina);
        a.stunned=false;for(int i=0;i<100;i++)e.tick(a);
        assertFalse(e.blocksRegeneration(a));assertEquals(4.5F,a.stamina,.001F);
    }
    @Test void hitsAtWakeupCannotImmediatelyRebreak(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.1F;
        e.onParried(a,1.8F,false);e.tick(a);
        for(int i=0;i<40;i++){
            e.onHit(a,20,20,5,3);e.tick(a);
            assertEquals(0F,a.stamina);assertTrue(e.blocksRegeneration(a));
        }
        a.stunned=false;
        // PostureManager flushes observed damage before PVP.tick.
        e.onHit(a,20,20,5,3);
        assertFalse(e.accepts(a));
        e.tick(a);
        assertEquals(4.5F,a.stamina,.001F);assertFalse(e.blocksRegeneration(a));
        for(int i=0;i<PvpPostureEngine.WAKEUP_PROTECTION_TICKS;i++){
            e.onHit(a,20,20,5,3);e.onParried(a,3,false);
            assertEquals(4.5F,a.stamina,.001F);e.tick(a);
        }
        assertTrue(e.accepts(a));e.onHit(a,20,20,5,3);
        assertTrue(a.stamina<4.5F);
    }
    @Test void guardPaymentUsesNativeCostThroughWakeupProtection() {
        var engine = new PvpPostureEngine<Fighter>(new Host());
        var attacker = new Fighter();
        var defender = new Fighter();
        defender.stamina = .1F;
        engine.onParried(defender, 1.8F, false);
        engine.tick(defender);
        defender.stunned = false;

        assertFalse(engine.replacesGuardCost(attacker, defender, false));
        engine.tick(defender);
        assertEquals(4.5F, defender.stamina, .001F);
        assertEquals(5.25F, engine.guardCost(defender, 7F, false, false), .001F);
        assertFalse(engine.replacesGuardCost(attacker, defender, false));
        assertFalse(engine.afterGuardPayment(defender, 4.5F, false, true));
        assertEquals(4.5F, defender.stamina, .001F);

        for (int tick = 1; tick < PvpPostureEngine.WAKEUP_PROTECTION_TICKS; tick++) {
            engine.tick(defender);
            assertFalse(engine.replacesGuardCost(attacker, defender, false));
        }
        engine.tick(defender);
        assertTrue(engine.replacesGuardCost(attacker, defender, false));
    }

    @Test void nativeGuardBreakAlsoRecoversWithoutRepeatedRefills(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.2F;
        assertFalse(e.afterGuardPayment(a,.2F,false,true));a.stunned=true;e.tick(a);
        a.stunned=false;e.tick(a);assertEquals(4.5F,a.stamina,.001F);
        a.stamina=2F;
        for(int i=0;i<100;i++)e.tick(a);
        assertEquals(2F,a.stamina,.001F);
    }
    @Test void executionNeverReceivesWakeupRefill(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.1F;
        e.onParried(a,1.8F,false);e.tick(a);
        a.executed=true;
        for(int i=0;i<200;i++)e.tick(a);
        assertEquals(0F,a.stamina);assertTrue(e.blocksRegeneration(a));
        a.executed=false;a.stunned=false;e.tick(a);
        assertEquals(0F,a.stamina);assertFalse(e.blocksRegeneration(a));
    }
    @Test void stuckNativeBreakCannotOwnStaminaLockForever(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.1F;
        e.onParried(a,1.8F,false);e.tick(a);
        for(int i=0;i<PvpPostureEngine.MAX_OWNED_BREAK_TICKS;i++)e.tick(a);
        assertEquals(4.5F,a.stamina,.001F);assertFalse(e.blocksRegeneration(a));
        assertFalse(e.accepts(a)); // native animation still owns execution eligibility
        a.stamina=3F;for(int i=0;i<100;i++)e.tick(a);
        assertEquals(3F,a.stamina,.001F);
    }
    @Test void nativeGuardFailureClearsRemainderWithoutReplay(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=.2F;
        assertFalse(e.afterGuardPayment(a,.2F,false,true));
        assertEquals(0F,a.stamina);e.tick(a);assertFalse(a.stunned);
    }
    @Test void exactZeroGuardBreaksButSkillExhaustionDoesNot(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.stamina=0;
        e.tick(a);assertFalse(a.stunned);assertFalse(e.blocksRegeneration(a));
        assertFalse(e.afterGuardPayment(a,.5F,true,false));
        assertTrue(e.blocksRegeneration(a));
    }
    @Test void delayAndDisabledMode(){
        var h=new Host();var e=new PvpPostureEngine<Fighter>(h);var a=new Fighter();e.onParried(a,1.8F,false);
        for(int i=0;i<PvpPostureEngine.DEFAULT_SETTINGS.regenDelayTicks()-1;i++)e.tick(a);assertTrue(e.blocksRegeneration(a));
        e.tick(a);assertFalse(e.blocksRegeneration(a));assertEquals(14.19F,a.stamina,.001F);
        h.enabled=false;assertNull(e.snapshot(a));assertFalse(e.replacesGuardCost(a,new Fighter(),false));
    }
    @Test void nativeBreakSnapshotAndPendingBreakHaveSameDisplay(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();
        a.stunned=true;
        assertTrue(e.snapshot(a).broken());
        assertEquals(15F,e.snapshot(a).current());
        assertFalse(e.accepts(a));
        a.stunned=false;a.stamina=.5F;
        e.onParried(a,1.8F,false);
        assertTrue(e.snapshot(a).broken());
        e.tick(a);
        assertTrue(e.snapshot(a).broken());
        assertEquals(0F,e.snapshot(a).current());
    }
    @Test void highArmorGuardCostsCannotUndercutAttackerWithDefaults(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();var b=new Fighter();
        b.armor=1000F;
        assertEquals(.81F,e.guardCost(b,1.8F,false,false),.001F);
        assertEquals(.648F,e.guardCost(b,1.8F,false,true),.001F);
        for(boolean impactGuard : new boolean[]{false,true}){
            a=new Fighter();b=new Fighter();b.armor=1000F;
            float cost=e.guardCost(b,1.8F,false,impactGuard);
            while(b.stamina>cost){
                float before=b.stamina;b.stamina-=cost;
                assertTrue(e.afterGuardPayment(b,before,true,false));
                e.onGuarded(a,b,1.8F,false,impactGuard);
                assertFalse(e.snapshot(a).broken());
            }
            assertTrue(a.stamina>b.stamina);
            assertFalse(e.afterGuardPayment(b,b.stamina,false,true));
            assertEquals(0F,b.stamina);
            assertTrue(a.stamina>0F);
        }
    }
    @Test void guardArmorCapDoesNotAffectDirectHitMitigation(){
        var e=new PvpPostureEngine<Fighter>(new Host());var b=new Fighter();b.armor=100F;
        e.onHit(b,20F,20F,10F,3F);
        assertEquals(15F-3.75F/(1F+100F/30F),b.stamina,.001F);
    }
    @Test void guardArmorCapCanBeConfigured(){
        var h=new Host();var e=new PvpPostureEngine<Fighter>(h);var b=new Fighter();b.armor=100F;
        var d=PvpPostureEngine.DEFAULT_SETTINGS;
        for(float cap : new float[]{0F,1F}){
            h.settings=new PvpPostureEngine.Settings(d.referenceMax(),d.regenDelayTicks(),d.hitCoefficient(),
                    d.guardAttacker(),d.guardDefender(),d.impactAttacker(),d.impactDefender(),
                    d.parryAttacker(),d.armorDivisor(),cap,d.projectileMultiplier());
            assertEquals(cap==0F?1.35F:1.35F/(1F+100F/30F),e.guardCost(b,1.8F,false,false),.001F);
        }
    }
    @Test void projectileDefaultsKeepNativeGuardAndMaxStaminaScales(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();var b=new Fighter();
        assertFalse(e.replacesGuardCost(a,b,true));b.max=30;b.stamina=30;
        e.onParried(b,1.8F,false);assertEquals(28.38F,b.stamina,.001F);
    }
}
