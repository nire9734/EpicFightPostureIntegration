package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import java.util.UUID;
import dev.nire9734.epicfightposture.animation.registry.ExecutionVisualBinding;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Dedicated server-confirmed victim lease, not the posture HUD flag. */
public record ExecutionProtectionPacket(int entityId, UUID uuid, boolean active, ExecutionVisualBinding visualBinding) {
    public static void encode(ExecutionProtectionPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.entityId());
        buf.writeUUID(packet.uuid());
        buf.writeBoolean(packet.active());
        var binding=packet.active()?packet.visualBinding():null;
        buf.writeBoolean(binding!=null);
        if(binding!=null){
            buf.writeUtf(binding.executorClip(),ExecutionVisualBinding.MAX_ID);
            buf.writeUtf(binding.victimClip(),ExecutionVisualBinding.MAX_ID);
            buf.writeUtf(binding.victimDigest(),64);
        }
    }
    public static ExecutionProtectionPacket decode(FriendlyByteBuf buf) {
        int id=buf.readVarInt();UUID uuid=buf.readUUID();boolean active=buf.readBoolean();
        ExecutionVisualBinding binding=buf.readBoolean()?new ExecutionVisualBinding(
                buf.readUtf(ExecutionVisualBinding.MAX_ID),buf.readUtf(ExecutionVisualBinding.MAX_ID),buf.readUtf(64)):null;
        return new ExecutionProtectionPacket(id,uuid,active,active?binding:null);
    }
    public static void handle(ExecutionProtectionPacket packet, Supplier<NetworkEvent.Context> context) {
        ClientExecutionProtection.receive(packet.entityId(), packet.uuid(), packet.active(),packet.visualBinding());
        context.get().setPacketHandled(true);
    }
}
