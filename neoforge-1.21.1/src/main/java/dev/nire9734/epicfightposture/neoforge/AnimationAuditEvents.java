package dev.nire9734.epicfightposture.neoforge;

import dev.nire9734.epicfightposture.animation.registry.AnimationAuditCommand;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="epicfight_posture_integration")
public final class AnimationAuditEvents {
    @SubscribeEvent public static void register(RegisterCommandsEvent event){
        AnimationAuditCommand.register(event.getDispatcher());
    }
}
