package dev.danielstephenson.arbor.worldmap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Reads tiles (WMT1/WML1, see docs/FORMAT.md) that mca2tiles wrote under a data directory. Only plain files below the
 * root are served: no "..", no symlink that leads out, no file above {@link #MAX_FILE} bytes. In heightmap mode the
 * voxel tiles under {@code tiles/} are not served even when they exist on disk.
 */
public final class TileStore {
    /** Largest file that is served (a voxel tile or a level-of-detail region is far smaller). */
    public static final long MAX_FILE = 8L * 1024 * 1024;

    private final Path root;
    private final Path realRoot;
    private final WorldmapPolicy.Mode mode;

    public TileStore(Path root) {
        this(root, WorldmapPolicy.Mode.FULL);
    }

    public TileStore(Path root, WorldmapPolicy.Mode mode) {
        this.root = root.toAbsolutePath().normalize();
        Path real;
        try {
            real = this.root.toRealPath();
        } catch (IOException e) {
            real = this.root;
        }
        this.realRoot = real;
        this.mode = mode;
    }

    /** Resolves a request path below the root; empty on traversal, a hidden mode, or when the file does not exist. */
    public Optional<byte[]> read(String rel) {
        if (rel == null || rel.isEmpty() || rel.indexOf('\0') >= 0 || rel.indexOf('\\') >= 0) return Optional.empty();
        if (mode == WorldmapPolicy.Mode.HEIGHTMAP && (rel.equals("tiles") || rel.startsWith("tiles/"))) return Optional.empty();
        try {
            Path p = root.resolve(rel).normalize();
            if (!p.startsWith(root) || !Files.isRegularFile(p)) return Optional.empty();
            Path real = p.toRealPath();   // follows links: a link that leaves the data folder is refused
            if (!real.startsWith(realRoot)) return Optional.empty();
            if (Files.size(real) > MAX_FILE) return Optional.empty();
            return Optional.of(Files.readAllBytes(real));
        } catch (IOException | InvalidPathException e) {
            return Optional.empty();
        }
    }
}
