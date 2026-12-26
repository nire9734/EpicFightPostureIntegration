package dev.nire9734.epicfightposture.neoforge.client;

import dev.nire9734.epicfightposture.animation.registry.ClientAnimationPreview;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT)
public final class AnimationPreviewCommands {
    @SubscribeEvent public static void register(RegisterClientCommandsEvent event) {
        ClientAnimationPreview.register(event.getDispatcher());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientAnimationPreview.clear();
        dev.nire9734.epicfightposture.animation.registry.ClientGuardBreakRetarget.clear();
    }
}
