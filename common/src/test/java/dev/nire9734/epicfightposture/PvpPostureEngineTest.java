package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PvpPostureEngineTest {
    static final class Fighter {
        float armor;
        boolean alive = true, stunned, executed;
        float stamina = 15;
    }
    static final class Host implements PvpPostureEngine.Host<Fighter> {
        boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public boolean isAlive(Fighter p) { return p.alive; }
        public float stunArmor(Fighter p) { return p.armor; }
        public PvpPostureEngine.Settings settings() {
            return new PvpPostureEngine.Settings(100, 100, .05F, .75F, 2, 5, 3.5F, 2.5F, 6, 20, 0);
        }
        public boolean applyNeutralize(Fighter p) { p.stunned = true; return true; }
        public boolean isNeutralizeActive(Fighter p) { return p.stunned; }
        public boolean isBeingExecuted(Fighter p) { return p.executed; }
    }
    @Test void guardsDamageBothPlayersWithoutChangingStamina() {
        var e = new PvpPostureEngine<Fighter>(new Host());
        var a = new Fighter(); var b = new Fighter(); b.armor = 15;
        e.onGuarded(a,b,1.8F,false,false);
        assertEquals(96.4F,e.snapshot(a).current(),.001F);
        assertEquals(100-9/1.75F,e.snapshot(b).current(),.001F);
        assertEquals(15F,a.stamina); assertEquals(15F,b.stamina);
        e.onGuarded(a,b,1.8F,false,true);
        assertEquals(90.1F,e.snapshot(a).current(),.001F);
        assertEquals(100-13.5F/1.75F,e.snapshot(b).current(),.001F);
    }
    @Test void tenParriesBreakEvenHeavyArmorAndRecoverAfterExecution() {
        var e = new PvpPostureEngine<Fighter>(new Host()); var a = new Fighter(); a.armor = 15;
        for (int i=0;i<9;i++) e.onParried(a,1.8F,false);
        assertFalse(e.isBroken(a)); assertEquals(2.8F,e.snapshot(a).current(),.001F);
        e.onParried(a,1.8F,false); e.tick(a); assertTrue(e.isBroken(a));
        assertEquals(0F,e.snapshot(a).current()); assertEquals(15F,a.stamina);
        a.stunned=false; a.executed=true;
        for(int i=0;i<200;i++) e.tick(a);
        assertTrue(e.isBroken(a)); a.executed=false; e.tick(a);
        for(int i=0;i<PostureTuning.BREAK_RECOVERY_TICKS;i++) e.tick(a);
        assertEquals(100F,e.snapshot(a).current()); assertFalse(e.isBroken(a));
    }
    @Test void regenerationAndDisabledMode() {
        var h = new Host(); var e = new PvpPostureEngine<Fighter>(h); var a = new Fighter();
        e.onParried(a,1.8F,false);
        for(int i=0;i<100;i++) e.tick(a);
        assertEquals(89.2F,e.snapshot(a).current(),.001F);
        e.tick(a); assertEquals(89.45F,e.snapshot(a).current(),.001F);
        h.enabled=false; e.tick(a); assertNull(e.snapshot(a));
        h.enabled=true; assertEquals(100F,e.snapshot(a).current());
    }
    @Test void directHitArmorAndProjectileRules() {
        var e = new PvpPostureEngine<Fighter>(new Host()); var a=new Fighter(); var b=new Fighter(); b.armor=15;
        e.onHit(a,20,20,4,1.8F); e.onHit(b,20,20,4,1.8F);
        assertTrue(e.snapshot(b).current()>e.snapshot(a).current());
        float before=e.snapshot(a).current(); e.onParried(a,1.8F,true);
        assertEquals(before,e.snapshot(a).current());
    }
}
