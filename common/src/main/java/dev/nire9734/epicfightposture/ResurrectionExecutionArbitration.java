package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Shared server-only arbitration; never changes posture or starts a CE execution. */
public final class ResurrectionExecutionArbitration {
    public static final String MOD_ID = "cdmoveset";
    public static final String CONFIG_KEY = "RESURRECTION_EXECUTION_COMPATIBILITY";
    public static final String CONFIG_PATH = "resurrection_execution_compatibility";

    /** A missing addon or failed hook leaves the native execution untouched. */
    public static void intercept(BooleanSupplier modLoaded, BooleanSupplier shouldSuppress, Runnable cancel) {
        HookGuard.run("Resurrection owned guard break arbitration", () -> {
            if (modLoaded.getAsBoolean() && shouldSuppress.getAsBoolean()) cancel.run();
        });
    }

    public static boolean shouldSuppress(Player actor, Entity target, BooleanSupplier enabled,
            PostureEngine<LivingEntity> mobs, PvpPostureEngine<Player> players) {
        if (!(actor instanceof ServerPlayer)
                || !(target instanceof LivingEntity living) || actor == target
                || !(actor.level() instanceof ServerLevel level)
                || living.level() != level || !level.getServer().isSameThread()
                || living.isRemoved() || !enabled.getAsBoolean()) {
            return false;
        }
        return living instanceof Player player ? players.ownsActiveGuardBreak(player)
                : mobs.ownsActiveGuardBreak(living)
                        && ExecutionVictimProtection.ownsGuardBreakForArbitration(living);
    }

    private ResurrectionExecutionArbitration() {}
}
