package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionInputAuthority;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/** Only new cast/hold requests during an exactly confirmed CE executor lease.
 * Cancellation and skill cleanup remain native. */
@Mixin(value=SkillContainer.class,remap=false)
public abstract class ExecutionSkillInputMixin {
    @Inject(method={"requestCasting","requestHold"},at=@At("HEAD"),cancellable=true,require=0)
    private void efpi$protectExecution(ServerPlayerPatch patch,CompoundTag args,CallbackInfoReturnable<Boolean> cir){
        if(ExecutionInputAuthority.active(patch))cir.setReturnValue(false);
    }
}
