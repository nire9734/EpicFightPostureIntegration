package dev.nire9734.epicfightposture.mixin.client;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.AssassinationDiagnostics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Client side: execution/assassination prompts use the same weapon-scaled range as the server.
 * Combat Evolution passes fixed ranges (4.0 execution, 2.0 assassination);
 * {@link ExecutionRange} scales them by the held weapon and the server's
 * execution_range_multiplier. Injections are optional: on a Combat Evolution
 * build without these calls, its own ranges stay in effect.
 */
@Mixin(value = net.shelmarow.combat_evolution.client.hud.execution.ExecutionHUD.class, remap = false)
public abstract class ExecutionHudRangeMixin {
    private static final String LOOKED_AT =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;getEntityLookedAt(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/LivingEntity;";
    private static final String IN_RANGE =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;targetIsInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;DDD)Z";
    private static final String BEHIND =
            "Lnet/shelmarow/combat_evolution/execution/ExecutionHandler;isBehindTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)Z";

    @Shadow private static boolean showExecutionIcon;
    @Shadow private static boolean showAssassinationIcon;
    @Shadow private static int eligibilityTargetId;
    @Shadow private static boolean serverSaysAssassinationEligible;
    @Shadow private static int lastEligibilityRequestTargetId;
    @Shadow private static int lastEligibilityRequestTick;

    @Inject(method = "onPlayerClientTick", at = @At("RETURN"), require = 0)
    private static void efpi$traceHud(net.minecraftforge.event.TickEvent.PlayerTickEvent event, CallbackInfo ci) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !mc.isSameThread() || event.player != mc.player || event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
            int tick = mc.player.tickCount;
            String aim = mc.hitResult instanceof EntityHitResult hit
                    ? AssassinationDiagnostics.target(hit.getEntity())
                    : mc.hitResult == null ? "NONE" : mc.hitResult.getType().toString();
            String actual = "aim=" + aim + " icon=" + showAssassinationIcon
                    + " executionIcon=" + showExecutionIcon
                    + " replyTarget=" + eligibilityTargetId + " reply=" + serverSaysAssassinationEligible
                    + " requestTarget=" + lastEligibilityRequestTargetId
                    + " requestAge=" + (tick - lastEligibilityRequestTick)
                    + " camera=" + mc.options.getCameraType();
            AssassinationDiagnostics.record(mc.player, "HUD", actual);
            if (tick % 5 == 0) {
                mc.player.displayClientMessage(Component.literal(
                        "EFPI DIAG | aim=" + aim + " | server=" + serverSaysAssassinationEligible
                        + " | icon=" + showAssassinationIcon), true);
            }
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @Inject(method = "setServerAssassinationEligibility(IZ)V", at = @At("RETURN"), require = 0)
    private static void efpi$traceServerReply(int targetId, boolean eligible, CallbackInfo ci) {
        try {
            AssassinationDiagnostics.record(Minecraft.getInstance().player, "REPLY",
                    "targetId=" + targetId + " result=" + eligible);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    @ModifyArg(method = "onPlayerClientTick", at = @At(value = "INVOKE", target = LOOKED_AT), index = 1, require = 0)
    private static double efpi$hudLookRange(Player player, double range) {
        return ExecutionRange.scaled(player, range);
    }

    @ModifyArg(method = "onPlayerClientTick", at = @At(value = "INVOKE", target = IN_RANGE), index = 3, require = 0)
    private static double efpi$hudExecutionRange(LivingEntity player, LivingEntity target,
                                                 double minRange, double maxRange, double angle) {
        return ExecutionRange.scaledToTarget(player, target, maxRange);
    }

    @ModifyArg(method = "onPlayerClientTick", at = @At(value = "INVOKE", target = BEHIND), index = 2, require = 0)
    private static double efpi$hudAssassinationRange(LivingEntity player, LivingEntity target, double range) {
        return ExecutionRange.assassinationCallRange(player, target, range);
    }
}
