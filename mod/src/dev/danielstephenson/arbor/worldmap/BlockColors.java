package dev.danielstephenson.arbor.worldmap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The offline renderer's block colour table (tools/mca2tiles/colors.py) in Java: the same data (resource block-colors.txt,
 * generated from colors.py) and the same lookup order, so a live tile and a mca2tiles tile agree on a block's colour.
 */
public final class BlockColors {
    private final Set<String> air = new HashSet<>();
    private final Map<String, int[]> exact = new HashMap<>();
    private final Map<String, int[]> trees = new LinkedHashMap<>();
    private final Map<String, int[]> leaves = new LinkedHashMap<>();
    private final Map<String, int[]> planks = new LinkedHashMap<>();
    private final Map<String, int[]> dyes = new LinkedHashMap<>();
    private final List<Object[]> rules = new ArrayList<>();

    public static BlockColors load() {
        try (InputStream in = BlockColors.class.getResourceAsStream("/block-colors.txt")) {
            if (in == null) throw new IOException("block-colors.txt is missing from the jar");
            return new BlockColors(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    BlockColors(BufferedReader r) throws IOException {
        for (String line; (line = r.readLine()) != null; ) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] p = line.split(" ");
            if (p[0].equals("air")) { air.addAll(List.of(p[1].split(","))); continue; }
            int[] c = {Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4])};
            switch (p[0]) {
                case "E" -> exact.put(p[1], c);
                case "T" -> trees.put(p[1], c);
                case "L" -> leaves.put(p[1], c);
                case "P" -> planks.put(p[1], c);
                case "D" -> dyes.put(p[1], c);
                case "R" -> rules.add(new Object[] {p[1], c});
                default -> throw new IOException("bad line: " + line);
            }
        }
    }

    public boolean isAir(String id) {
        return air.contains(base(id));
    }

    public boolean isWater(String id) {
        String b = base(id);
        return b.equals("water") || b.equals("bubble_column");
    }

    private static String base(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private boolean known(String b) {
        if (exact.containsKey(b)) return true;
        for (Object[] rule : rules) if (b.contains((String) rule[0])) return true;
        for (String t : planks.keySet()) if (b.startsWith(t + "_")) return true;
        for (String d : dyes.keySet()) if (b.startsWith(d + "_")) return true;
        return false;
    }

    /** sRGB 0..255 of a block id such as {@code minecraft:grass_block}. */
    public int[] colour(String id) {
        String b = base(id);
        int[] c = exact.get(b);
        if (c != null) return c;
        for (var t : trees.entrySet()) {
            String k = t.getKey();
            if (b.equals(k + "_log") || b.equals(k + "_wood")) return t.getValue();
            if (b.equals("stripped_" + k + "_log") || b.equals("stripped_" + k + "_wood")) {
                int[] v = t.getValue();
                return new int[] {(int) (v[0] * 1.12), (int) (v[1] * 1.12), (int) (v[2] * 1.12)};
            }
        }
        for (var t : leaves.entrySet()) if (b.equals(t.getKey() + "_leaves")) return t.getValue();
        for (var t : planks.entrySet()) if (b.startsWith(t.getKey() + "_")) return t.getValue();
        for (var t : dyes.entrySet()) if (b.startsWith(t.getKey() + "_")) return t.getValue();
        for (String suf : new String[] {"_slab", "_stairs", "_fence", "_wall", "_fence_gate", "_trapdoor"}) {
            if (b.endsWith(suf)) {
                String stem = b.substring(0, b.length() - suf.length());
                for (String cand : new String[] {stem + "_planks", stem + "s", stem, stem + "_block"}) {
                    if (!cand.equals(b) && known(cand)) return colour(cand);
                }
            }
        }
        for (Object[] rule : rules) if (b.contains((String) rule[0])) return (int[]) rule[1];
        try {
            byte[] h = MessageDigest.getInstance("MD5").digest(b.getBytes(StandardCharsets.UTF_8));
            return new int[] {90 + (h[0] & 0xff) % 120, 90 + (h[1] & 0xff) % 120, 90 + (h[2] & 0xff) % 120};
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
