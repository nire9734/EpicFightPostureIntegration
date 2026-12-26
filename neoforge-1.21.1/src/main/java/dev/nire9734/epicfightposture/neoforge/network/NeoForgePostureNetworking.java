package dev.nire9734.epicfightposture.neoforge.network;

import dev.nire9734.epicfightposture.NetworkProtocol;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import dev.nire9734.epicfightposture.client.ServerVersionNotice;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeAutoCompatibility;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.minecraft.server.level.ServerPlayer;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererScanRequest;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererRescanRequest;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererScanReport;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererDiscoveryServer;
import dev.nire9734.epicfightposture.neoforge.client.NeoForgeRendererDiscoveryClient;

/**
 * NeoForge 1.21.1 play-phase protocol. ClientPostureStore is plain Java so
 * its packet callback is safe to link on a physical dedicated server.
 */
public final class NeoForgePostureNetworking {
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // NeoForge prints this on its mismatch screen, e.g. "the server wants
        // it to be version: mod 3.5.0 (RUNTIME.4) or later!", instead of an opaque number.
        PayloadRegistrar registrar = event.registrar(NetworkProtocol.VERSION);
        registrar.playToClient(
                NeoForgeServerVersionPayload.TYPE, NeoForgeServerVersionPayload.STREAM_CODEC,
                (payload, context) -> ServerVersionNotice.receive(payload.version()));
        registrar.playToClient(
                ExecutionProtectionPayload.TYPE, ExecutionProtectionPayload.STREAM_CODEC,
                (payload, context) -> ClientExecutionProtection.receive(payload.entityId(), payload.uuid(), payload.active(),payload.visualBinding()));
        registrar.playToClient(
                PostureStatePayload.TYPE, PostureStatePayload.STREAM_CODEC,
                NeoForgePostureNetworking::receiveOnClient);
        registrar.playToClient(
                NeoForgeServerSettingsPayload.TYPE, NeoForgeServerSettingsPayload.STREAM_CODEC,
                NeoForgePostureNetworking::receiveSettingsOnClient);
        registrar.playToClient(
                NeoForgeRendererScanRequest.TYPE, NeoForgeRendererScanRequest.STREAM_CODEC,
                (packet, context) -> NeoForgeRendererDiscoveryClient.replyToServer(packet.nonce()));
        registrar.playToServer(
                NeoForgeRendererScanReport.TYPE, NeoForgeRendererScanReport.STREAM_CODEC,
                (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        NeoForgeRendererDiscoveryServer.acceptReport(player, packet);
                    }
                });
        registrar.playToServer(
                NeoForgeRendererRescanRequest.TYPE, NeoForgeRendererRescanRequest.STREAM_CODEC,
                (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        NeoForgeRendererDiscoveryServer.requestReloadScan(player);
                    }
                });
    }

    private static void receiveSettingsOnClient(NeoForgeServerSettingsPayload payload, IPayloadContext context) {
        NeoForgeServerSettings.applyRemoteSnapshot(payload.snapshot());
        // Providers can be rebuilt during a previous integrated-server world unload.
        NeoForgeAutoCompatibility.recoverClientRegistrationsOnWorldJoin();
    }

    private static void receiveOnClient(PostureStatePayload payload, IPayloadContext context) {
        // NeoForge's default payload handler thread is the logical main thread.
        if (payload.present()) {
            // ClientPostureStore drops malformed snapshots for both loaders.
            ClientPostureStore.update(payload.entityId(), payload.uuid(),
                    payload.current(), payload.max(), payload.broken());
        } else {
            ClientPostureStore.remove(payload.entityId(), payload.uuid());
        }
    }

    private NeoForgePostureNetworking() {}
}
