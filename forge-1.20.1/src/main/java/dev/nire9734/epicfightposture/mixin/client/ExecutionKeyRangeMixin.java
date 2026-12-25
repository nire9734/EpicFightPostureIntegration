package dev.nire9734.epicfightposture.mixin.client;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.client.ExecutionInputRouter;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.nire9734.epicfightposture.compat.AssassinationTargetTolerance;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Client side: the execution key uses the same weapon-scaled range as the server.
 * Combat Evolution passes fixed ranges (4.0 execution, 2.0 assassination);
 * {@link ExecutionRange} scales them by the held weapon and the server's
 * execution_range_multiplier. Injections are optional: on a Combat Evolution
 * build without these calls, its own ranges stay in effect.
 */
@Mixin(value = net.shelmarow.combat_evolution.key.CEKeyHandler.class, remap = false)
public abstract class ExecutionKeyRangeMixin {
    @Inject(method="onKeyInput",at=@At("HEAD"),cancellable=true,require=0)
    private static void efpi$routeSharedButton(net.minecraftforge.event.TickEvent.ClientTickEvent event,CallbackInfo ci){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        if(ExecutionInputRouter.nativeTick())ci.cancel();
    }
    private static final String LOOKED_AT =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;";
    /** The key handler only sends a request when a target is within this range. */
    @Redirect(method = "onKeyInput", at = @At(value = "INVOKE", target = LOOKED_AT), require = 0)
    private static LivingEntity efpi$keyLookRange(Player player, double range) {
        LivingEntity nativeTarget = ExecutionHandler.getEntityLookedAt(player, ExecutionRange.scaled(player, range));
        if (nativeTarget != null || AssassinationTargetTolerance.usesDedicatedSelector())
            return ExecutionRange.executionLookAllows(player, nativeTarget, range) ? nativeTarget : null;
        return AssassinationTargetTolerance.legacy(player);
    }
}
