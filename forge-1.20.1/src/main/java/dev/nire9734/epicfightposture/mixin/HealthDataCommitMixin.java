package dev.nire9734.epicfightposture.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ForgeDamageObservation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SynchedEntityData.class)
public abstract class HealthDataCommitMixin {
    @WrapMethod(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V")
    private void efpi$scopeDataSet(EntityDataAccessor<?> accessor, Object value, boolean force,
                                   Operation<Void> original) {
        if (!ForgeDamageObservation.observingHealthWrite()) { original.call(accessor, value, force); return; }
        ForgeDamageObservation.dataSet(this, accessor, () -> original.call(accessor, value, force));
    }

    @WrapOperation(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;setValue(Ljava/lang/Object;)V"))
    private void efpi$observeCommit(SynchedEntityData.DataItem<?> item, Object value, Operation<Void> original) {
        if (!ForgeDamageObservation.observingHealthWrite()) { original.call(item, value); return; }
        Object accessor;
        try { accessor = item.getAccessor(); }
        catch (RuntimeException | LinkageError failure) { accessor = null; }
        ForgeDamageObservation.dataItemWrite(accessor, item::getValue, () -> original.call(item, value));
    }
}
