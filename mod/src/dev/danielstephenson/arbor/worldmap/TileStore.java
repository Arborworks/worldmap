package dev.danielstephenson.arbor.worldmap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Reads tiles (WMT1/WML1, see docs/FORMAT.md) that mca2tiles wrote under a data directory. */
public final class TileStore {
    private final Path root;

    public TileStore(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /** Resolves a request path below the root; empty on traversal or when the file does not exist. */
    public Optional<byte[]> read(String rel) {
        Path p = root.resolve(rel).normalize();
        if (!p.startsWith(root) || !Files.isRegularFile(p)) return Optional.empty();
        try {
            return Optional.of(Files.readAllBytes(p));
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
