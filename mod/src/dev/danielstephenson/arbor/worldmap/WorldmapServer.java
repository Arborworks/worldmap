package dev.danielstephenson.arbor.worldmap;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Tiny HTTP server (JDK built-in). GET /data/** serves tiles and GET /events is Server-Sent Events. Binds to the
 * configured address (default 127.0.0.1). Limits: at most {@link #MAX_REQUESTS} requests at once (503 beyond), at most
 * {@link #MAX_STREAMS} event streams, GET only, and a stream that falls behind is dropped, so a slow browser never holds
 * up the caller of {@link #emit} (the game thread).
 */
public final class WorldmapServer {
    public static final int MAX_REQUESTS = 64;
    public static final int MAX_STREAMS = 16;
    static final int QUEUE = 64;

    private final HttpServer http;
    private final TileStore tiles;
    private final Semaphore requests = new Semaphore(MAX_REQUESTS);
    private final List<Stream> clients = new CopyOnWriteArrayList<>();

    /** One event stream: emit() only offers to the queue; the request thread owns all writing. */
    private static final class Stream {
        final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(QUEUE);
        volatile boolean dead;
    }

    public WorldmapServer(String host, int port, TileStore tiles) throws IOException {
        this.tiles = tiles;
        // A client that sends its request very slowly is cut off after 10 s (JDK server property; set once, unless the owner set it).
        if (System.getProperty("sun.net.httpserver.maxReqTime") == null) System.setProperty("sun.net.httpserver.maxReqTime", "10");
        this.http = HttpServer.create(new InetSocketAddress(host, port), 32);
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "worldmap-http");
            t.setDaemon(true);
            return t;
        }));
        http.createContext("/data/", x -> guarded(x, this::data));
        http.createContext("/events", x -> guarded(x, this::events));
    }

    public int port() {
        return http.getAddress().getPort();
    }

    public void start() {
        http.start();
    }

    public void stop() {
        for (Stream c : clients) c.dead = true;
        clients.clear();
        http.stop(0);
    }

    private interface Handler { void handle(HttpExchange x) throws IOException; }

    private void guarded(HttpExchange x, Handler h) throws IOException {
        try {
            if (!"GET".equals(x.getRequestMethod())) {
                x.getResponseHeaders().add("Allow", "GET");
                x.sendResponseHeaders(405, -1);
                return;
            }
            if (!requests.tryAcquire()) {
                x.sendResponseHeaders(503, -1);
                return;
            }
            try {
                h.handle(x);
            } finally {
                requests.release();
            }
        } catch (IOException | RuntimeException e) {
            try { x.sendResponseHeaders(500, -1); } catch (IOException | RuntimeException ignored) { }
        } finally {
            x.close();
        }
    }

    private void data(HttpExchange x) throws IOException {
        String rel = x.getRequestURI().getPath().substring("/data/".length());
        var bytes = tiles.read(rel);
        if (bytes.isEmpty()) { x.sendResponseHeaders(404, -1); return; }
        x.getResponseHeaders().add("Content-Type", rel.endsWith(".json") ? "application/json" : rel.endsWith(".png") ? "image/png" : "application/octet-stream");
        x.getResponseHeaders().add("Cache-Control", "no-cache");
        x.getResponseHeaders().add("X-Content-Type-Options", "nosniff");
        x.sendResponseHeaders(200, bytes.get().length);
        try (OutputStream o = x.getResponseBody()) { o.write(bytes.get()); }
    }

    private void events(HttpExchange x) throws IOException {
        if (clients.size() >= MAX_STREAMS) { x.sendResponseHeaders(503, -1); return; }
        x.getResponseHeaders().add("Content-Type", "text/event-stream");
        x.getResponseHeaders().add("Cache-Control", "no-cache");
        x.getResponseHeaders().add("X-Content-Type-Options", "nosniff");
        x.sendResponseHeaders(200, 0);
        Stream s = new Stream();
        clients.add(s);
        try (OutputStream o = x.getResponseBody()) {
            write(o, "hello", "{\"v\":1}");
            while (!s.dead) {
                byte[] msg = s.queue.poll(15, TimeUnit.SECONDS);
                if (msg == null) msg = ": ping\n\n".getBytes(StandardCharsets.UTF_8);   // keeps the stream alive, notices a gone browser
                o.write(msg);
                o.flush();
            }
        } catch (IOException e) {
            // browser went away
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            s.dead = true;
            clients.remove(s);
        }
    }

    /** Number of open event streams. */
    public int streams() {
        return clients.size();
    }

    /** Queues one SSE event for every stream (see docs/FORMAT.md). Never blocks: a stream whose queue is full is dropped. */
    public void emit(String event, String json) {
        if (clients.isEmpty()) return;
        byte[] msg = ("event: " + event + "\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8);
        for (Stream s : clients) {
            if (!s.queue.offer(msg)) { s.dead = true; clients.remove(s); }
        }
    }

    private static void write(OutputStream o, String event, String json) throws IOException {
        o.write(("event: " + event + "\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8));
        o.flush();
    }
}
