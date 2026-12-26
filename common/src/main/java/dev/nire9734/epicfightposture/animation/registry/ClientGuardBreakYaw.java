package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Fix only the global visual body basis of an owned BIPED guard-break draw.
 * The entity, head, root animation, server and execution yaw lease are untouched.
 */
public final class ClientGuardBreakYaw {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableGuardBreakYawCorrection");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.guardBreakVisualRetargetDiagnostics");
    private static final Set<LivingEntity> REPORTED=Collections.newSetFromMap(new WeakHashMap<>());
    private ClientGuardBreakYaw(){}

    public static OpenMatrix4f adjust(boolean owned,LivingEntityPatch<?> patch,float partial,OpenMatrix4f nativeMatrix){
        if(DISABLED||!owned||patch==null||ClientAnimationPreview.comparisonActive())return nativeMatrix;
        try{
            var entity=patch.getOriginal();
            if(entity==null||!entity.level().isClientSide()||!entity.isAlive()||entity.isRemoved()
                    ||entity.isPassenger())return nativeMatrix;
            var state=ClientPostureStore.get(entity.getId(),entity.getUUID());
            var player=patch.getAnimator().getPlayerFor(null);
            AnimationManager.AnimationAccessor<? extends StaticAnimation> guard=Animations.BIPED_COMMON_NEUTRALIZED;
            if(state==null||!state.broken||player==null||player.isEmpty()||player.isEnd()
                    ||guard==null||guard.isEmpty()||player.getRealAnimation()!=guard
                    ||patch.getHitAnimation(StunType.NEUTRALIZE)!=guard
                    ||AnimationManager.byKey(guard.registryName().toString())!=guard
                    ||!patch.overrideRender()||!PostureExecutionEligibility.isGuardBreakPlaying(patch))
                return nativeMatrix;
            var result=matrix(nativeMatrix,partial,entity.yBodyRotO,entity.yBodyRot,
                    entity.yRotO,entity.getYRot(),entity.isBaby()?.5F:1F);
            if(DIAGNOSTICS&&result!=nativeMatrix){
                if(REPORTED.size()>=1024)REPORTED.clear();
                if(REPORTED.add(entity))LogUtils.getLogger().info(
                        "[EFPI-GUARD-YAW] draw corrected entity={} entityId={} bodyYaw={}/{} entityYaw={}/{}",
                        entity.getType(),entity.getId(),entity.yBodyRot,entity.yBodyRotO,entity.getYRot(),entity.yRotO);
            }
            return result;
        }catch(RuntimeException|LinkageError failure){return nativeMatrix;}
    }

    static OpenMatrix4f matrix(OpenMatrix4f nativeMatrix,float partial,float bodyPrevious,float body,
                                float yawPrevious,float yaw,float scale){
        if(nativeMatrix==null||!Float.isFinite(partial)||partial<0||partial>1
                ||!Float.isFinite(bodyPrevious)||!Float.isFinite(body)
                ||!Float.isFinite(yawPrevious)||!Float.isFinite(yaw)
                ||(scale!=1F&&scale!=.5F)||(bodyPrevious==yawPrevious&&body==yaw))return nativeMatrix;
        // Both supported EF versions call this exact matrix constructor.
        // Preserve a foreign model-matrix transform rather than overwriting it.
        var expected=base(partial,bodyPrevious,body,scale);
        if(!same(nativeMatrix,expected))return nativeMatrix;
        var result=base(partial,yawPrevious,yaw,scale);
        return same(nativeMatrix,result)?nativeMatrix:result;
    }
    private static OpenMatrix4f base(float partial,float previous,float yaw,float scale){
        return MathUtils.getModelMatrixIntegral(0,0,0,0,0,0,0,0,previous,yaw,partial,scale,scale,scale);
    }
    private static boolean same(OpenMatrix4f a,OpenMatrix4f b){
        return close(a.m00,b.m00)&&close(a.m01,b.m01)&&close(a.m02,b.m02)&&close(a.m03,b.m03)
                &&close(a.m10,b.m10)&&close(a.m11,b.m11)&&close(a.m12,b.m12)&&close(a.m13,b.m13)
                &&close(a.m20,b.m20)&&close(a.m21,b.m21)&&close(a.m22,b.m22)&&close(a.m23,b.m23)
                &&close(a.m30,b.m30)&&close(a.m31,b.m31)&&close(a.m32,b.m32)&&close(a.m33,b.m33);
    }
    private static boolean close(float x,float y){return Math.abs(x-y)<=1e-5F;}
}
