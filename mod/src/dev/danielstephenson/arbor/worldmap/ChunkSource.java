package dev.danielstephenson.arbor.worldmap;

import java.util.Optional;

/**
 * STUB for the Arbor API gap: there is no bulk chunk or section read. Today the only read is Server.blockAt(Location)
 * (one string per call, main thread). Until Arbor offers a snapshot read, the mod serves pre-baked tiles from disk
 * (made by tools/mca2tiles from the saved region files) and this interface returns empty.
 */
public interface ChunkSource {
    /** Palette-indexed 16x16x16 section as block ids, or empty if unavailable. */
    Optional<String[]> section(String dimension, int cx, int sy, int cz);

    /** A source that has nothing; the mod then only serves tiles already on disk. */
    ChunkSource NONE = (d, x, y, z) -> Optional.empty();
}
