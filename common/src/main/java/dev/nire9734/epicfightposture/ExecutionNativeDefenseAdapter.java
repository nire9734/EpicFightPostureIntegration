package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import dev.nire9734.epicfightposture.ExecutionDefenseAuthorization.Defense;

/** Shared adapter boundary. No optional-mod class references, no state mutation. */
public final class ExecutionNativeDefenseAdapter {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Execution Native Defense");
    private static final StackWalker WALKER = StackWalker.getInstance();

    public static boolean retainOrBypass(boolean nativeResult, Entity victim, DamageSource source,
            Defense defense, BooleanSupplier compatible, String targetClass,
            String adapterClass, String handlerMarker, String adapterId) {
        if (!nativeResult || !ExecutionDamageTracker.observing()) return nativeResult;
        var result = ExecutionNativeDefenseDecision.decide(nativeResult,
                () -> ExecutionDamageTracker.permitsNativeDefenseBypass(victim, source, defense),
                () -> victim.getClass().getName().equals(targetClass) && compatible.getAsBoolean(),
                () -> directOrigin(targetClass, adapterClass, handlerMarker));
        ExecutionDamageTracker.nativeDefenseDecision(victim, source, adapterId, defense, result.name());
        return ExecutionNativeDefenseDecision.preserve(result);
    }

    private static boolean directOrigin(String targetClass, String adapterClass, String handlerMarker) {
        List<ExecutionNativeDefenseOrigin.Frame> frames = WALKER.walk(stream -> stream.limit(32)
                .map(f -> new ExecutionNativeDefenseOrigin.Frame(f.getClassName(), f.getMethodName())).toList());
        boolean direct = ExecutionNativeDefenseOrigin.direct(frames, targetClass, adapterClass, handlerMarker);
        if (!direct && ExecutionDiagnostics.enabled()) HookGuard.run("execution native origin observation", () ->
                LOGGER.info("EFPI EXEC NATIVE ORIGIN result=UNPROVEN_ORIGIN frames={}", frames));
        return direct;
    }

    private ExecutionNativeDefenseAdapter() {}
}
