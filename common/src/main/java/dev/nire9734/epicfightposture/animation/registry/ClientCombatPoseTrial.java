package dev.nire9734.epicfightposture.animation.registry;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.lang.ref.WeakReference;
import java.util.function.Supplier;

/** Explicit local visual trial of ONE already-playing registered victim clip.
 * Never starts an animation, changes eligibility, or modifies native clip data. */
public final class ClientCombatPoseTrial {
    private record Trial(WeakReference<LivingEntityPatch<?>> owner, WeakReference<Armature> rig,
                         String id, StaticAnimation animation, AnimationClip nativeClip,
                         PreviewPoseClip converted, long start) {}
    private record Scope(Trial trial) {}
    private static final ThreadLocal<Scope> SCOPE = new ThreadLocal<>();
    private static Trial trial;
    private static boolean drew;
    private ClientCombatPoseTrial() {}

    private static boolean privateWorld(Minecraft mc) {
        return mc.level != null && mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished();
    }

    public static int arm(String id) {
        ClientAnimationPreview.clear();
        try {
            var mc = Minecraft.getInstance();
            if (!privateWorld(mc)) return message("Live trial requires private singleplayer.", false);
            if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Mob mob)
                    || !mob.isAlive() || mob.isRemoved()) return message("Look at a living Mob.", false);
            var patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || patch.getEntityState().inaction())
                return message("Target must have a ready idle Epic Fight patch.", false);
            if (id == null || id.length() > 256 || !ClientPreviewSelection.isVictimRole(id))
                return message("Use a registered EF/EFPI guard or CE victim clip ID.", false);
            var accessor = AnimationManager.byKey(id);
            if (accessor == null || accessor.isEmpty() || !id.equals(accessor.registryName().toString()))
                return message("Animation not registered.", false);
            var animation = accessor.get();
            if (animation == null || animation.isInvalid() || animation.getArmature() == null || animation.getArmature().isEmpty())
                return message("Source armature unavailable.", false);
            var rig = patch.getArmature();
            var source = EpicFightSkeletonReader.inspect(animation.getArmature().get());
            var target = EpicFightSkeletonReader.inspect(rig);
            if (source.fingerprint().equals(target.fingerprint()))
                return message("Same bind skeleton; native playback retained.",false);
            var raw = animation.getAnimationClip();
            var converted = PreviewPoseClip.prepare(source,target,raw,true);
            // Native modifyPose code can address original joint names. Never substitute
            // renamed/dropped tracks into a running native animation.
            if (!converted.sample(0).getJointTransformData().keySet().equals(raw.getJointTransforms().keySet()))
                return message("Live trial requires unchanged joint names.",false);
            trial = new Trial(new WeakReference<>(patch),new WeakReference<>(rig),id,animation,raw,converted,System.nanoTime());
            return message("Armed for 60 s: "+id+". Perform the normal combat action; only this clip's render pose can change.",true);
        } catch (RuntimeException | LinkageError e) {
            clear(); return message("Live trial unavailable: "+e.getMessage(),false);
        }
    }

    /** Scope exists only during native renderer sampling, including EF layer composition. */
    public static Pose render(LivingEntityPatch<?> patch, Armature rig, Animator animator, Supplier<Pose> nativeSample) {
        Trial t = trial;
        Scope previous = SCOPE.get();
        // Mask any outer scope during nested renderer calls.
        SCOPE.remove();
        try {
            if (t != null) {
                try {
                    var mc = Minecraft.getInstance();
                    var owner = t.owner().get();
                    if (!privateWorld(mc) || owner == null || t.rig().get() == null
                            || owner.getOriginal().level() != mc.level || owner.getOriginal().isRemoved()
                            || !owner.getOriginal().isAlive() || System.nanoTime()-t.start() >= 60_000_000_000L) {
                        clear();
                    } else if (owner == patch && rig == t.rig().get() && rig == owner.getArmature()) {
                        var key = AnimationManager.byKey(t.id());
                        if (key == null || key.isEmpty() || key.get() != t.animation()
                                || t.animation().getAnimationClip() != t.nativeClip()) clear();
                        else {
                            var player = animator.getPlayerFor(key);
                            // Do not replace link, fade, queued or merely "real" animation.
                            if (player != null && !player.isEmpty() && player.getAnimation().get() == t.animation())
                                SCOPE.set(new Scope(t));
                        }
                    }
                } catch (RuntimeException | LinkageError e) { clear(); }
            }
            return nativeSample.get();
        } finally {
            if (previous == null) SCOPE.remove(); else SCOPE.set(previous);
        }
    }

    /** After native raw sampling, BEFORE EF modifyPose/layer composition; render only. */
    public static Pose raw(DynamicAnimation animation, LivingEntityPatch<?> patch, float time, Pose nativePose) {
        var scope = SCOPE.get();
        if (scope == null || trial != scope.trial()) return nativePose;
        var t = scope.trial();
        if (animation != t.animation() || patch != t.owner().get() || !Float.isFinite(time)
                || time < 0 || time > t.converted().seconds()) return nativePose;
        try {
            Pose converted = t.converted().sample(time);
            if (!converted.getJointTransformData().keySet().equals(nativePose.getJointTransformData().keySet()))
                throw new IllegalArgumentException("native sampled tracks changed");
            if (!drew) { drew = true; message("Live draw confirmed: "+t.id()+" at "+time+" s (visual only).",true); }
            return converted;
        } catch (RuntimeException | LinkageError e) {
            clear(); message("Live trial stopped: "+e.getClass().getSimpleName(),false); return nativePose;
        }
    }

    public static void clear() { trial = null; drew = false; SCOPE.remove(); }
    private static int message(String text, boolean ok) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[EFPI] "+text),false);
        return ok ? 1 : 0;
    }
}
