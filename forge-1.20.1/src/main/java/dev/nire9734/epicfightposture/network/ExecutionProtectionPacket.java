package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Dedicated server-confirmed victim lease, not the posture HUD flag. */
public record ExecutionProtectionPacket(int entityId, UUID uuid, boolean active) {
    public static void encode(ExecutionProtectionPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.entityId());
        buf.writeUUID(packet.uuid());
        buf.writeBoolean(packet.active());
    }
    public static ExecutionProtectionPacket decode(FriendlyByteBuf buf) {
        return new ExecutionProtectionPacket(buf.readVarInt(), buf.readUUID(), buf.readBoolean());
    }
    public static void handle(ExecutionProtectionPacket packet, Supplier<NetworkEvent.Context> context) {
        ClientExecutionProtection.receive(packet.entityId(), packet.uuid(), packet.active());
        context.get().setPacketHandled(true);
    }
}
