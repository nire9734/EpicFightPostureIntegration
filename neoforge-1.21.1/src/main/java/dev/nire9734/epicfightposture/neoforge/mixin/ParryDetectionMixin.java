package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.ParryBreakEvent;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.event.types.entity.TakeDamageEvent;
import yesman.epicfight.skill.guard.GuardSkill;

/**
 * Epic Fight 21.17+ successful parries set the flag on Income, not Attack.
 * Capture the transition once per event to avoid duplicate posture damage.
 */
@Mixin(value = TakeDamageEvent.Income.class, remap = false)
public abstract class ParryDetectionMixin implements ParryBreakEvent {
    @Unique private LivingEntityPatch<?> efpi$confirmedBreakPatch;

    @Override
    public LivingEntityPatch<?> efpi$takeConfirmedBreakPatch() {
        LivingEntityPatch<?> patch = this.efpi$confirmedBreakPatch;
        this.efpi$confirmedBreakPatch = null;
        return patch;
    }

    @Unique private boolean efpi$parryHandled;

    @Inject(method = "setParried", at = @At("TAIL"))
    private void efpi$handleParry(boolean parried, CallbackInfo callback) {
        if (!parried || this.efpi$parryHandled) return;
        TakeDamageEvent.Income event = (TakeDamageEvent.Income) (Object) this;
        Entity attacker = GuardSkill.getOffender(event.getDamageSource());
        if (!(attacker instanceof LivingEntity living)) return;
        this.efpi$parryHandled = true;
        HookGuard.run("parry", () -> this.efpi$confirmedBreakPatch = NeoForgePostureServerEvents.onParriedAndGetBreakPatch(
                living, event.getEntityPatch().getOriginal(), event.getDamageSource(), event.getDamage()));
    }
}
