package dev.nire9734.epicfightposture.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.nire9734.epicfightposture.ForgeDamageObservation;
import dev.nire9734.epicfightposture.PostureManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageObservationMixin {
    @Shadow @Final private static EntityDataAccessor<Float> DATA_HEALTH_ID;
    @WrapMethod(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z")
    private boolean efpi$observeHurt(DamageSource source, float amount, Operation<Boolean> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide) return original.call(source, amount);
        return ForgeDamageObservation.hurt(self, () -> original.call(source, amount));
    }

    @WrapMethod(method = "setHealth(F)V")
    private void efpi$scopeStandardSetter(float value, Operation<Void> original) {
        if (!ForgeDamageObservation.observingHealthWrite()) { original.call(value); return; }
        ForgeDamageObservation.standardSetter(this, () -> original.call(value));
    }

    @WrapOperation(method = "setHealth(F)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/syncher/SynchedEntityData;set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V"))
    private void efpi$scopeHealthStorage(SynchedEntityData data, EntityDataAccessor<?> accessor,
                                         Object value, Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!ForgeDamageObservation.observingHealthWrite() || accessor != DATA_HEALTH_ID) {
            original.call(data, accessor, value);
            return;
        }
        ForgeDamageObservation.standardStorage(self, data, accessor, self::getMaxHealth,
                () -> original.call(data, accessor, value));
    }

    @WrapOperation(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void efpi$observeHealthWrite(LivingEntity entity, float value, Operation<Void> original,
                                        DamageSource source, float amount) {
        PostureManager.observeHealthWrite(entity, source, () -> original.call(entity, value));
    }
}
