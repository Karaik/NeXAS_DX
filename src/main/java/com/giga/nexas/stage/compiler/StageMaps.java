package com.giga.nexas.stage.compiler;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sparse map IDs from the original stage menu and the imported BHE resource groups.
 * The catalogue omits the blank backdrop and maps with unresolved sprite banks. */
public final class StageMaps {
    public record Entry(int id, String english, String japanese, String resource) {}
    private static final Map<Integer, Entry> CATALOG = load();
    private StageMaps() {}

    private static Map<Integer, Entry> load() {
        var catalog = new LinkedHashMap<Integer, Entry>();
        try (var in = StageMaps.class.getResourceAsStream("/stage/maps.tsv")) {
            if (in == null) throw new IOException("Missing stage map catalog.");
            var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null;) {
                if (line.isBlank()) continue;
                String[] fields = line.split("\\t", -1);
                if (fields.length != 4) throw new IOException("Invalid stage map catalog row · " + line);
                int id = Integer.parseInt(fields[0]);
                var entry = new Entry(id, fields[2], fields[3], fields[1]);
                if (catalog.put(id, entry) != null) throw new IOException("Duplicate map ID " + id);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Collections.unmodifiableMap(catalog);
    }

    public static List<Entry> all() { return List.copyOf(CATALOG.values()); }
    public static Entry find(int id) { return CATALOG.get(id); }
    public static boolean isSupported(int id) { return CATALOG.containsKey(id); }
    public static boolean isBfe(int id) {
        var entry = CATALOG.get(id);
        return entry != null && entry.resource().regionMatches(true, 0, "bfe_", 0, 4);
    }

    public static boolean isBhe(int id) {
        var entry = CATALOG.get(id);
        return entry != null && entry.resource().regionMatches(true, 0, "bhe_", 0, 4);
    }
}
