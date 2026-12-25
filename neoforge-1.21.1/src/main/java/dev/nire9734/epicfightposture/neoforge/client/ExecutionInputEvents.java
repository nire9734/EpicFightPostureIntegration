package dev.nire9734.epicfightposture.neoforge.client;

import dev.nire9734.epicfightposture.client.ExecutionInputRouter;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="epicfight_posture_integration",value=Dist.CLIENT)
public final class ExecutionInputEvents {
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void mouse(InputEvent.MouseButton.Pre event){
        if(ExecutionInputRouter.mouse(event.getButton(),event.getAction()))event.setCanceled(true);
    }
}
