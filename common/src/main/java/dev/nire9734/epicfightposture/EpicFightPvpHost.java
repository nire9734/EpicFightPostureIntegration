package dev.nire9734.epicfightposture;

import net.minecraft.world.entity.player.Player;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/**
 * Shared Minecraft, Epic Fight and Combat Evolution PvP adapter.
 * Only the configuration and stun-armor attribute registry are loader-specific.
 */
public final class EpicFightPvpHost implements PvpPostureEngine.Host<Player> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Epic Fight Posture Integration");
    private final BooleanSupplier enabled;
    private final Supplier<PvpPostureEngine.Settings> settings;
    private final ToDoubleFunction<Player> stunArmor;

    public EpicFightPvpHost(BooleanSupplier enabled, Supplier<PvpPostureEngine.Settings> settings,
                            ToDoubleFunction<Player> stunArmor) {
        this.enabled = enabled;
        this.settings = settings;
        this.stunArmor = stunArmor;
    }

    private static ServerPlayerPatch patch(Player player) {
        try {
            return EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override public boolean isEnabled() { return enabled.getAsBoolean(); }

    @Override public boolean isAlive(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && player.getHealth() > 0.0F;
    }

    @Override public float maxStamina(Player player) {
        ServerPlayerPatch patch = patch(player);
        return patch == null ? 0F : patch.getMaxStamina();
    }

    @Override public float stamina(Player player) {
        ServerPlayerPatch patch = patch(player);
        return patch == null ? 0F : patch.getStamina();
    }

    @Override public void setStamina(Player player, float amount) {
        ServerPlayerPatch patch = patch(player);
        if (patch != null) patch.setStamina(amount);
    }

    @Override public void resetActionTick(Player player) {
        ServerPlayerPatch patch = patch(player);
        if (patch != null) patch.resetActionTick();
    }

    @Override public float stunArmor(Player player) { return (float) stunArmor.applyAsDouble(player); }
    @Override public PvpPostureEngine.Settings settings() { return settings.get(); }

    @Override public boolean applyNeutralize(Player player) {
        ServerPlayerPatch patch = patch(player);
        if (patch == null) return false;
        if (player.isUsingItem()) player.stopUsingItem();
        try {
            boolean active = patch.applyStun(StunType.NEUTRALIZE, 0F) && isGuardBreakActive(player);
            if (!active) HookGuard.report("PvP neutralize rejected",
                    new IllegalStateException("No confirmed guard-break animation for " + player.getGameProfile().getName()));
            return active;
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable failure) {
            LOGGER.warn("PvP neutralize threw for {}", player.getGameProfile().getName(), failure);
            return false;
        }
    }

    @Override public boolean isGuardBreakActive(Player player) {
        ServerPlayerPatch patch = patch(player);
        if (patch == null) return false;
        try {
            var current = patch.getAnimator().getPlayerFor(null);
            // Use CE's own predicate, including weapon-specific guard breaks
            // (e.g. greatsword), on both loaders.
            return current != null && ExecutionHandler.isTargetGuardBreak(current.getRealAnimation(), patch);
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable failure) {
            HookGuard.report("PvP guard break detection", failure);
            return false;
        }
    }

    @Override public boolean isGuardBreakPlayingForOwnership(Player player) {
        return PostureExecutionEligibility.isGuardBreakPlaying(patch(player));
    }

    @Override public boolean isBeingExecuted(Player player) {
        try {
            return ExecutionHandler.isExecutingTarget(player, player);
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable failure) {
            HookGuard.report("PvP execution detection", failure);
            return false;
        }
    }
}
