package dev.nire9734.epicfightposture.compat.golem;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import org.slf4j.Logger;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.item.WeaponCategory;

/** Opt-in bounded diagnostic for golem execution compatibility. */
public final class GolemExecutionDiagnostics {
    private static final boolean ENABLED = dev.nire9734.epicfightposture.ExecutionDiagnostics.golemEnabled();
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<String, Integer> LAST = new HashMap<>();
    private static final int LIMIT = 32;

    public static void resolution(LivingEntityPatch<?> executor, LivingEntityPatch<?> target, String reason,
                                  WeaponCategory category, ExecutionTypeManager.Type type) {
        if (!ENABLED || executor == null || target == null) return;
        try {
            record(executor.getOriginal(), target.getOriginal(), "RESOLUTION", reason,
                    "category=" + category + " patch=" + target.getClass().getName(), type);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    public static void placement(LivingEntity executor, LivingEntity target, String reason,
                                 ExecutionTypeManager.Type type) {
        if (!ENABLED) return;
        try {
            record(executor, target, "PLACEMENT", reason, "", type);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static synchronized void record(LivingEntity executor, LivingEntity target, String stage, String reason,
                                             String details, ExecutionTypeManager.Type type) {
        if (!(executor instanceof Player) || target == null || target.getType() != EntityType.IRON_GOLEM
                || executor.level().isClientSide()) return;
        // Fixed upper bound; no entity or world references retained. Rate-limit repeated stage/reason pairs.
        String weapon = executor.getMainHandItem().getItem().toString();
        String key = stage + ":" + reason + ":" + weapon;
        int tick = executor.tickCount;
        Integer last = LAST.get(key);
        if (last != null && tick >= last && tick - last < 10) return;
        if (LAST.size() >= LIMIT && !LAST.containsKey(key)) LAST.clear();
        LAST.put(key, tick);
        String pair = type == null ? "null" : "attack="
                + (type.executionAnimation() == null ? "null" : type.executionAnimation().registryName())
                + " victim=" + (type.executedAnimation() == null ? "null" : type.executedAnimation().registryName())
                + " offset=" + type.offset() + " rotation=" + type.rotationOffset() + " ticks=" + type.totalTick();
        LOG.info("[EFPI GOLEM_DIAG] tick={} target={} weapon={} stage={} reason={} {} {} executorPos={} targetPos={}",
                tick, target.getId(), weapon, stage, reason, details, pair, executor.position(), target.position());
    }

    private GolemExecutionDiagnostics() {}
}
