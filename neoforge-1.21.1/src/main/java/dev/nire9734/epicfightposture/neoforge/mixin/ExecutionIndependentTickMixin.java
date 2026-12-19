package dev.nire9734.epicfightposture.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ExecutionIndependentActions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.Consumer;

/** Wrap the dispatch, not Mob.tick: subclasses can do work after calling super. */
@Mixin(Level.class)
public abstract class ExecutionIndependentTickMixin {
    @WrapOperation(method = "guardEntityTick", at = @At(value = "INVOKE",
            target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"), require = 0)
    private void efpi$independentScope(Consumer<?> consumer, Object entity, Operation<Void> original) {
        if (entity instanceof Entity actor)
            ExecutionIndependentActions.runEntityTick(actor, () -> original.call(consumer, entity));
        else original.call(consumer, entity);
    }
}
