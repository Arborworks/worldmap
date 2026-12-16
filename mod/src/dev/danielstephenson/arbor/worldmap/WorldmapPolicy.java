package dev.danielstephenson.arbor.worldmap;

import java.util.Optional;

/**
 * Privacy modes. The map is OFF unless the owner sets {@code enabled=true} in the mod config. The server policy
 * {@code worldmap} (set through Network.setFeaturePolicy) is a kill switch on top: {@code off} always wins (Arbor 0.8.0 has no
 * way for a mod to read it, so today only {@code enabled} is checked).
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

    /** True for 127.x.x.x, ::1 and "localhost": an address only this machine can reach. */
    public static boolean isLoopback(String bind) {
        if (bind == null) return false;
        String b = bind.trim().toLowerCase();
        return b.equals("localhost") || b.equals("::1") || b.equals("[::1]") || b.matches("127(\\.\\d{1,3}){3}");
    }

    public static Mode mode(String configured) {
        return switch (configured == null ? "" : configured.toLowerCase()) {
            case "full" -> Mode.FULL;
            case "surface" -> Mode.SURFACE;
            default -> Mode.HEIGHTMAP;
        };
    }
}
