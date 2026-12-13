package dev.danielstephenson.arbor.worldmap;

import java.util.Optional;

/**
 * Privacy modes. The map is OFF unless the owner sets {@code enabled=true} in the mod config. The server policy
 * {@code worldmap} (set through Network.setFeaturePolicy) is a kill switch on top: {@code off} always wins.
 * Modes: full (voxel tiles), surface (only the top few blocks), heightmap (LOD tiles only; nothing underground).
 * Ores are always drawn as stone and block entities are never exported.
 */
public final class WorldmapPolicy {
    public static final String KEY = "worldmap";

    public enum Mode { FULL, SURFACE, HEIGHTMAP }

    private WorldmapPolicy() {
    }

    public static boolean allowed(boolean enabled, Optional<String> policy) {
        return enabled && (policy.isEmpty() || !policy.get().equals("off"));
    }

    public static Mode mode(String configured) {
        return switch (configured == null ? "" : configured.toLowerCase()) {
            case "full" -> Mode.FULL;
            case "surface" -> Mode.SURFACE;
            default -> Mode.HEIGHTMAP;
        };
    }
}
