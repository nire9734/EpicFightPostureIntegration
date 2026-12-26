package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.lang.ref.WeakReference;
import java.util.List;
import dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action;

/** One singleplayer, client-local visual comparison. Never executes an action. */
public final class ClientAnimationPreview {
    private record Active(WeakReference<LivingEntityPatch<?>> patch, WeakReference<Armature> armature,
                          String id, StaticAnimation source, AnimationClip original, PreviewPoseClip clip,
                          long start) {}
    private static Active active;
    private static boolean drew;
    private ClientAnimationPreview() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("efpi_preview")
                .then(Commands.literal("transformed").then(Commands.argument("clip", StringArgumentType.greedyString())
                        .executes(c -> start(StringArgumentType.getString(c, "clip"), true, null))))
                .then(Commands.literal("original").then(Commands.argument("clip", StringArgumentType.greedyString())
                        .executes(c -> start(StringArgumentType.getString(c, "clip"), false, null))))
                .then(Commands.literal("auto_guard").executes(c -> start(null,true,Action.GUARD_BREAK)))
                .then(Commands.literal("auto_execution").executes(c -> start(null,true,Action.EXECUTION)))
                .then(Commands.literal("auto_assassination").executes(c -> start(null,true,Action.ASSASSINATION)))
                .then(Commands.literal("live_auto").executes(c -> ClientCombatPoseTrial.armAuto(true)))
                .then(Commands.literal("live_original").executes(c -> ClientCombatPoseTrial.armAuto(false)))
                .then(Commands.literal("live").then(Commands.argument("clip", StringArgumentType.greedyString())
                        .executes(c -> ClientCombatPoseTrial.arm(StringArgumentType.getString(c, "clip")))))
                .then(Commands.literal("stop").executes(c -> { clear(); return message("Preview stopped.",true); })));
    }

    private static boolean localWorld(Minecraft mc) {
        return mc.level != null && mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished();
    }

    private static int start(String id, boolean transformed, Action action) {
        clear();
        try {
            Minecraft mc = Minecraft.getInstance();
            if (!localWorld(mc)) return message("Preview is restricted to a private singleplayer world.",false);
            if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Mob mob)
                    || !mob.isAlive() || mob.isRemoved()) return message("Look at a living Mob with an Epic Fight patch.",false);
            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || patch.getEntityState().inaction())
                return message("Target has no ready idle Epic Fight patch.",false);
            Armature target = patch.getArmature();
            var targetRig = EpicFightSkeletonReader.inspect(target);
            List<String> choices;
            if (action == null) {
                if (id == null || id.length() > 256 || id.indexOf(':') < 1)
                    return message("Use a complete registered animation ID: namespace:path.",false);
                choices = List.of(id);
            } else {
                SkeletonProfile executor = null;
                if (action != Action.GUARD_BREAK && mc.player != null) {
                    var ep = EpicFightCapabilities.getEntityPatch(mc.player, LivingEntityPatch.class);
                    if (ep != null && ep.getArmature() != null) executor = EpicFightSkeletonReader.inspect(ep.getArmature());
                }
                if (action != Action.GUARD_BREAK && executor == null) return message("Executor skeleton unavailable.",false);
                choices = ClientPreviewSelection.candidates(action,targetRig,executor);
            }
            String reason = "no preliminary compatible local candidate";
            for (String candidate : choices) {
                try {
                    var accessor = AnimationManager.byKey(candidate);
                    if (accessor == null || accessor.isEmpty() || !candidate.equals(accessor.registryName().toString())) continue;
                    var animation = accessor.get();
                    if (animation == null || animation.isInvalid() || animation.getArmature() == null || animation.getArmature().isEmpty()) continue;
                    var sourceRig = EpicFightSkeletonReader.inspect(animation.getArmature().get());
                    var original = animation.getAnimationClip();
                    var preview = PreviewPoseClip.prepare(sourceRig,targetRig,original,transformed);
                    active = new Active(new WeakReference<>(patch), new WeakReference<>(target),
                            candidate, animation, original, preview, System.nanoTime());
                    return message((transformed ? "Transformed" : "Original-channel") + " visual preview: " + candidate
                            + " (" + preview.seconds() + " s). No gameplay or eligibility changes.",true);
                } catch (RuntimeException | LinkageError failure) {
                    reason = failure.getMessage();
                }
            }
            return message("Preview unavailable: "+reason,false);
        } catch (RuntimeException | LinkageError failure) {
            clear();
            return message("Preview unavailable: "+failure.getMessage(),false);
        }
    }

    /** Called only at EF's patched renderer Pose sampling boundary, on render thread. */
    public static Pose override(LivingEntityPatch<?> patch, Armature armature, Pose nativePose) {
        Active a = active;
        if (a == null) return nativePose;
        try {
            Minecraft mc = Minecraft.getInstance();
            float elapsed = (System.nanoTime() - a.start()) / 1_000_000_000f;
            var owner = a.patch().get();
            if (!localWorld(mc) || owner == null || a.armature().get() == null
                    || owner.getOriginal().level() != mc.level || !owner.getOriginal().isAlive()
                    || owner.getOriginal().isRemoved() || owner.getEntityState().inaction()
                    || elapsed < 0 || elapsed >= a.clip().seconds()) {
                clear(); return nativePose;
            }
            if (patch != owner || armature != a.armature().get() || armature != owner.getArmature()) return nativePose;
            // Resource replacement must not keep an old detached preview alive.
            var registered = AnimationManager.byKey(a.id());
            if (registered == null || registered.isEmpty() || registered.get() != a.source()
                    || a.source().getAnimationClip() != a.original()) {
                clear(); return nativePose;
            }
            Pose pose = a.clip().sample(elapsed);
            if (!drew) {
                drew = true;
                message("Preview draw confirmed: " + a.id() + ", " + pose.getJointTransformData().size() + " tracks.", true);
            }
            return pose;
        } catch (RuntimeException | LinkageError failure) {
            clear();
            message("Preview stopped: "+failure.getClass().getSimpleName(),false);
            return nativePose;
        }
    }

    static boolean comparisonActive() { return active != null || ClientCombatPoseTrial.comparisonActive(); }

    public static void clear() { active = null; drew = false; ClientCombatPoseTrial.clear(); }
    private static int message(String text,boolean ok) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[EFPI] "+text), false);
        return ok ? 1 : 0;
    }
}
