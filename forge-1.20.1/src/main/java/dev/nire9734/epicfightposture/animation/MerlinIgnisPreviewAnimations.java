package dev.nire9734.epicfightposture.animation;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.shelmarow.combat_evolution.gameassets.animation.ExecutionHitAnimation;
import org.slf4j.Logger;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.LongHitAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;

/** Opt-in asset preview only. Does not alter posture eligibility, patch, AI,
 * renderer, CE resolver or task handling. Strictly scoped to the tested Forge
 * dependency versions. No classes from optional addons are referenced. */
final class MerlinIgnisPreviewAnimations {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String RIG_CLASS = "org.merlin204.meb.entity.ignis.IgnisArmature";

    private static AnimationManager.AnimationAccessor<LongHitAnimation> neutralize;
    private static AnimationManager.AnimationAccessor<ExecutionHitAnimation> victim;

    static boolean enabledProfile() {
        return Boolean.getBoolean("efpi.experimentalMerlinIgnisAssets")
                && version("meb_cataclysm", "1.0.1") && version("epic_fight_avalon", "20.12.6.5")
                && version("cataclysm", "3.31") && version("lionfishapi", "3.0")
                && version("epicfight", "20.15.2") && version("combat_evolution", "2.3.8.1");
    }

    static AssetAccessor<? extends LongHitAnimation> neutralizePreview() { return neutralize; }
    static AssetAccessor<? extends ExecutionHitAnimation> victimPreview() { return victim; }

    static void build(AnimationManager.AnimationBuilder builder) {
        neutralize = null;
        victim = null;
        if (!Boolean.getBoolean("efpi.experimentalMerlinIgnisAssets")) return;
        if (!enabledProfile()) {
            LOGGER.warn("EFPI Ignis preview skipped: unverified dependency versions");
            return;
        }
        AssetAccessor<Armature> rig;
        try {
            rig = Armatures.get(ResourceLocation.fromNamespaceAndPath("meb_cataclysm", "entity/ignis"));
            if (rig == null || rig.isEmpty() || !valid(rig.get())) {
                LOGGER.warn("EFPI Ignis preview skipped: required addon rig unavailable or incompatible");
                return;
            }
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("EFPI Ignis preview skipped: cannot resolve addon rig", failure);
            return;
        }
        neutralize = builder.<LongHitAnimation>nextAccessor("compat/merlin_ignis/preview_neutralized",
                accessor -> new NeutralizePreview(accessor, rig));
        victim = builder.<ExecutionHitAnimation>nextAccessor("compat/merlin_ignis/preview_executed",
                accessor -> new VictimPreview(accessor, rig));
        LOGGER.info("EFPI Ignis preview assets registered (gameplay integration disabled)");
    }

    private static boolean version(String id, String version) {
        return ModList.get().getModContainerById(id)
                .map(mod -> version.equals(mod.getModInfo().getVersion().toString())).orElse(false);
    }

    static boolean valid(Armature rig) {
        return rig != null && RIG_CLASS.equals(rig.getClass().getName()) && MerlinIgnisRig.matches(rig);
    }

    private static final class NeutralizePreview extends LongHitAnimation {
        NeutralizePreview(AnimationManager.AnimationAccessor<? extends LongHitAnimation> accessor,
                          AssetAccessor<? extends Armature> rig) { super(0.08F, accessor, rig); }
        @Override public void loadAnimation() {
            if (!valid(getArmature().get())) throw new IllegalStateException("Ignis preview rig changed");
            this.animationClip = MerlinIgnisPreviewMotion.neutralize();
        }
    }

    private static final class VictimPreview extends ExecutionHitAnimation {
        VictimPreview(AnimationManager.AnimationAccessor<? extends ExecutionHitAnimation> accessor,
                      AssetAccessor<? extends Armature> rig) { super(0.08F, accessor, rig); }
        @Override public void loadAnimation() {
            if (!valid(getArmature().get())) throw new IllegalStateException("Ignis preview rig changed");
            this.animationClip = MerlinIgnisPreviewMotion.victim();
        }
    }
    private MerlinIgnisPreviewAnimations() {}
}
