package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionStartObservation;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import java.util.Map;
import java.util.UUID;
import net.shelmarow.combat_evolution.tickTask.TickTask;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TickTaskManager.class, remap = false)
public abstract class ExecutionTaskRegistrationMixin {
    @WrapMethod(method = "addTask")
    private static void efpi$observeRegistration(UUID id, TickTask task, Operation<Void> original) {
        if(ExecutionExecutorTailRelease.blocksRegistration(task))return;
        ExecutionVictimProtection.withRegistration(id, task,
                () -> ExecutionStartObservation.register(task, () -> original.call(id, task)));
    }

    @WrapOperation(method = "addTask", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;putIfAbsent(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object efpi$observeAdoption(Map<?, ?> map, Object key, Object task,
                                                Operation<Object> original) {
        Object previous = original.call(map, key, task);
        ExecutionStartObservation.registered(map, key, task, previous);
        return previous;
    }
}

