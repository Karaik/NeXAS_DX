package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Replace only enemy references to the reused IDs, including both rare Pido Cannon draws. */
public final class SecondOpponents {
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx/dat");
    private static final Path PLAYABLE = Path.of("target/bfe-playable-builds/latest.json");
    static final String ZAKO = "SurvivalMekaZako.dat";
    static final String RARE = "SurvivalMekaRare.dat";
    static final String ARENA = "TournamentMekaData.dat";
    static final String QUEST = "BQUnit.dat";

    record Draw(int oldId, int newId, int originalRow, List<Integer> rows) {
        Draw(int oldId, int newId, int originalRow, Integer... rows) {
            this(oldId, newId, originalRow, List.of(rows));
        }
    }

    // Survival draws carry their own tuning. Match the former enemies' roles and
    // durability, keeping every draw, including repeated IDs at different levels.
    private static final List<Draw> COMMON = List.of(
            new Draw(56, 59, 2, 0),   // Shadow Run -> Copper
            new Draw(33, 32, 3, 1),   // Pido Cannon -> Pido Commander
            // The trio's three redirects also apply if an input table falls back to vanilla.
            new Draw(65, 98, 17, 14), new Draw(77, 75, 8, 16), new Draw(76, 79, 25, 28));
    private static final List<Draw> SPECIAL = List.of(
            new Draw(33, 32, 7, 6, 16),
            new Draw(39, 38, 9, 8));  // GED -> Nosuri
    // BQ searches by ID and takes the first match. Only use substitutes whose
    // own tuned rows precede the vacated ones in both identically ordered tables.
    private static final List<Draw> MATCHES = List.of(
            new Draw(56, 36, 29, 30), // Scorpion
            new Draw(33, 31, 27, 31), // Pido
            new Draw(39, 34, 28, 32), // Spreyder
            new Draw(77, 75, 47, 50), new Draw(65, 98, 49, 51), new Draw(76, 79, 58, 63));

    private SecondOpponents() {}

    public static void install(Path baseline, Path output) throws IOException {
        install(baseline, output, Map.of());
    }

    // Apply later batches in memory before checking existing files or writing any table.
    static void install(Path baseline, Path output, Map<String, List<Draw>> extra) throws IOException {
        if (!Files.isDirectory(baseline)) throw new IOException("Missing trio assets " + baseline);
        Path playable = Files.exists(PLAYABLE)
                ? Path.of(new ObjectMapper().readTree(PLAYABLE.toFile()).required("assetRoot").asText())
                : VANILLA;
        var roots = List.of(baseline, playable, VANILLA);
        if (Files.exists(output)) {
            for (Path root : roots) {
                if (Files.exists(root) && Files.isSameFile(root, output)) {
                    throw new IOException("Opponent output overlaps " + root);
                }
            }
        }
        Map<Path, byte[]> pending = new LinkedHashMap<>();
        for (String file : List.of(ZAKO, RARE, ARENA, QUEST)) {
            Path source = roots.stream().map(root -> root.resolve(file)).filter(Files::exists).findFirst()
                    .orElseThrow(() -> new IOException("Missing opponent table " + file));
            byte[] original = Files.readAllBytes(source);
            byte[] updated = original.clone();
            redirect(file, ByteBuffer.wrap(updated).order(ByteOrder.LITTLE_ENDIAN), extra.getOrDefault(file, List.of()));
            Path target = output.resolve(file);
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Unsafe opponent target " + target);
                }
                for (Path root : roots) {
                    Path input = root.resolve(file);
                    if (Files.exists(input) && Files.isSameFile(input, target)) {
                        throw new IOException("Opponent output aliases " + input);
                    }
                }
                byte[] existing = Files.readAllBytes(target);
                if (Arrays.equals(existing, updated)) continue;
                if (!Arrays.equals(existing, original)) throw new IOException("Conflicting opponent table " + target);
            }
            pending.put(target, updated);
        }
        Files.createDirectories(output);
        for (var entry : pending.entrySet()) Files.write(entry.getKey(), entry.getValue());
    }

    private static void redirect(String file, ByteBuffer table, List<Draw> extra) throws IOException {
        int columns = QUEST.equals(file) ? 26 : 6;
        int count = switch (file) {
            case ZAKO -> 86;
            case RARE -> 34;
            default -> 99;
        };
        int stride = columns * 4, start = stride + 4;
        if (table.capacity() != start + count * stride || table.getInt(0) != columns) {
            throw new IOException("Unexpected opponent layout " + file);
        }
        for (int p = 4; p < start; p += 4) {
            if (table.getInt(p) != 2) throw new IOException("Expected integer columns in " + file);
        }
        List<Draw> draws = switch (file) {
            case ZAKO -> COMMON;
            case RARE -> SPECIAL;
            default -> MATCHES;
        };
        boolean firstMatch = ARENA.equals(file) || QUEST.equals(file);
        for (Draw draw : Stream.concat(draws.stream(), extra.stream()).toList()) {
            for (int i = 0; i < count; i++) {
                int offset = start + i * stride;
                int id = table.getInt(offset);
                if (draw.rows.contains(i)) {
                    if ((id != draw.oldId && id != draw.newId) || (firstMatch && i <= draw.originalRow)) {
                        throw new IOException("Unexpected opponent row " + file + " " + i);
                    }
                    table.putInt(offset, draw.newId);
                } else if (id == draw.oldId || (id == draw.newId) != (i == draw.originalRow)) {
                    throw new IOException("Unexpected source or substitute " + file + " " + i);
                }
                // Independent aliases (101 -> 95 and 102 -> 96) and level fields stay intact.
                if (QUEST.equals(file) && table.getInt(offset + 19 * 4) == draw.oldId) {
                    table.putInt(offset + 19 * 4, draw.newId);
                }
            }
        }
    }
}
