package dev.nire9734.epicfightposture;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionNativeDefenseOriginTest {
    private static final String VICTIM = "example.mod.Boss", ADAPTER = "example.compat.Adapter";
    private static final String MARK = "efpi$lmExecutionParry";
    private static final String PLAYER = "net.minecraft.world.entity.player.Player";
    private static final String TRACKER = "dev.nire9734.epicfightposture.ExecutionDamageTracker";
    private static ExecutionNativeDefenseOrigin.Frame f(String c, String m) {
        return new ExecutionNativeDefenseOrigin.Frame(c, m);
    }
    private static boolean direct(ExecutionNativeDefenseOrigin.Frame... frames) {
        return ExecutionNativeDefenseOrigin.direct(List.of(frames), VICTIM, ADAPTER, MARK);
    }
    @Test void exactDirectBridge() {
        assertTrue(direct(f(ADAPTER,"filter"), f(VICTIM,"handler$abc$"+MARK),
                f(VICTIM,"m_6469_"), f(PLAYER,"mixinextras$bridge$hurt"),
                f(PLAYER,"lambda$efpi$observeExecutionHurt$0"), f(TRACKER,"nativeHurt")));
        assertTrue(direct(f(VICTIM,MARK), f(VICTIM,"hurt"),
                f(PLAYER,"mixinextras$bridge$hurt"), f(TRACKER,"nativeHurt")));
    }
    @Test void guardMarkerMustMatchIndependentlyOfParry() {
        var path = List.of(f(ADAPTER,"filterGuard"), f(VICTIM,"handler$abc$efpi$lmExecutionGuard"),
                f(VICTIM,"hurt"), f(PLAYER,"mixinextras$bridge$hurt"), f(TRACKER,"nativeHurt"));
        assertTrue(ExecutionNativeDefenseOrigin.direct(path, VICTIM, ADAPTER, "efpi$lmExecutionGuard"));
        assertFalse(ExecutionNativeDefenseOrigin.direct(path, VICTIM, ADAPTER, MARK));
    }
    @Test void deniesRecursiveOrForeignOrigin() {
        assertFalse(direct(f(VICTIM,MARK), f(VICTIM,"hurt"), f(VICTIM,"hurt"),
                f(PLAYER,"mixinextras$bridge$hurt"), f(TRACKER,"nativeHurt")));
        assertFalse(direct(f(VICTIM,MARK), f(VICTIM,"hurt"), f("another.Mod","callback"),
                f(PLAYER,"mixinextras$bridge$hurt"), f(TRACKER,"nativeHurt")));
        assertFalse(direct(f(VICTIM,MARK), f(VICTIM,"hurt"), f(PLAYER,"attack"), f(TRACKER,"nativeHurt")));
        assertFalse(direct(f(VICTIM,MARK), f(VICTIM,"hurt"), f(TRACKER,"nativeHurt")));
        assertFalse(direct(f(VICTIM,"anotherHandler"), f(VICTIM,"hurt"),
                f(PLAYER,"mixinextras$bridge$hurt"), f(TRACKER,"nativeHurt")));
        assertFalse(direct(f(VICTIM,MARK), f(VICTIM,"hurt"), f(PLAYER,"mixinextras$bridge$hurt")));
    }
}

