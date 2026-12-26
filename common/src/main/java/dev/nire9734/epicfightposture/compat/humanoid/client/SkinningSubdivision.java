package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import java.util.function.Function;

/** Small pure helper for adaptive tessellation of deforming source quads. */
public final class SkinningSubdivision {
    private static final float WEIGHT_EPSILON = 1.0E-4F;
    private static final float SAMPLE_SPACING_PIXELS = 1.0F;
    private static final int MAX_SEGMENTS = 32;

    public static boolean weightsDiffer(
            HumanoidSkinWeightResolver.SkinWeights first,
            HumanoidSkinWeightResolver.SkinWeights second) {
        if (first == null || second == null) {
            return true;
        }
        return first.count() != second.count()
                || first.firstJoint() != second.firstJoint()
                || first.secondJoint() != second.secondJoint()
                || Math.abs(first.firstWeight() - second.firstWeight()) > WEIGHT_EPSILON
                || Math.abs(first.secondWeight() - second.secondWeight()) > WEIGHT_EPSILON;
    }

    public static int segmentCount(float edgeLengthPixels, boolean varyingSkin) {
        if (!varyingSkin || !Float.isFinite(edgeLengthPixels) || edgeLengthPixels <= SAMPLE_SPACING_PIXELS) {
            return 1;
        }
        int requested = (int) Math.ceil(edgeLengthPixels / SAMPLE_SPACING_PIXELS);
        return Math.max(1, Math.min(MAX_SEGMENTS, requested));
    }

    /** Corners follow the original face winding: 0,1,2,3. Positions are in
     * bind-model units, so edge lengths are converted back to source pixels. */
    public record Corner(SkeletonVec3 position, float u, float v) {}
    public record Grid(int uSegments,int vSegments) {
        public int vertices(){return (uSegments+1)*(vSegments+1);}
    }
    public static Grid grid(Corner[] c,Function<SkeletonVec3,HumanoidSkinWeightResolver.SkinWeights> weights){
        if(c.length!=4)throw new IllegalArgumentException("quad requires four corners");
        var a=weights.apply(c[0].position());var b=weights.apply(c[1].position());
        var q=weights.apply(c[2].position());var d=weights.apply(c[3].position());
        boolean u=weightsDiffer(a,b)||weightsDiffer(d,q);
        boolean v=weightsDiffer(a,d)||weightsDiffer(b,q);
        float ul=16*Math.max(c[0].position().distanceTo(c[1].position()),c[3].position().distanceTo(c[2].position()));
        float vl=16*Math.max(c[0].position().distanceTo(c[3].position()),c[1].position().distanceTo(c[2].position()));
        return new Grid(segmentCount(ul,u),segmentCount(vl,v));
    }
    public static Corner sample(Corner[] c,float u,float v){
        var top=SkeletonVec3.lerp(c[0].position(),c[1].position(),u);
        var bottom=SkeletonVec3.lerp(c[3].position(),c[2].position(),u);
        return new Corner(SkeletonVec3.lerp(top,bottom,v),
                lerp(lerp(c[0].u(),c[1].u(),u),lerp(c[3].u(),c[2].u(),u),v),
                lerp(lerp(c[0].v(),c[1].v(),u),lerp(c[3].v(),c[2].v(),u),v));
    }
    private static float lerp(float a,float b,float t){return a+(b-a)*t;}
    private SkinningSubdivision() {}
}
