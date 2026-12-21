package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.animation.registry.AnimationAuditCommand;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="epicfight_posture_integration",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class AnimationAuditEvents {
    @SubscribeEvent public static void register(RegisterCommandsEvent event){
        AnimationAuditCommand.register(event.getDispatcher());
    }
}
