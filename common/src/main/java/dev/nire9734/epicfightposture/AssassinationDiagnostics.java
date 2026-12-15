package dev.nire9734.epicfightposture;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Opt-in diagnostics; observes actual calls and never invokes CE eligibility again. */
public final class AssassinationDiagnostics {
    public static final boolean ENABLED = Boolean.getBoolean("efpi.assassinationDiagnostics");
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<String, Sample> SAMPLES = new HashMap<>();
    private static final int MAX_STAGES = 64;
    private record Sample(int tick, String value, int loggedTick, String loggedValue) {}

    public static String target(Entity entity) {
        return entity == null ? "NONE" : entity.getType() + "#" + entity.getId();
    }

    public static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    /** Fixed stage names and bounded storage; at most one log per stage/side per five ticks. */
    public static synchronized void record(LivingEntity executor, String stage, String value) {
        if (!ENABLED || !(executor instanceof Player)) return;
        String side = executor.level().isClientSide() ? "C" : "S";
        String key = side + ":" + stage;
        int tick = executor.tickCount;
        Sample old = SAMPLES.get(key);
        if (old == null && SAMPLES.size() >= MAX_STAGES) return;
        boolean emit = old == null || tick < old.tick()
                || tick - old.loggedTick() >= 20
                || (tick - old.loggedTick() >= 5 && !value.equals(old.loggedValue()));
        SAMPLES.put(key, new Sample(tick, value,
                emit ? tick : old.loggedTick(), emit ? value : old.loggedValue()));
        if (emit) LOG.info("[EFPI ASSASSIN_DIAG] {} tick={} stage={} {}", side, tick, stage, value);
    }

    public static synchronized String recent(String stage, int tick) {
        Sample sample = SAMPLES.get("C:" + stage);
        if (sample == null || tick < sample.tick() || tick - sample.tick() > 10) return "UNOBSERVED";
        return sample.value() + " age=" + (tick - sample.tick());
    }

    public static void geometry(LivingEntity executor, LivingEntity target, Vec3 executionPosition,
                                double range, float angleLimit, boolean distanceOk, boolean result) {
        if (!ENABLED || !(executor instanceof Player)) return;
        Vec3 delta = executor.position().subtract(target.position());
        double yaw = Math.toRadians(target.yBodyRot);
        double length = Math.hypot(delta.x, delta.z);
        double dot = length == 0 ? Double.NaN
                : (Math.sin(yaw) * delta.x - Math.cos(yaw) * delta.z) / length;
        double rearAngle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
        double distance = executionPosition == null ? Double.NaN
                : executor.position().distanceTo(executionPosition);
        record(executor, "GEOMETRY", target(target) + " result=" + result
                + " dist=" + number(distance) + "/" + number(range)
                + " distanceOk=" + distanceOk + " angle=" + number(rearAngle)
                + "/" + (Float.isFinite(angleLimit) ? number(Math.toDegrees(angleLimit)) : "N/A")
                + " bodyYaw=" + number(target.yBodyRot) + " headYaw=" + number(target.getYHeadRot()));
    }

    private AssassinationDiagnostics() {}
}
