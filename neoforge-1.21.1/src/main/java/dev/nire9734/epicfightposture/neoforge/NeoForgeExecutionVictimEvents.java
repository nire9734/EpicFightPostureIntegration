package dev.nire9734.epicfightposture.neoforge;

import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.HookGuard;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Early cancellation hooks; the shared policy is the only authority. */
@EventBusSubscriber(modid = "epicfight_posture_integration")
public final class NeoForgeExecutionVictimEvents {
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVictimAttack(LivingIncomingDamageEvent event) {
        HookGuard.run("execution victim damage gate", () -> {
            if (ExecutionVictimProtection.suppressDamage(event.getEntity(), event.getSource()))
                event.setCanceled(true);
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVictimProjectile(EntityJoinLevelEvent event) {
        HookGuard.run("execution victim projectile gate", () -> {
            if (ExecutionVictimProtection.suppressNewProjectile(event.getEntity(), event.loadedFromDisk()))
                event.setCanceled(true);
        });
    }

    @SubscribeEvent
    public static void onExecutionVictimLeave(EntityLeaveLevelEvent event) {
        HookGuard.run("execution victim leave", () -> ExecutionVictimProtection.onLeave(event.getEntity()));
    }

    private NeoForgeExecutionVictimEvents() {}
}
