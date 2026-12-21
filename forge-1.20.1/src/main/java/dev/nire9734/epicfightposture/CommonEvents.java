package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.sync.PostureSyncEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CommonEvents {
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onExecutionDamageIncoming(LivingAttackEvent event) {
        ExecutionDamageTracker.incoming(event.getEntity(), event.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onExecutionDamageIncomingEnd(LivingAttackEvent event) {
        ExecutionDamageTracker.incomingEnd(event.getEntity(), event.getSource(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onExecutionDamageAmount(LivingDamageEvent event) {
        ExecutionDamageTracker.damageEvent(event.getEntity(), event.getSource(), event.getAmount(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVictimAttack(LivingAttackEvent event) {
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
            ExecutionVictimProtection.tick(entity);
            if (PostureManager.tick(entity)) {
                PostureSyncEvents.syncPeriodic(entity);
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGuardBreakSoundTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END)
            HookGuard.run("guard break sound flush", () -> GuardBreakSounds.flush(
                    event.getServer(), PostureServerConfig.acceptedFlag("GUARD_BREAK_SOUND_ENABLED")));
    }

    @SubscribeEvent
    public static void onGuardBreakSoundStop(ServerStoppedEvent event) {
        GuardBreakSounds.clear(event.getServer());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        PostureDebugCommands.register(event.getDispatcher(), PostureManager::debugBreak);
    }

    private CommonEvents() {
    }
}
