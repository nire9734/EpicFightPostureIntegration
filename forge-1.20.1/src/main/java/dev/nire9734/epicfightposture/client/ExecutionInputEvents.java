package dev.nire9734.epicfightposture.client;

import dev.nire9734.epicfightposture.client.ExecutionInputRouter;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="epicfight_posture_integration",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ExecutionInputEvents {
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void mouse(InputEvent.MouseButton.Pre event){
        if(ExecutionInputRouter.mouse(event.getButton(),event.getAction()))event.setCanceled(true);
    }
}
