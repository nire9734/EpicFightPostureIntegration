package dev.nire9734.epicfightposture.neoforge.network;

import java.util.UUID;
import dev.nire9734.epicfightposture.animation.registry.ExecutionVisualBinding;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Dedicated server-confirmed victim lease, not the posture HUD flag. */
public record ExecutionProtectionPayload(int entityId, UUID uuid, boolean active, ExecutionVisualBinding visualBinding) implements CustomPacketPayload {
    public static final Type<ExecutionProtectionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", "execution_protection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExecutionProtectionPayload> STREAM_CODEC =
            StreamCodec.of(ExecutionProtectionPayload::encode, ExecutionProtectionPayload::decode);
    private static void encode(RegistryFriendlyByteBuf buf, ExecutionProtectionPayload value) {
        buf.writeVarInt(value.entityId());
        buf.writeUUID(value.uuid());
        buf.writeBoolean(value.active());
        var binding=value.active()?value.visualBinding():null;
        buf.writeBoolean(binding!=null);
        if(binding!=null){
            buf.writeUtf(binding.executorClip(),ExecutionVisualBinding.MAX_ID);
            buf.writeUtf(binding.victimClip(),ExecutionVisualBinding.MAX_ID);
            buf.writeUtf(binding.victimDigest(),64);
            var executor=binding.executor();
            buf.writeBoolean(executor!=null);
            if(executor!=null){
                buf.writeVarInt(executor.entityId());buf.writeUUID(executor.uuid());buf.writeUtf(executor.digest(),64);
            }
        }
    }
    private static ExecutionProtectionPayload decode(RegistryFriendlyByteBuf buf) {
        int id=buf.readVarInt();UUID uuid=buf.readUUID();boolean active=buf.readBoolean();
        ExecutionVisualBinding binding=buf.readBoolean()?new ExecutionVisualBinding(
                buf.readUtf(ExecutionVisualBinding.MAX_ID),buf.readUtf(ExecutionVisualBinding.MAX_ID),buf.readUtf(64)):null;
        if(binding!=null&&buf.readBoolean())
            binding=binding.withExecutor(buf.readVarInt(),buf.readUUID(),buf.readUtf(64));
        return new ExecutionProtectionPayload(id,uuid,active,active?binding:null);
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
