package dev.nire9734.efpimobscan;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Mod("efpi_mob_scan")
public final class MobScan {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int DEFAULT_TICKS = 40;
    private static final int GAP_TICKS = 10;
    private Session scan;

    public MobScan() {
        MinecraftForge.EVENT_BUS.addListener(this::commands);
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::stopping);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efpi_test")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("scan")
                .executes(ctx -> start(ctx.getSource(), DEFAULT_TICKS, ""))
                .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 600))
                    .executes(ctx -> start(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "ticks"), ""))))
            .then(Commands.literal("scan_from")
                .then(Commands.argument("entity_id", ResourceLocationArgument.id())
                    .suggests((ctx, builder) -> {
                        for (ResourceLocation id : ForgeRegistries.ENTITY_TYPES.getKeys()) {
                            String value = id.toString();
                            if (value.startsWith(builder.getRemaining())) builder.suggest(value);
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> start(ctx.getSource(), DEFAULT_TICKS, ResourceLocationArgument.getId(ctx, "entity_id").toString()))
                    .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 600))
                        .executes(ctx -> start(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "ticks"),
                            ResourceLocationArgument.getId(ctx, "entity_id").toString())))))
            .then(Commands.literal("status").executes(ctx -> {
                tell(ctx.getSource(), scan == null ? "No active scan." : scan.status());
                return 1;
            }))
            .then(Commands.literal("stop").executes(ctx -> {
                if (scan == null) { tell(ctx.getSource(), "No active scan."); return 0; }
                finish("STOPPED");
                tell(ctx.getSource(), "Scan stopped.");
                return 1;
            })));
    }

    private int start(CommandSourceStack source, int ticks, String from) {
        if (scan != null) { tell(source, "Already scanning. Use /efpi_test stop first."); return 0; }
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            tell(source, "Run as an operator player in a disposable test world."); return 0;
        }
        if (!player.isCreative() && !player.isSpectator()) {
            tell(source, "Switch to creative or spectator mode first."); return 0;
        }
        if (!from.isEmpty() && ResourceLocation.tryParse(from) == null) {
            tell(source, "Invalid entity ID."); return 0;
        }
        var all = ForgeRegistries.ENTITY_TYPES.getKeys().stream()
            .sorted(Comparator.comparing(ResourceLocation::toString)).toList();
        if (!from.isEmpty() && all.stream().noneMatch(id -> id.toString().equals(from))) {
            tell(source, "Unknown entity ID: " + from); return 0;
        }
        var ids = all.stream().filter(id -> id.toString().compareTo(from) >= 0).toList();
        Vec3 pos = player.position().add(8, 0, 0);
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("efpi_mob_scan");
            Files.createDirectories(dir);
            Path file = dir.resolve("scan-" + Instant.now().toEpochMilli() + ".tsv");
            Files.writeString(file, "entity_id\tstatus\tdetail\n", StandardOpenOption.CREATE_NEW);
            scan = new Session(source.getServer(), player.serverLevel(), player.getUUID(), pos, ids, ticks, file);
            tell(source, "Started: " + ids.size() + " registry entries, " + ticks + " ticks per living entity. Stay near the start position. Log: " + file);
            return 1;
        } catch (IOException e) {
            LOG.error("Cannot create scan report", e);
            tell(source, "Cannot create report: " + e.getMessage()); return 0;
        }
    }

    private void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || scan == null) return;
        Session s = scan;
        ServerPlayer player = s.server.getPlayerList().getPlayer(s.owner);
        if (player == null || player.serverLevel() != s.level || player.position().distanceToSqr(s.pos) > 48*48) {
            finish("OWNER_LEFT_AREA"); return;
        }
        if (s.active != null) {
            if (s.active.isRemoved()) {
                record(s, s.current, "REMOVED_EARLY", "before " + s.ticks + " ticks");
                s.active = null; s.wait = GAP_TICKS;
            } else if (--s.wait <= 0) {
                cleanup(s.active);
                record(s, s.current, "OBSERVED", "spawned for " + s.ticks + " ticks");
                s.active = null; s.wait = GAP_TICKS;
            }
            return;
        }
        if (s.wait > 0) { s.wait--; return; }
        if (s.index >= s.ids.size()) { finish("COMPLETE"); return; }
        ResourceLocation id = s.ids.get(s.index++);
        s.current = id;
        if (id.equals(EntityType.getKey(EntityType.PLAYER))) { record(s,id,"SKIPPED","player"); return; }
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        if (type == null) { record(s,id,"SKIPPED","missing registry entry"); return; }
        if (!type.canSummon()) { record(s,id,"SKIPPED","not summonable"); return; }
        Entity created = null;
        try {
            record(s,id,"START","creating entity");
            created = type.create(s.level);
            if (!(created instanceof LivingEntity living) || type == EntityType.ARMOR_STAND) {
                if (created != null) cleanup(created);
                record(s,id,created == null ? "CREATE_FAILED" : "SKIPPED","null factory or non-mob entity");
                return;
            }
            created.moveTo(s.pos.x, s.pos.y, s.pos.z, 0F, 0F);
            if (living instanceof Mob mob) {
                mob.finalizeSpawn(s.level, s.level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null, null);
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            created.setInvulnerable(true);
            if (!s.level.tryAddFreshEntityWithPassengers(created)) {
                cleanup(created); record(s,id,"SPAWN_REJECTED","server refused entity"); return;
            }
            s.active = created; s.wait = s.ticks;
            if (s.index % 25 == 0) player.sendSystemMessage(Component.literal(s.status()));
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable error) {
            if (created != null) cleanup(created);
            LOG.warn("Mob scan failed for {}", id, error);
            record(s,id,"ERROR",error.getClass().getName() + ": " + error.getMessage());
            s.wait = GAP_TICKS;
        }
    }

    private void stopping(ServerStoppingEvent event) { if (scan != null) finish("SERVER_STOPPED"); }

    private void finish(String reason) {
        Session s = scan;
        if (s == null) return;
        scan = null;
        if (s.active != null) {
            cleanup(s.active);
            record(s,s.current,"INTERRUPTED",reason);
        }
        record(s,null,reason,s.index + "/" + s.ids.size());
        ServerPlayer player = s.server.getPlayerList().getPlayer(s.owner);
        if (player != null) player.sendSystemMessage(Component.literal("EFPI scan: " + reason + ". " + s.file));
    }

    private static void cleanup(Entity entity) {
        try {
            for (Entity passenger : List.copyOf(entity.getPassengers())) cleanup(passenger);
            entity.discard();
        } catch (VirtualMachineError fatal) { throw fatal; }
        catch (Throwable e) { LOG.warn("Could not discard scan entity", e); }
    }

    private static void record(Session s, ResourceLocation id, String status, String detail) {
        try {
            Files.writeString(s.file, (id == null ? "# session" : id.toString()) + "\t" + status + "\t"
                + String.valueOf(detail).replace('\t',' ').replace('\n',' ').replace('\r',' ') + "\n",
                StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.error("Failed to append scan report", e);
        }
    }

    private static void tell(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
    }

    private static final class Session {
        final MinecraftServer server;
        final ServerLevel level;
        final UUID owner;
        final Vec3 pos;
        final List<ResourceLocation> ids;
        final int ticks;
        final Path file;
        int index, wait;
        Entity active;
        ResourceLocation current;
        Session(MinecraftServer server, ServerLevel level, UUID owner, Vec3 pos,
                List<ResourceLocation> ids, int ticks, Path file) {
            this.server=server; this.level=level; this.owner=owner; this.pos=pos;
            this.ids=ids; this.ticks=ticks; this.file=file;
        }
        String status() { return "EFPI scan: " + index + "/" + ids.size() + ", current: " + current; }
    }
}
