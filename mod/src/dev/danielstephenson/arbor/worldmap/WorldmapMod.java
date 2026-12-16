package dev.danielstephenson.arbor.worldmap;

import dev.danielstephenson.arbor.api.ArgType;
import dev.danielstephenson.arbor.api.ArborMod;
import dev.danielstephenson.arbor.api.CommandSender;
import dev.danielstephenson.arbor.api.ModContext;
import dev.danielstephenson.arbor.api.Player;
import java.nio.file.Path;
import java.util.Optional;

/** Arbor server mod: live world map over HTTP. Off by default. */
public final class WorldmapMod implements ArborMod {
    private ModContext ctx;
    private WorldmapServer server;
    private LiveTiles live;
    private final ChunkSource chunks = ChunkSource.NONE; // gap: see ChunkSource

    @Override public String id() { return "arbor-worldmap"; }
    @Override public String name() { return "World map"; }
    @Override public String version() { return "0.1.0"; }

    @Override
    public void onLoad(ModContext c) {
        this.ctx = c;
        var cfg = c.config();
        boolean enabled = cfg.getBoolean("enabled", false);
        if (!WorldmapPolicy.allowed(enabled, Optional.empty())) {
            c.logger().info("worldmap is off (set enabled=true in its config to turn it on)");
            return;
        }
        try {
            Path data = Path.of(cfg.get("data-dir", "worldmap-data"));
            server = new WorldmapServer(cfg.get("bind", "127.0.0.1"), cfg.getInt("port", 8123), new TileStore(data));
            server.start();
            c.logger().info("worldmap serving " + data + " (mode " + WorldmapPolicy.mode(cfg.get("mode", "heightmap")) + ")");
        } catch (Exception e) {
            c.logger().info("worldmap could not start: " + e);
            return;
        }
        live = new LiveTiles(BlockColors.load(), Path.of(cfg.get("data-dir", "worldmap-data")));
        c.commands().command("worldmap").permission(2).literal("snapshot", snap -> snap
                .optionalArgument("radius", ArgType.INTEGER).executes(this::snapshot)).register();
        var ev = c.events();
        ev.onTick(s -> { if (s.tickCount() % 10 == 0) players(); });
        // Gap: no unified "block changed" event. Player break/place only; pistons, fire, fluids are missed.
        ev.onBlockBreak(e -> chunkDirty(e.dimension(), e.pos().x() >> 4, e.pos().z() >> 4));
        ev.onBeforeBlockPlace(e -> chunkDirty(e.dimension(), e.pos().x() >> 4, e.pos().z() >> 4));
        ev.onServerStopping(s -> stop());
    }

    /**
     * /worldmap snapshot [radius]: writes live tiles (data/live/..., see LiveTiles) for the loaded chunks within radius (default
     * 8, at most 16) of every player, and tells the viewer to refetch them. Needs Arbor 0.8.0 (Server.chunkSurface).
     */
    private void snapshot(CommandSender sender) {
        int radius = Math.max(0, Math.min(16, sender.args().has("radius") ? sender.args().integer("radius") : 8));
        int written = 0;
        long t0 = System.nanoTime();
        try {
            for (Player p : ctx.server().players()) {
                var at = p.location();
                int pcx = Math.floorDiv((int) Math.floor(at.x()), 16);
                int pcz = Math.floorDiv((int) Math.floor(at.z()), 16);
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (live.write(ctx.server(), at.dimension(), pcx + dx, pcz + dz)) {
                            written++;
                            chunkDirty(at.dimension(), pcx + dx, pcz + dz);
                        }
                    }
                }
            }
        } catch (UnsupportedOperationException e) {
            sender.reply("worldmap snapshot needs Arbor 0.8.0 or later");
            return;
        } catch (java.io.IOException e) {
            sender.reply("worldmap snapshot failed: " + e);
            return;
        }
        String msg = String.format("worldmap snapshot: %d live tiles in %.1f ms", written, (System.nanoTime() - t0) / 1e6);
        ctx.logger().info(msg);
        sender.reply(msg);
    }

    private void chunkDirty(String dim, int cx, int cz) {
        if (server != null) server.emit("chunk", "{\"dim\":\"" + dim + "\",\"cx\":" + cx + ",\"cz\":" + cz + "}");
    }

    private void players() {
        if (server == null) {
            return;   // stopped: a tick can still arrive while the server shuts down
        }
        StringBuilder sb = new StringBuilder("{\"players\":[");
        boolean first = true;
        for (Player p : ctx.server().players()) {
            var l = p.location();
            if (!first) sb.append(',');
            first = false;
            sb.append(String.format("{\"id\":\"%s\",\"name\":\"%s\",\"x\":%.1f,\"y\":%.1f,\"z\":%.1f,\"yaw\":%.0f}",
                    p.uuid(), p.name().replace("\"", ""), l.x(), l.y(), l.z(), l.yaw()));
        }
        server.emit("players", sb.append("]}").toString());
    }

    private void stop() {
        if (server != null) { server.stop(); server = null; }
    }
}
