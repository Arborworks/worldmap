package dev.danielstephenson.arbor.worldmap;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * Tiny HTTP server (JDK built-in). GET /data/** serves tiles, GET /events is Server-Sent Events, GET / serves the
 * viewer from the data dir's sibling "viewer" if present. Binds to the configured address (default 127.0.0.1).
 */
public final class WorldmapServer {
    private final HttpServer http;
    private final TileStore tiles;
    private final List<OutputStream> clients = new CopyOnWriteArrayList<>();

    public WorldmapServer(String host, int port, TileStore tiles) throws IOException {
        this.tiles = tiles;
        this.http = HttpServer.create(new InetSocketAddress(host, port), 32);
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "worldmap-http");
            t.setDaemon(true);
            return t;
        }));
        http.createContext("/data/", this::data);
        http.createContext("/events", this::events);
    }

    public void start() {
        http.start();
    }

    public void stop() {
        for (OutputStream c : clients) try { c.close(); } catch (IOException ignored) { }
        clients.clear();
        http.stop(0);
    }

    private void data(HttpExchange x) throws IOException {
        String rel = x.getRequestURI().getPath().substring("/data/".length());
        var bytes = tiles.read(rel);
        if (bytes.isEmpty()) { x.sendResponseHeaders(404, -1); x.close(); return; }
        x.getResponseHeaders().add("Content-Type", rel.endsWith(".json") ? "application/json" : rel.endsWith(".png") ? "image/png" : "application/octet-stream");
        x.getResponseHeaders().add("Cache-Control", "no-cache");
        x.sendResponseHeaders(200, bytes.get().length);
        try (OutputStream o = x.getResponseBody()) { o.write(bytes.get()); }
    }

    private void events(HttpExchange x) throws IOException {
        x.getResponseHeaders().add("Content-Type", "text/event-stream");
        x.getResponseHeaders().add("Cache-Control", "no-cache");
        x.sendResponseHeaders(200, 0);
        OutputStream o = x.getResponseBody();
        clients.add(o);
        write(o, "hello", "{\"v\":1}");
    }

    /** Broadcasts one SSE event (see docs/FORMAT.md). Dead clients are dropped. */
    public void emit(String event, String json) {
        for (OutputStream o : clients) {
            try { write(o, event, json); } catch (IOException e) { clients.remove(o); }
        }
    }

    private static void write(OutputStream o, String event, String json) throws IOException {
        o.write(("event: " + event + "\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8));
        o.flush();
    }
}
