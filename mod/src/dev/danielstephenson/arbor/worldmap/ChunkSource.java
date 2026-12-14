package dev.danielstephenson.arbor.worldmap;

import java.util.Optional;

/**
 * STUB for full 3D sections (not available). Surfaces of loaded chunks come from Server.chunkSurface (Arbor 0.8.0), see
 * LiveTiles; the mod otherwise serves pre-baked tiles from disk (made by tools/mca2tiles from the saved region files).
 */
public interface ChunkSource {
    /** Palette-indexed 16x16x16 section as block ids, or empty if unavailable. */
    Optional<String[]> section(String dimension, int cx, int sy, int cz);

    /** A source that has nothing; the mod then only serves tiles already on disk. */
    ChunkSource NONE = (d, x, y, z) -> Optional.empty();
}
