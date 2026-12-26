package dev.nire9734.epicfightposture.client;

import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.ExecutionDiagnostics;
import dev.nire9734.epicfightposture.SpecialRenderFailures;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Bounded, read-only client diagnostics for owned automatic-compatibility patches.
 * Never calls play/stop, evaluates a new pose, changes a render decision or grants protection.
 * Only the render thread accesses the weak sampling map. Packet observations log separately.
 */
public final class ClientSpecialPlaybackDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger("EFPI Client Playback");
    private static final int MAX_WINDOWS = 1024;
    private static final WeakHashMap<LivingEntity, ClientPlaybackTraceWindow> WINDOWS = new WeakHashMap<>();

    static void sync(int id, UUID uuid, boolean broken, boolean present) {
        if (!ExecutionDiagnostics.enabled()) return;
        HookGuard.run("client playback sync trace", () -> LOGGER.info(
                "EFPI CLIENT ANIM stage=POSTURE_SYNC targetId={} uuid={} broken={} present={}",
                id, uuid, broken, present));
    }

    /** Always returns the pre-existing gate result, even if observation fails. */
    public static boolean gate(LivingEntity entity, boolean allowed) {
        if (!ExecutionDiagnostics.enabled() || entity == null || !entity.level().isClientSide()) return allowed;
        var state = ClientPostureStore.get(entity.getId(), entity.getUUID());
        if (!allowed && (state == null || !state.broken)
                && !ClientExecutionProtection.hasAny() && WINDOWS.isEmpty()) return allowed;
        HookGuard.run("client playback gate trace", () -> observeGate(entity, allowed));
        return allowed;
    }

    private static void observeGate(LivingEntity entity, boolean allowed) {
        var state = ClientPostureStore.get(entity.getId(), entity.getUUID());
        boolean broken = state != null && state.broken;
        boolean protectedNow = ClientExecutionProtection.effectTrace(entity.getId(), entity.getUUID()) != null;
        var window = WINDOWS.get(entity);
        boolean tracked = broken || protectedNow || allowed;
        if (!tracked && window == null) return;
        if (window == null) {
            if (WINDOWS.size() >= MAX_WINDOWS) return;
            window = new ClientPlaybackTraceWindow();
            WINDOWS.put(entity, window);
        }
        boolean disabled = SpecialRenderFailures.isDisabled(entity.getType());
        int flags = (broken ? 1 : 0) | (protectedNow ? 2 : 0) | (allowed ? 4 : 0)
                | (disabled ? 8 : 0) | (state != null ? 16 : 0);
        if (window.sample(entity.tickCount, flags) || !tracked) {
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            LOGGER.info("EFPI CLIENT ANIM stage=GATE target={} targetId={} uuid={} tick={} gameTime={} posturePresent={} broken={} protected={} allowed={} disabled={} patch={} animator={} clip={}",
                    entity.getType(), entity.getId(), entity.getUUID(), entity.tickCount, entity.level().getGameTime(),
                    state != null, broken, protectedNow, allowed, disabled,
                    patch == null ? "none" : patch.getClass().getName(),
                    patch == null || patch.getAnimator() == null ? "none" : patch.getAnimator().getClass().getName(), playback(patch));
        }
        if (!tracked) WINDOWS.remove(entity);
    }

    /** Called only after the existing special render body returned normally.
     * Report already-computed matrices, not a second animator/pose evaluation.
     */
    static void draw(LivingEntity entity, Runnable renderBody) {
        if (!ExecutionDiagnostics.enabled() || entity == null || !entity.level().isClientSide()) return;
        HookGuard.run("client playback draw trace", () -> {
            var window = WINDOWS.get(entity);
            if (window == null || !window.takeDraw()) return;
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            var armature = patch == null ? null : patch.getArmature();
            var matrices = armature == null ? null : armature.getPoseMatrices();
            LOGGER.info("EFPI CLIENT ANIM stage=DRAW_RETURN target={} targetId={} uuid={} tick={} gameTime={} renderer={} clip={} joints={} root={} torso={} retargetDisabled={} entityYaw={}/{} bodyYaw={}/{} headYaw={}/{}",
                    entity.getType(), entity.getId(), entity.getUUID(), entity.tickCount,
                    entity.level().getGameTime(), renderBody.getClass().getName(), playback(patch),
                    armature == null ? 0 : armature.getJointNumber(),
                    armature == null ? "-" : matrix(matrices, armature.rootJoint),
                    armature == null || !armature.hasJoint("Torso") ? "-" : matrix(matrices, armature.searchJointByName("Torso")),
                    Boolean.getBoolean("efpi.disableGuardBreakVisualRetarget"),
                    entity.getYRot(), entity.yRotO, entity.yBodyRot, entity.yBodyRotO,
                    entity.yHeadRot, entity.yHeadRotO);
        });
    }

    private static String playback(LivingEntityPatch<?> patch) {
        if (patch == null || patch.getAnimator() == null) return "no_animator";
        var player = patch.getAnimator().getPlayerFor(null);
        if (player == null) return "no_player";
        var real = player.getRealAnimation();
        return (real == null || real.isEmpty() ? "empty" : real.registryName().toString())
                + "[elapsed=" + player.getElapsedTime() + ",end=" + player.isEnd() + "]";
    }

    private static String matrix(OpenMatrix4f[] matrices, Joint joint) {
        if (joint == null || matrices == null || joint.getId() < 0 || joint.getId() >= matrices.length) return "-";
        var m = matrices[joint.getId()];
        if (m == null) return "-";
        return m.m00 + "," + m.m01 + "," + m.m02 + ";" + m.m10 + "," + m.m11 + "," + m.m12
                + ";" + m.m20 + "," + m.m21 + "," + m.m22 + ";" + m.m30 + "," + m.m31 + "," + m.m32;
    }

    public static void clear() { WINDOWS.clear(); }
    private ClientSpecialPlaybackDiagnostics() {}
}
