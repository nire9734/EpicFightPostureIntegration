package dev.nire9734.epicfightposture.client;

import dev.nire9734.epicfightposture.animation.registry.ClientAnimationPreview;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AnimationPreviewCommands {
    @SubscribeEvent public static void register(RegisterClientCommandsEvent event) {
        ClientAnimationPreview.register(event.getDispatcher());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientAnimationPreview.clear();
        dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget.clear();
    }
}
