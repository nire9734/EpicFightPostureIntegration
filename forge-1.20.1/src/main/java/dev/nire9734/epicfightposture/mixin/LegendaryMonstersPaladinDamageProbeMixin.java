package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.ExecutionDamageTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional, observational return-site probe; no cancellation or state writes. */
@Pseudo
@Mixin(targets = "net.miauczel.legendary_monsters.entity.AnimatedMonster.IAnimatedBoss.PossessedPaladin.PossessedPaladinEntity", remap = false)
public abstract class LegendaryMonstersPaladinDamageProbeMixin {

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 0), remap = false, require = 0)
    private void efpi$nativeReturn0(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            ExecutionDamageTracker.nativeReturnSite((Entity) (Object) this, source, "LM_PALADIN_HURT", 0,
                    Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 1), remap = false, require = 0)
    private void efpi$nativeReturn1(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            ExecutionDamageTracker.nativeReturnSite((Entity) (Object) this, source, "LM_PALADIN_HURT", 1,
                    Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 2), remap = false, require = 0)
    private void efpi$nativeReturn2(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            ExecutionDamageTracker.nativeReturnSite((Entity) (Object) this, source, "LM_PALADIN_HURT", 2,
                    Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 3), remap = false, require = 0)
    private void efpi$nativeReturn3(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            ExecutionDamageTracker.nativeReturnSite((Entity) (Object) this, source, "LM_PALADIN_HURT", 3,
                    Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 4), remap = false, require = 0)
    private void efpi$nativeReturn4(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            ExecutionDamageTracker.nativeReturnSite((Entity) (Object) this, source, "LM_PALADIN_HURT", 4,
                    Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }
}
