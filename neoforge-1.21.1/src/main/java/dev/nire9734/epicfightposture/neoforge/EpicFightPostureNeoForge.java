package dev.nire9734.epicfightposture.neoforge;

import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.GuardBreakSounds;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.bus.api.IEventBus;
import dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureNetworking;
import dev.nire9734.epicfightposture.neoforge.network.NeoForgeServerSettingsSync;
import net.neoforged.fml.config.ModConfig;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeAutoCompatibility;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererDiscoveryServer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * NeoForge 1.21.1 entry point for the shared EFPI runtime.
 */
@Mod(EpicFightPostureNeoForge.MODID)
public final class EpicFightPostureNeoForge {
    public static final String MODID = "epicfight_posture_integration";
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);
    static {
        SOUNDS.register(GuardBreakSounds.NORMAL_PATH, () -> SoundEvent.createVariableRangeEvent(GuardBreakSounds.FALLBACK_NORMAL));
        SOUNDS.register(GuardBreakSounds.BOSS_PATH, () -> SoundEvent.createVariableRangeEvent(GuardBreakSounds.FALLBACK_BOSS));
    }
    private static final Logger LOGGER = LogUtils.getLogger();

    public EpicFightPostureNeoForge(IEventBus modBus, ModContainer modContainer) {
        SOUNDS.register(modBus);
        prepareConfigDirectory();
        modContainer.registerConfig(ModConfig.Type.COMMON, NeoForgePostureConfig.SPEC,
                MODID + "/server.toml");
        if (FMLEnvironment.dist == Dist.CLIENT) {
            modContainer.registerConfig(ModConfig.Type.CLIENT, NeoForgePostureClientConfig.SPEC,
                    MODID + "/client.toml");
            dev.nire9734.epicfightposture.neoforge.client.NeoForgeClientConfigRegistration.register(modContainer);
        }
        modBus.addListener(NeoForgePostureNetworking::registerPayloads);
        NeoForgeServerSettingsSync.register(modBus);
        NeoForgeRendererDiscoveryServer.bootstrap();
        NeoForgeAutoCompatibility.register();
        NeoForgePostureServerEvents.register();
        ExecutionRange.install(NeoForgeServerSettings::serverExecutionRangeMultiplier,
                NeoForgeServerSettings::clientExecutionRangeMultiplier);
        ExecutionRange.installPvpPolicy(NeoForgeServerSettings::serverPvpEnabled, NeoForgeServerSettings::clientPvpEnabled);
        ExecutionRange.installAssassinationPolicy(NeoForgeServerSettings::serverPvpAssassinationEnabled, NeoForgeServerSettings::clientPvpAssassinationEnabled);
    }

    private static void prepareConfigDirectory() {
        Path modDirectory = FMLPaths.CONFIGDIR.get().resolve(MODID);
        try {
            Files.createDirectories(modDirectory);
        } catch (IOException exception) {
            LOGGER.warn("Failed to prepare EFPI config directory {}", modDirectory, exception);
        }
    }
}
