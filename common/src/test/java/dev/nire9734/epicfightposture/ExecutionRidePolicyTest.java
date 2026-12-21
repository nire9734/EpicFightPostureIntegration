package dev.nire9734.epicfightposture;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionRidePolicyTest {
    @Test void spawnPreservesEveryPassengerCarrier() {
        assertTrue(ExecutionRidePolicy.canCancelSpawn(false));
        assertFalse(ExecutionRidePolicy.canCancelSpawn(true));
    }
    @Test void onlyForcedNewExactProtectedNativePlayerMountIsBlocked() {
        assertTrue(ExecutionRidePolicy.blockMount(true,true,true,true,false,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(false,true,true,true,false,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,false,true,true,false,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,true,false,true,false,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,true,true,false,false,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,true,true,true,true,true,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,true,true,true,false,false,true));
        assertFalse(ExecutionRidePolicy.blockMount(true,true,true,true,false,true,false));
    }
    @Test void onlyDirectVictimOfAdmittedLivePlayerExecutionIsDismounted() {
        assertTrue(ExecutionRidePolicy.dismount(true,true,true,true,true));
        assertFalse(ExecutionRidePolicy.dismount(false,true,true,true,true));
        assertFalse(ExecutionRidePolicy.dismount(true,false,true,true,true));
        assertFalse(ExecutionRidePolicy.dismount(true,true,false,true,true));
        assertFalse(ExecutionRidePolicy.dismount(true,true,true,false,true));
        assertFalse(ExecutionRidePolicy.dismount(true,true,true,true,false));
    }
    private static ExecutionRidePolicy.Frame f(String owner, String method, boolean constructor, boolean actor) {
        return new ExecutionRidePolicy.Frame(owner,method,constructor,actor);
    }
    @Test void recognizesDirectAndConstructorMountButNotUnknownCallback() {
        var entry = f("net.minecraft.world.entity.Entity","m_7998_",false,true);
        var constructor = f("example.Projectile","<init>",true,false);
        var action = f("example.Mob","throwAttack",false,true);
        var tick = f("example.Mob","tick",false,true);
        var dispatch = f("net.minecraft.server.level.ServerLevel","m_8647_",false,false);
        var callback = f("example.OtherMod","callback",false,false);
        assertTrue(ExecutionRidePolicy.nativeMount(List.of(entry,action,tick,dispatch)));
        assertTrue(ExecutionRidePolicy.nativeMount(List.of(entry,constructor,action,tick,dispatch)));
        assertFalse(ExecutionRidePolicy.nativeMount(List.of(entry,constructor,callback,action,tick,dispatch)));
        assertFalse(ExecutionRidePolicy.nativeMount(List.of(entry,f("example.OtherProjectile","<init>",false,false),action,tick,dispatch)));
        assertFalse(ExecutionRidePolicy.nativeMount(List.of(entry,action,tick)));
    }
}
