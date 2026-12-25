package dev.nire9734.epicfightposture.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nire9734.epicfightposture.ExecutionInputAuthority;
import dev.nire9734.epicfightposture.ExecutionInputPolicy;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.PostureExecutionEligibility;
import dev.nire9734.epicfightposture.compat.AssassinationTargetTolerance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.shelmarow.combat_evolution.config.CEClientConfig;
import net.shelmarow.combat_evolution.config.CECommonConfig;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.key.CEKeyMappings;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;

/** Client-only right-button routing. No optional addon types or global key-state writes.
 * CE retains the normal packet, server checks, animation selection and task lifecycle. */
public final class ExecutionInputRouter {
    private static final Logger LOG=LoggerFactory.getLogger("EFPI Input");
    private static final int RIGHT=1, PRESS=1;
    private static final String CE="net.shelmarow.combat_evolution.";
    private static final Bridge BRIDGE=Bridge.find();
    private static final Method REAR_SELECTOR=rearSelector();
    private record Reply(WeakReference<LocalPlayer> player,WeakReference<LivingEntity> target,int tick,boolean allowed){}
    private static Reply reply;
    private static boolean nativeHookSeen;
    private static final boolean TRACE=Boolean.getBoolean("efpi.inputDiagnostics");
    private static WeakReference<LocalPlayer> queriedPlayer=new WeakReference<>(null);
    private static int queriedId=-1,queryTick=-100;
    private ExecutionInputRouter(){}

    private static boolean shared(){
        try{return BRIDGE!=null&&CEKeyMappings.EXECUTION.getKey().equals(InputConstants.Type.MOUSE.getOrCreate(RIGHT));}
        catch(RuntimeException|LinkageError failure){return false;}
    }
    private static boolean gameplay(Minecraft mc){
        return mc.player!=null&&mc.level!=null&&mc.getConnection()!=null&&mc.screen==null
                &&mc.player.isAlive()&&!mc.player.isSpectator();
    }
    private static LocalPlayerPatch patch(LocalPlayer player){
        return EpicFightCapabilities.getEntityPatch(player,LocalPlayerPatch.class);
    }
    private static boolean ready(LocalPlayer player,LocalPlayerPatch patch){
        return patch!=null&&patch.isEpicFightMode()&&!player.isUsingItem()
                &&!patch.getEntityState().inaction()
                &&(patch.getEntityState().canUseSkill()||patch.getEntityState().canBasicAttack());
    }
    private static boolean valid(LocalPlayer player,LivingEntity target){
        return target!=null&&target!=player&&target.level()==player.level()&&target.isAlive()
                &&!target.isRemoved()&&!target.isSpectator();
    }
    private static boolean normal(LocalPlayer player,LocalPlayerPatch patch,LivingEntity target){
        if(!CECommonConfig.ENABLED_EXECUTION.get()||!valid(player,target)||!ExecutionRange.allowsExecution(player,target))return false;
        var victim=EpicFightCapabilities.getEntityPatch(target,LivingEntityPatch.class);
        return victim!=null&&PostureExecutionEligibility.isGuardBreakPlaying(victim)
                &&ExecutionHandler.targetIsInRange(player,target,0,ExecutionRange.scaledToTarget(player,target,4),180)
                &&ExecutionHandler.canExecute(player,patch,target,victim);
    }
    private static Method rearSelector(){
        try{return ExecutionHandler.class.getMethod("getAssassinationTarget",Player.class,HitResult.class);}
        catch(ReflectiveOperationException|LinkageError|RuntimeException failure){return null;}
    }
    private static LivingEntity rear(Minecraft mc,LocalPlayerPatch patch){
        var player=mc.player;
        if(!CECommonConfig.ENABLED_ASSASSINATION.get())return null;
        try{
            LivingEntity target=REAR_SELECTOR!=null?(LivingEntity)REAR_SELECTOR.invoke(null,player,mc.hitResult)
                    :AssassinationTargetTolerance.legacy(player,2);
            if(!valid(player,target)||!ExecutionRange.allowsAssassination(player,target)
                    ||!ExecutionHandler.isBehindTarget(player,target,ExecutionRange.assassinationCallRange(player,target,2)))return null;
            var victim=EpicFightCapabilities.getEntityPatch(target,LivingEntityPatch.class);
            return victim!=null&&ExecutionHandler.canExecute(player,patch,target,victim)?target:null;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return null;}
    }
    public static void observeReply(int id,boolean eligible){
        try{
            var mc=Minecraft.getInstance();
            if(mc.player!=null&&mc.level!=null&&mc.level.getEntity(id) instanceof LivingEntity entity)
                reply=new Reply(new WeakReference<>(mc.player),new WeakReference<>(entity),mc.player.tickCount,eligible);
            else reply=null;
        }catch(RuntimeException|LinkageError failure){reply=null;}
    }
    private static boolean confirmed(LocalPlayer player,LivingEntity target){
        Reply r=reply;
        return target!=null&&r!=null&&ExecutionInputPolicy.freshReply(player.tickCount,r.tick(),
                r.player().get()==player,r.target().get()==target,r.allowed());
    }

