package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ResurrectionExecutionArbitration;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import net.minecraft.world.entity.LivingEntity;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Optional Resurrection NeoForge execution entry point, verified against
 * cdmoveset-2.0-neoforge1.21.1.jar.
 * No dependency on its classes or assets; a missing target/method is optional.
 */
@Pseudo
@Mixin(targets = "net.corruptdog.cdm.skill.identity.Execute", remap = false)
public abstract class ResurrectionExecutionMixin {
    @Inject(method = "executeTarget(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void efpi$suppressOwnedGuardBreak(Player actor, Entity target, CallbackInfo ci) {
        if(ExecutionExecutorTailRelease.blocksNewExecution(actor)||target instanceof LivingEntity living&&ExecutionExecutorTailRelease.blocksNewExecution(living)){ci.cancel();return;}
        ResurrectionExecutionArbitration.intercept(
                () -> ModList.get().isLoaded(ResurrectionExecutionArbitration.MOD_ID),
                () -> NeoForgePostureServerEvents.suppressResurrectionExecution(actor, target), ci::cancel);
    }
}
