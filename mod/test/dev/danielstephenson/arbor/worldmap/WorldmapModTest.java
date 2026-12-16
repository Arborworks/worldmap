package dev.danielstephenson.arbor.worldmap;

import dev.danielstephenson.arbor.api.Events;
import dev.danielstephenson.arbor.api.ModConfig;
import dev.danielstephenson.arbor.api.ModContext;
import dev.danielstephenson.arbor.api.Player;
import dev.danielstephenson.arbor.api.Server;
import dev.danielstephenson.arbor.fakes.Fakes;
import java.net.ServerSocket;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Plain checks (no game): ticks that arrive around the server stopping do not throw. */
public final class WorldmapModTest {
    static int failures;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) {
            failures++;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            port = s.getLocalPort();
        }
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("wm-test");
        Consumer<Server>[] tick = new Consumer[1];
        Consumer<Server>[] stopping = new Consumer[1];
        Map<String, Fakes.Handler> ev = new HashMap<>();
        ev.put("onTick", a -> { tick[0] = (Consumer<Server>) a[0]; return null; });
        ev.put("onServerStopping", a -> { stopping[0] = (Consumer<Server>) a[0]; return null; });
        Events events = Fakes.proxy(Events.class, ev);
        ModConfig cfg = Fakes.proxy(ModConfig.class, Map.of(
                "getBoolean", a -> "enabled".equals(a[0]) ? true : a[1],
                "getInt", a -> "port".equals(a[0]) ? port : a[1],
                "get", a -> "data-dir".equals(a[0]) ? dir.toString() : a[1]));
        Player p = Fakes.proxy(Player.class, Map.of("name", a -> "Bob", "uuid", a -> java.util.UUID.randomUUID(), "location", a -> new dev.danielstephenson.arbor.api.Location("minecraft:overworld", 1, 2, 3, 0f, 0f)));
        Server srv = Fakes.proxy(Server.class, Map.of("players", a -> List.of(p), "tickCount", a -> 10L));
        ModContext ctx = Fakes.proxy(ModContext.class, Map.of("config", a -> cfg, "events", a -> events, "server", a -> srv));
        new WorldmapMod().onLoad(ctx);
        check(tick[0] != null && stopping[0] != null, "the mod started and registered its listeners");
        Server tickServer = Fakes.proxy(Server.class, Map.of("tickCount", a -> 10L));
        tick[0].accept(tickServer);
        stopping[0].accept(srv);
        boolean threw = false;
        try {
            tick[0].accept(tickServer);   // a tick that still arrives after the stop
        } catch (RuntimeException e) {
            threw = true;
            System.out.println("     " + e);
        }
        check(!threw, "a tick after the server stopped does not throw");
        try (var w = java.nio.file.Files.walk(dir)) {
            w.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        }
        if (failures > 0) {
            System.out.println(failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("WorldmapModTest: PASS");
    }
}