    /** Invoked before the game maps the physical mouse press to any item/skill.
     * A rejection before dispatch leaves the event completely untouched. */
    public static boolean mouse(int button,int action){
        if(button!=RIGHT||action!=PRESS||!nativeHookSeen||!shared())return false;
        var mc=Minecraft.getInstance();
        if(!gameplay(mc))return false;
        try{
            var player=mc.player;var patch=patch(player);
            if(ExecutionInputAuthority.active(patch)){if(TRACE)LOG.info("[EFPI-INPUT] ACTIVE_EXECUTION");return true;}
            if(!ready(player,patch))return false;
            var rear=rear(mc,patch);
            var normalTarget=ExecutionRange.executionLook(player,4);
            boolean normal=normal(player,patch,normalTarget);
            var route=ExecutionInputPolicy.decide(true,true,false,true,normal,confirmed(player,rear));
            if(TRACE)LOG.info("[EFPI-INPUT] route={} normal={} rearConfirmed={}",route,normal,confirmed(player,rear));
            if(route==ExecutionInputPolicy.Route.ORIGINAL)return false;
            int id=route==ExecutionInputPolicy.Route.ASSASSINATION?rear.getId():-1;
            // New Forge CE uses an aimed ID; legacy NeoForge uses no argument.
            // The same packet and server callback are used, not a synthetic execution.
            return BRIDGE.sendExecution(id);
        }catch(RuntimeException|LinkageError failure){return false;}
    }

    /** Replace only CE's shared-right-button queue. On separate bindings the native
     * key handler is untouched. Do not synthesize clicks or release unrelated keys. */
    public static boolean nativeTick(){
        nativeHookSeen=true;
        if(!shared())return false;
        var mc=Minecraft.getInstance();
        try{
            for(int i=0;i<32&&CEKeyMappings.EXECUTION.consumeClick();i++){}
            if(!gameplay(mc)) {reply=null;return true;}
            var player=mc.player;var patch=patch(player);
            // Normally CE HUD already requests eligibility every 8 ticks.
            // With the icon hidden, request the same native check at a bounded rate.
            if(!CEClientConfig.ASSASSINATION_ICON_DISPLAY.get()&&ready(player,patch)){
                var target=rear(mc,patch);
                if(target!=null&&(queriedPlayer.get()!=player||player.tickCount-queryTick>=10)){
                    queriedPlayer=new WeakReference<>(player);queriedId=target.getId();queryTick=player.tickCount;
                    BRIDGE.query(queriedId);
                }
            }
        }catch(RuntimeException|LinkageError failure){reply=null;}
        return true;
    }

    /** Stable CE API names; exact packet signatures differ by audited version.
     * An absent signature means the old CE input path stays intact. */
    private record Bridge(Constructor<?> execution,boolean aimed,Constructor<?> query,Method send) {
        static Bridge find(){
            try{
                Class<?> packet=Class.forName(CE+"network.client.C2STryExecutionPacket");
                Constructor<?> ctor; boolean aimed;
                try{ctor=packet.getConstructor(Integer.class);aimed=true;}
                catch(NoSuchMethodException ignored){ctor=packet.getConstructor();aimed=false;}
                var query=Class.forName(CE+"network.client.C2SRequestAssassinationEligibilityPacket").getConstructor(int.class);
                Method send=Class.forName(CE+"network.CENetworkHandler").getMethod("sendToServer",Object[].class);
                return new Bridge(ctor,aimed,query,send);
            }catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return null;}
        }
        boolean sendExecution(int target){
            final Object packet;
            try{packet=aimed?execution.newInstance(Integer.valueOf(target)):execution.newInstance();}
            catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return false;}
            try{send.invoke(null,(Object)new Object[]{packet});return true;}
            catch(InvocationTargetException uncertain){
                // A send may already have occurred. Do not permit a second action
                // on this physical click or automatically replay it.
                LOG.warn("CE input dispatch failed after invocation",uncertain.getCause());return true;
            }catch(ReflectiveOperationException|RuntimeException|LinkageError failure){return false;}
        }
        void query(int id){
            try{send.invoke(null,(Object)new Object[]{query.newInstance(id)});}
            catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){}
        }
    }
}
