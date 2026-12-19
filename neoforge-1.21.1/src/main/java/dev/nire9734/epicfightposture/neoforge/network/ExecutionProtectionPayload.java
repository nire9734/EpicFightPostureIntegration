package dev.nire9734.epicfightposture.neoforge.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Dedicated server-confirmed victim lease, not the posture HUD flag. */
public record ExecutionProtectionPayload(int entityId, UUID uuid, boolean active) implements CustomPacketPayload {
    public static final Type<ExecutionProtectionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", "execution_protection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExecutionProtectionPayload> STREAM_CODEC =
            StreamCodec.of(ExecutionProtectionPayload::encode, ExecutionProtectionPayload::decode);
    private static void encode(RegistryFriendlyByteBuf buf, ExecutionProtectionPayload value) {
        buf.writeVarInt(value.entityId());
        buf.writeUUID(value.uuid());
        buf.writeBoolean(value.active());
    }
    private static ExecutionProtectionPayload decode(RegistryFriendlyByteBuf buf) {
        return new ExecutionProtectionPayload(buf.readVarInt(), buf.readUUID(), buf.readBoolean());
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
