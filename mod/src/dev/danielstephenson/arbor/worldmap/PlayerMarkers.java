package dev.danielstephenson.arbor.worldmap;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The live player markers: who is shown and how the JSON is built. Arbor 0.8.0 has no way to ask whether a player is a
 * spectator or invisible, so those players are shown like any other; the owner can hide named players (config
 * {@code hide-players}) or all of them ({@code show-players=false}).
 */
final class PlayerMarkers {
    /** What the map needs to know about one player. */
    record Entry(String uuid, String name, double x, double y, double z, float yaw) { }

    private final boolean show;
    private final Set<String> hidden;

    PlayerMarkers(boolean show, String hideList) {
        this.show = show;
        this.hidden = Arrays.stream(hideList == null ? new String[0] : hideList.split("[,\\s]+"))
                .map(s -> s.toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    boolean visible(Entry e) {
        return show && !hidden.contains(e.name().toLowerCase(Locale.ROOT)) && !hidden.contains(e.uuid().toLowerCase(Locale.ROOT));
    }

    String json(List<Entry> all) {
        StringBuilder sb = new StringBuilder("{\"players\":[");
        boolean first = true;
        for (Entry e : all) {
            if (!visible(e)) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append(String.format(Locale.ROOT, "{\"id\":\"%s\",\"name\":\"%s\",\"x\":%.1f,\"y\":%.1f,\"z\":%.1f,\"yaw\":%.0f}",
                    Json.escape(e.uuid()), Json.escape(e.name()), e.x(), e.y(), e.z(), e.yaw()));
        }
        return sb.append("]}").toString();
    }
}
