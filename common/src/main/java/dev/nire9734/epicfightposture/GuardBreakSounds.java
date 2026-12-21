package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import yesman.epicfight.world.capabilities.entitypatch.boss.BossPatch;

/** Server-only fallback for a confirmed EFPI PvE break, never a replacement for native SE. */
public final class GuardBreakSounds {
    private static final ResourceLocation NORMAL = ResourceLocation.fromNamespaceAndPath("epicfight", "sfx.neutralize_mobs");
    private static final ResourceLocation BOSS = ResourceLocation.fromNamespaceAndPath("epicfight", "sfx.neutralize_bosses");
    // Separate IDs reference Epic Fight's sound assets without modifying native EF playback volume.
    public static final String NORMAL_PATH = "sfx.guard_break_mobs";
    public static final String BOSS_PATH = "sfx.guard_break_bosses";
    public static final ResourceLocation FALLBACK_NORMAL = ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", NORMAL_PATH);
    public static final ResourceLocation FALLBACK_BOSS = ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", BOSS_PATH);

    public static boolean isFallbackSound(ResourceLocation id) {
        return FALLBACK_NORMAL.equals(id) || FALLBACK_BOSS.equals(id);
    }

    private static final TagKey<EntityType<?>> FORGE_BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("forge", "bosses"));
    private static final TagKey<EntityType<?>> COMMON_BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    // Entries live only until the corresponding server tick ends or that server stops.
    private static final Map<MinecraftServer, GuardBreakSoundBatch<LivingEntity>> BATCHES = new WeakHashMap<>();

    private static synchronized GuardBreakSoundBatch<LivingEntity> batch(MinecraftServer server) {
        return BATCHES.computeIfAbsent(server, ignored -> new GuardBreakSoundBatch<>());
    }

    private static synchronized GuardBreakSoundBatch<LivingEntity> remove(MinecraftServer server) {
        return BATCHES.remove(server);
    }

    public static void confirmed(LivingEntity entity, Object patch) {
        if (entity instanceof Player || !entity.isAlive() || !(entity.level() instanceof ServerLevel level)
                || !level.getServer().isSameThread()) return;
        boolean boss = GuardBreakSoundBatch.isBoss(entity.getType().is(FORGE_BOSSES),
                entity.getType().is(COMMON_BOSSES), patch instanceof BossPatch<?>);
        batch(level.getServer()).confirm(entity, boss);
    }

    /** Observe only EF's neutralize sounds emitted by this exact patch owner. */
    public static void observeNative(LivingEntity entity, SoundEvent sound) {
        if (entity == null || entity instanceof Player || sound == null
                || !(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        ResourceLocation id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
        if (!NORMAL.equals(id) && !BOSS.equals(id)) return;
        batch(level.getServer()).observeNative(entity);
    }

    public static void flush(MinecraftServer server) {
        GuardBreakSoundBatch<LivingEntity> batch = remove(server);
        if (batch == null) return;
        batch.drain().forEach((entity, boss) -> HookGuard.run("guard break sound playback", () -> {
            if (!entity.isAlive() || entity.isRemoved() || !(entity.level() instanceof ServerLevel level)
                    || level.getServer() != server) return;
            ResourceLocation id = boss ? FALLBACK_BOSS : FALLBACK_NORMAL;
            BuiltInRegistries.SOUND_EVENT.getOptional(id).ifPresent(sound ->
                    level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                            sound, entity.getSoundSource(), 3.0F, 1.0F));
        }));
    }

    public static void clear(MinecraftServer server) {
        remove(server);
    }

    private GuardBreakSounds() {}
}
