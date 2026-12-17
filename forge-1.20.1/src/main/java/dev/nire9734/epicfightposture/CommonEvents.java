package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.sync.PostureSyncEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CommonEvents {
    // Only flush already completed hits here. The current event's amount
    // and cancellation are not the HP application boundary.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        HookGuard.run("previous damage", () -> PostureManager.flushPreviousDamage(event.getEntity()));
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        HookGuard.run("tick", () -> {
            LivingEntity entity = event.getEntity();
            if (PostureManager.tick(entity)) {
                PostureSyncEvents.syncPeriodic(entity);
            }
        });
    }

    private CommonEvents() {
    }
}
