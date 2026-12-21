package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Server-owned explicit discovery. Does not request client model information or invoke CE resolvers. */
public final class AnimationAuditCommand {
    private AnimationAuditCommand(){}
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher){
        dispatcher.register(Commands.literal("efpi_animation_audit").requires(s->s.hasPermission(2))
                .then(Commands.argument("target",EntityArgument.entity()).executes(c->{
                    var source=c.getSource();
                    var player=source.getPlayerOrException();
                    var entity=EntityArgument.getEntity(c,"target");
                    if(!(entity instanceof Mob mob)||!mob.isAlive()||mob.level()!=player.level()
                            ||mob.distanceToSqr(player)>32*32){
                        source.sendFailure(Component.literal("Select a living Mob within 32 blocks in this level."));
                        return 0;
                    }
                    var target=EpicFightCapabilities.getEntityPatch(mob,LivingEntityPatch.class);
                    var executor=EpicFightCapabilities.getEntityPatch(player,LivingEntityPatch.class);
                    var lines=RuntimeAnimationRegistry.audit(target,executor);
                    for(String line:lines)LogUtils.getLogger().info("[EFPI-ANIM-AUDIT] {}",line);
                    source.sendSuccess(()->Component.literal("[EFPI] Animation audit: "+lines.size()
                            +" lines in latest.log (EFPI-ANIM-AUDIT). No gameplay changes."),false);
                    return 1;
                })));
    }
}
