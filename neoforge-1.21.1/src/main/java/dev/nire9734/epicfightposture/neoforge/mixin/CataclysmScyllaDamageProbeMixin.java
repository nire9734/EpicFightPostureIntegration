package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionDamageTracker;
import dev.nire9734.epicfightposture.CataclysmDamageProbeVersion;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observational return-site probe. No callback cancellation or native state writes. */
@Pseudo
@Mixin(targets = "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Scylla.Scylla_Entity", remap = false)
public abstract class CataclysmScyllaDamageProbeMixin {
    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 0), remap = false, require = 0)
    private void efpi$scyllaReturn0(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    0, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 1), remap = false, require = 0)
    private void efpi$scyllaReturn1(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    1, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 2), remap = false, require = 0)
    private void efpi$scyllaReturn2(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    2, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 3), remap = false, require = 0)
    private void efpi$scyllaReturn3(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    3, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 4), remap = false, require = 0)
    private void efpi$scyllaReturn4(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    4, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }

    @Inject(method = {"m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"},
            at = @At(value = "RETURN", ordinal = 5), remap = false, require = 0)
    private void efpi$scyllaReturn5(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (ExecutionDamageTracker.diagnosticsObserving()) {
            Entity target = (Entity)(Object)this;
            ExecutionDamageTracker.nativeReturnSite(target, source, CataclysmDamageProbeVersion.boundary(target.getClass()),
                    5, Boolean.TRUE.equals(cir.getReturnValue()));
        }
    }
}
