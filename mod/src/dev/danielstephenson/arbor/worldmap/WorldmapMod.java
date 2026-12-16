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
    /** Most chunks one /worldmap snapshot looks at (the game thread does the work). */
    static final int MAX_SNAPSHOT_CHUNKS = 1500;
    private ModContext ctx;
    private WorldmapServer server;
    private LiveTiles live;
    private PlayerMarkers markers = new PlayerMarkers(false, "");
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
            String bind = cfg.get("bind", "127.0.0.1");
            var mode = WorldmapPolicy.mode(cfg.get("mode", "heightmap"));
            server = new WorldmapServer(bind, cfg.getInt("port", 8123), new TileStore(data, mode));
            server.start();
            markers = new PlayerMarkers(cfg.getBoolean("show-players", true), cfg.get("hide-players", ""));
            c.logger().info("worldmap serving " + data + " (mode " + mode + ") on " + bind + ":" + server.port());
            if (mode == WorldmapPolicy.Mode.HEIGHTMAP && java.nio.file.Files.isDirectory(data.resolve("tiles"))) {
                c.logger().info("worldmap: the data folder has detailed 3D tiles, but mode=heightmap does not serve them. "
                        + "Set mode=surface or mode=full to show them.");
            }
            if (!WorldmapPolicy.isLoopback(bind)) {
                c.logger().info("worldmap WARNING: bind=" + bind + " lets other machines read the map and live player positions, "
                        + "with no login. Keep 127.0.0.1 and put a reverse proxy with a login in front, or accept that it is public.");
            }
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
        if (live == null) { sender.reply("worldmap is stopped"); return; }
        int radius = Math.max(0, Math.min(16, sender.args().has("radius") ? sender.args().integer("radius") : 8));
        int written = 0, tried = 0;
        long t0 = System.nanoTime();
        try {
            for (Player p : ctx.server().players()) {
                var at = p.location();
                int pcx = Math.floorDiv((int) Math.floor(at.x()), 16);
                int pcz = Math.floorDiv((int) Math.floor(at.z()), 16);
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (++tried > MAX_SNAPSHOT_CHUNKS) break;   // keeps one command from stalling the server thread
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
        if (server != null) server.emit("chunk", "{\"dim\":\"" + Json.escape(dim) + "\",\"cx\":" + cx + ",\"cz\":" + cz + "}");
    }

    private void players() {
        if (server == null) {
            return;   // stopped: a tick can still arrive while the server shuts down
        }
        if (server.streams() == 0) return;   // nobody is watching: no work on the game thread
        var all = new java.util.ArrayList<PlayerMarkers.Entry>();
        for (Player p : ctx.server().players()) {
            var l = p.location();
            all.add(new PlayerMarkers.Entry(p.uuid().toString(), p.name(), l.x(), l.y(), l.z(), l.yaw()));
        }
        server.emit("players", markers.json(all));
    }

    private void stop() {
        live = null;
        if (server != null) { server.stop(); server = null; }
    }
}
