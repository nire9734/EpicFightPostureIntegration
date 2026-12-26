package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.ResurrectionExecutionArbitration;
import dev.nire9734.epicfightposture.ExecutionExecutorTailRelease;
import net.minecraft.world.entity.LivingEntity;
import dev.nire9734.epicfightposture.PostureManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Optional Resurrection Forge execution entry point, verified against
 * EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar.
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
                () -> PostureManager.suppressResurrectionExecution(actor, target), ci::cancel);
    }
}
