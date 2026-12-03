package dev.nire9734.epicfightposture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PvpPostureEngineTest {
    static final class Fighter {
        float armor, stamina=15, max=15;
        boolean alive=true, stunned, executed;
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
        public PvpPostureEngine.Settings settings(){return PvpPostureEngine.DEFAULT_SETTINGS;}
        public boolean applyNeutralize(Fighter p){if(rejectNeutralize)return false;p.stunned=true;return true;}
        public boolean isGuardBreakActive(Fighter p){return p.stunned;}
        public boolean isBeingExecuted(Fighter p){return p.executed;}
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
        assertEquals(.7714286F,e.guardCost(b,1.8F,false,false),.001F);
        assertEquals(.4628571F,e.guardCost(b,1.8F,false,true),.001F);
        float before=b.stamina,cost=e.guardCost(b,1.8F,false,false);b.stamina-=cost;
        assertTrue(e.afterGuardPayment(b,before,true,false));
        e.onGuarded(a,b,1.8F,false,false);
        assertEquals(14.46F,a.stamina,.001F);assertEquals(15-cost,b.stamina,.001F);
        e.onGuarded(a,b,1.8F,false,true);assertEquals(13.65F,a.stamina,.001F);
    }
    @Test void parryBreakAndNoFreeRefill(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();a.armor=15;
        for(int i=0;i<9;i++)e.onParried(a,1.8F,false);
        assertEquals(.42F,a.stamina,.001F);
        e.onParried(a,1.8F,false);e.tick(a);assertTrue(a.stunned);assertEquals(0F,a.stamina);
        a.stunned=false;for(int i=0;i<100;i++)e.tick(a);
        assertFalse(e.blocksRegeneration(a));assertEquals(0F,a.stamina);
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
        for(int i=0;i<99;i++)e.tick(a);assertTrue(e.blocksRegeneration(a));
        e.tick(a);assertFalse(e.blocksRegeneration(a));assertEquals(13.38F,a.stamina,.001F);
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
    @Test void effectiveImpactGuardBreaksAfterNineteenPaidBlocks(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();var b=new Fighter();b.armor=15F;
        for(int i=0;i<19;i++){
            float before=b.stamina,cost=e.guardCost(b,1.8F,false,true);
            b.stamina-=cost;assertTrue(e.afterGuardPayment(b,before,true,false));
            e.onGuarded(a,b,1.8F,false,true);
            if(i<18)assertFalse(e.snapshot(a).broken());
        }
        assertTrue(e.snapshot(a).broken());
        assertEquals(6.2057F,b.stamina,.001F);
    }
    @Test void projectileDefaultsKeepNativeGuardAndMaxStaminaScales(){
        var e=new PvpPostureEngine<Fighter>(new Host());var a=new Fighter();var b=new Fighter();
        assertFalse(e.replacesGuardCost(a,b,true));b.max=30;b.stamina=30;
        e.onParried(b,1.8F,false);assertEquals(26.76F,b.stamina,.001F);
    }
}
