package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import org.joml.Vector3f;
import yesman.epicfight.api.client.model.MeshPartDefinition;
import yesman.epicfight.api.client.model.SingleGroupVertexBuilder;
import yesman.epicfight.api.utils.math.Vec2f;
import yesman.epicfight.api.utils.math.Vec3f;
import java.util.List;
import java.util.Map;

/** Bind-model-space tessellation shared by GeckoLib and ModelPart body/attachment mesh conversion. */
final class HumanoidQuadBaker {
    private HumanoidQuadBaker(){}
    static void bakeGrid(SkinningSubdivision.Corner[] corners,Vector3f normal,String nodeId,
            HumanoidSkinWeightResolver weights,List<SingleGroupVertexBuilder> vertices,
            Map<MeshPartDefinition,IntList> indices,MeshPartDefinition part){
        var grid=SkinningSubdivision.grid(corners,p->weights.weights(nodeId,p));
        int first=vertices.size(),width=grid.uSegments()+1;
        for(int v=0;v<=grid.vSegments();v++){
            for(int u=0;u<=grid.uSegments();u++){
                var corner=SkinningSubdivision.sample(corners,(float)u/grid.uSegments(),(float)v/grid.vSegments());
                var position=corner.position();var skin=weights.weights(nodeId,position);
                vertices.add(new SingleGroupVertexBuilder()
                        .setPosition(new Vec3f(position.x(),position.y(),position.z()))
                        .setNormal(new Vec3f(normal.x(),normal.y(),normal.z()))
                        .setTextureCoordinate(new Vec2f(corner.u(),corner.v()))
                        .setEffectiveJointIDs(new Vec3f(skin.firstJoint(),skin.secondJoint(),0.0F))
                        .setEffectiveJointWeights(new Vec3f(skin.firstWeight(),skin.secondWeight(),0.0F))
                        .setEffectiveJointNumber(skin.count()));
            }
        }
        IntList list=indices.computeIfAbsent(part,ignored->new IntArrayList());
        for(int v=0;v<grid.vSegments();v++)for(int u=0;u<grid.uSegments();u++){
            int a=first+v*width+u,b=a+1,d=a+width,c=d+1;
            add3(list,a);add3(list,b);add3(list,d);
            add3(list,d);add3(list,b);add3(list,c);
        }
    }

    private static void add3(IntList list, int value) {
        list.add(value);
        list.add(value);
        list.add(value);
    }
}
