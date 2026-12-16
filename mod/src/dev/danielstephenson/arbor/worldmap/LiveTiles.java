package dev.danielstephenson.arbor.worldmap;

import dev.danielstephenson.arbor.api.ChunkSurface;
import dev.danielstephenson.arbor.api.Server;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import javax.imageio.ImageIO;

/**
 * Live top-down tiles of loaded chunks, from Server.chunkSurface (Arbor 0.8.0): one 16 x 16 PNG per chunk at
 * {@code <data>/live/<dimension>/<cx>/<cz>.png}, coloured by BlockColors (the offline renderer's table) with a light
 * height shade (a column higher than the one to its north is brighter, lower is darker). Never loads a chunk. Call on the
 * server thread.
 */
public final class LiveTiles {
    private final BlockColors colors;
    private final Path root;

    public LiveTiles(BlockColors colors, Path dataDir) {
        this.colors = colors;
        this.root = dataDir.toAbsolutePath().normalize().resolve("live");
    }

    /** Writes the tile of one chunk; false when the chunk is not loaded or the dimension is unknown. */
    public boolean write(Server server, String dimension, int cx, int cz) throws IOException {
        Optional<ChunkSurface> s = server.chunkSurface(dimension, cx, cz, ChunkSurface.Kind.MOTION_BLOCKING);
        if (s.isEmpty()) return false;
        BufferedImage img = render(s.get());
        Path p = root.resolve(safe(dimension)).resolve(Integer.toString(cx)).resolve(cz + ".png");
        Files.createDirectories(p.getParent());
        // Written to a temporary file and moved in, so a crash or a full disk never leaves a half-written tile.
        Path tmp = p.resolveSibling(cz + ".png.tmp");
        try {
            ImageIO.write(img, "png", tmp.toFile());
            Files.move(tmp, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            throw e;
        }
        return true;
    }

    /** A dimension id as one folder name: nothing but letters, digits, '.', '_' and '-'. */
    static String safe(String dimension) {
        return dimension.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    BufferedImage render(ChunkSurface s) {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                String id = s.blockId(x, z);
                if (colors.isAir(id)) continue;   // no data: transparent
                int[] c = colors.colour(id);
                double shade = 1.0;
                if (!colors.isWater(id) && z > 0) {
                    int d = s.top(x, z) - s.top(x, z - 1);
                    shade = d > 0 ? 1.1 : d < 0 ? 0.9 : 1.0;
                }
                int r = clamp(c[0] * shade), g = clamp(c[1] * shade), b = clamp(c[2] * shade);
                img.setRGB(x, z, 0xff000000 | r << 16 | g << 8 | b);
            }
        }
        return img;
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }
}
