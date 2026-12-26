package dev.nire9734.epicfightposture.compat.humanoid.client;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;

/**
 * Whole-model uniform scale at the feet-origin root. The stored scale is the
 * scale actually included in the mesh bake, not the current mutable model scale.
 * Other pivots and non-uniform scales are deliberately left to native rendering.
 */
public record ModelPartRootScale(float bakedScale) {
    public static final ModelPartRootScale UNSUPPORTED = new ModelPartRootScale(Float.NaN);
    private static final float EPS = 1.0E-4F;

    static ModelPartRootScale capture(ModelPart root) {
        return feetOrigin(root) && uniform(root.xScale, root.yScale, root.zScale)
                ? new ModelPartRootScale(root.xScale) : UNSUPPORTED;
    }

    public boolean supported() { return valid(bakedScale); }

    /** Call only while the source model is prepared and its mutable state is scoped. */
    public float preparedRatio(EntityRenderer<?> renderer) {
        if (!supported() || !(renderer instanceof LivingEntityRenderer<?, ?> living)
                || !(living.getModel() instanceof HierarchicalModel<?> model)) return 1F;
        ModelPart root = model.root();
        return feetOrigin(root) ? ratio(bakedScale, root.xScale, root.yScale, root.zScale) : 1F;
    }

    static float ratio(float baked, float x, float y, float z) {
        if (!valid(baked) || !uniform(x, y, z)) return 1F;
        float ratio = x / baked;
        return valid(ratio) && Math.abs(ratio - 1F) > EPS ? ratio : 1F;
    }

    private static boolean valid(float value) {
        return Float.isFinite(value) && value >= 0.25F && value <= 4F;
    }

    private static boolean uniform(float x, float y, float z) {
        return valid(x) && valid(y) && valid(z)
                && Math.abs(x - y) <= EPS && Math.abs(x - z) <= EPS;
    }

    private static boolean feetOrigin(ModelPart root) {
        if (root == null) return false;
        var pose = root.getInitialPose();
        return Math.abs(pose.x) <= EPS && Math.abs(pose.y - 24F) <= EPS
                && Math.abs(pose.z) <= EPS;
    }
}
