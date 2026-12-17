package dev.danielstephenson.arbor.worldmap;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Plain checks of the web side on a loopback port (no game): path safety, limits, privacy modes, JSON escaping. */
public final class WorldmapServerTest {
    static int failures;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failures++;
    }

    static int freePort() throws Exception {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }

    static int get(int port, String path, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + path).toURL().openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        int code = c.getResponseCode();
        try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
            if (in != null) in.readAllBytes();
        }
        return code;
    }

    /** Raw request line, so "..%2f" and "../" reach the server exactly as written. */
    static String raw(int port, String requestLine) throws Exception {
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            s.setSoTimeout(3000);
            s.getOutputStream().write((requestLine + "\r\nHost: x\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("wm-srv");
        Path data = base.resolve("data");
        Files.createDirectories(data.resolve("tiles/overworld/0"));
        Files.createDirectories(data.resolve("lod/overworld/0"));
        Files.writeString(data.resolve("manifest.json"), "{}");
        Files.writeString(data.resolve("tiles/overworld/0/0.bin"), "voxels");
        Files.writeString(data.resolve("lod/overworld/0/0.bin"), "lod");
        Files.writeString(base.resolve("secret.txt"), "secret");
        Files.write(data.resolve("big.bin"), new byte[(int) TileStore.MAX_FILE + 1]);
        boolean linked = true;
        try {
            Files.createSymbolicLink(data.resolve("link.txt"), base.resolve("secret.txt"));
        } catch (Exception e) {
            linked = false;
        }

        // TileStore
        TileStore full = new TileStore(data);
        check(full.read("manifest.json").isPresent(), "a tile file is read");
        check(full.read("../secret.txt").isEmpty(), "../ is refused");
        check(full.read("lod/../../secret.txt").isEmpty(), "a nested ../ is refused");
        check(full.read("manifest.json\0.png").isEmpty(), "a NUL byte is refused (no exception)");
        check(full.read("..\\secret.txt").isEmpty(), "a backslash is refused");
        check(full.read("/etc/passwd").isEmpty(), "an absolute path stays below the root");
        check(full.read("big.bin").isEmpty(), "a file above the size cap is refused");
        if (linked) check(full.read("link.txt").isEmpty(), "a symlink out of the data folder is refused");
        if (linked) {   // the data folder sits behind a link and is created only after the store was made
            Files.createDirectories(base.resolve("disk"));
            Files.createSymbolicLink(base.resolve("mnt"), base.resolve("disk"));
            TileStore late = new TileStore(base.resolve("mnt/late"));
            check(late.read("manifest.json").isEmpty(), "a data folder that does not exist yet serves nothing");
            Files.createDirectories(base.resolve("disk/late"));
            Files.writeString(base.resolve("disk/late/manifest.json"), "{}");
            check(late.read("manifest.json").isPresent(), "a data folder behind a link is served once it exists");
        }
        TileStore height = new TileStore(data, WorldmapPolicy.Mode.HEIGHTMAP);
        check(height.read("tiles/overworld/0/0.bin").isEmpty(), "heightmap mode does not serve voxel tiles");
        check(height.read("lod/overworld/0/0.bin").isPresent(), "heightmap mode still serves the lod tiles");
        check(new TileStore(data, WorldmapPolicy.Mode.SURFACE).read("tiles/overworld/0/0.bin").isPresent(), "surface mode serves tiles");

        // HTTP
        int port = freePort();
        WorldmapServer srv = new WorldmapServer("127.0.0.1", port, full);
        srv.start();
        try {
            check(get(port, "/data/manifest.json", "GET") == 200, "GET a tile is 200");
            check(get(port, "/data/nope.bin", "GET") == 404, "a missing tile is 404");
            check(get(port, "/data/manifest.json", "POST") == 405, "POST is 405");
            check(get(port, "/data/manifest.json", "DELETE") == 405, "DELETE is 405");
            String r = raw(port, "GET /data/../secret.txt HTTP/1.1");
            check(!r.contains("secret") || r.startsWith("HTTP/1.1 404") || r.startsWith("HTTP/1.1 400"), "raw ../ over the wire does not leak: " + r.lines().findFirst().orElse(""));
            r = raw(port, "GET /data/%2e%2e/secret.txt HTTP/1.1");
            check(!r.endsWith("secret"), "encoded %2e%2e does not leak");
            r = raw(port, "GET /data/%00 HTTP/1.1");
            check(r.startsWith("HTTP/1.1 404") || r.startsWith("HTTP/1.1 400"), "an encoded NUL is an error, not a hang");

            // many event streams: capped, then 503
            List<Socket> open = new ArrayList<>();
            for (int i = 0; i < WorldmapServer.MAX_STREAMS; i++) {
                Socket s = new Socket(InetAddress.getLoopbackAddress(), port);
                s.getOutputStream().write("GET /events HTTP/1.1\r\nHost: x\r\n\r\n".getBytes(StandardCharsets.UTF_8));
                open.add(s);
            }
            long until = System.currentTimeMillis() + 3000;
            while (srv.streams() < WorldmapServer.MAX_STREAMS && System.currentTimeMillis() < until) Thread.sleep(20);
            check(srv.streams() == WorldmapServer.MAX_STREAMS, "the stream cap is reached: " + srv.streams());
            check(get(port, "/events", "GET") == 503, "one more event stream is 503");
            check(get(port, "/data/manifest.json", "GET") == 200, "tiles are still served while the streams are open");

            // slow readers (sockets above never read): emitting stays fast and the slow ones are dropped
            long t0 = System.nanoTime();
            String big = "x".repeat(60_000);
            for (int i = 0; i < 2000; i++) srv.emit("players", "{\"players\":[],\"pad\":\"" + big + "\"}");
            long ms = (System.nanoTime() - t0) / 1_000_000;
            check(ms < 2000, "2000 emits to non-reading browsers return at once (" + ms + " ms)");
            until = System.currentTimeMillis() + 20_000;
            while (srv.streams() > 0 && System.currentTimeMillis() < until) Thread.sleep(50);
            check(srv.streams() == 0, "streams that fell behind were dropped: " + srv.streams());
            for (Socket s : open) s.close();
        } finally {
            srv.stop();
        }

        // privacy: markers
        var a = new PlayerMarkers.Entry("11111111-1111-1111-1111-111111111111", "Alice", 1, 2, 3, 0);
        var b = new PlayerMarkers.Entry("22222222-2222-2222-2222-222222222222", "Bob", 4, 5, 6, 90);
        check(new PlayerMarkers(true, "").json(List.of(a, b)).contains("Bob"), "players are shown by default");
        String hid = new PlayerMarkers(true, "bob").json(List.of(a, b));
        check(hid.contains("Alice") && !hid.contains("Bob"), "a player in hide-players is left out (case-insensitive)");
        check(!new PlayerMarkers(true, "22222222-2222-2222-2222-222222222222").json(List.of(a, b)).contains("Bob"), "a player can be hidden by uuid");
        check(new PlayerMarkers(false, "").json(List.of(a, b)).equals("{\"players\":[]}"), "show-players=false shows nobody");
        String evil = new PlayerMarkers(true, "").json(List.of(new PlayerMarkers.Entry("u", "a\\\"}]<script>\n", 0, 0, 0, 0)));
        check(evil.contains("a\\\\\\\"}]\\u003cscript>\\n"), "a name with backslash, quote, < and newline is escaped: " + evil);
        check(!evil.contains("\n"), "no raw newline in an event payload");

        // misc
        check(WorldmapPolicy.isLoopback("127.0.0.1") && WorldmapPolicy.isLoopback("localhost") && WorldmapPolicy.isLoopback("::1"), "loopback addresses are recognised");
        check(!WorldmapPolicy.isLoopback("0.0.0.0") && !WorldmapPolicy.isLoopback("192.168.1.5") && !WorldmapPolicy.isLoopback("127.0.0.1.evil.com"), "other addresses are not loopback");
        check(LiveTiles.safe("../../etc:x").equals(".._.._etc_x"), "a dimension id is one safe folder name");

        try (var w = Files.walk(base)) {
            w.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        }
        if (failures > 0) {
            System.out.println(failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("WorldmapServerTest: PASS");
    }
}
