package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.giga.nexas.util.ParserUtil.TYPE_INT_NEW;

/** Keep the three reused MekaGroup slots out of the original enemy pools. */
public final class TrioOpponents {
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx/dat");
    private static final String ENCODING = "windows-31j";
    private static final String SURVIVAL = "SurvivalMekaZako.dat";
    private static final String ARENA = "TournamentMekaData.dat";
    private static final String QUEST = "BQUnit.dat";

    // Both arena and quest use the same vertical order. Keep the native entries
    // before their substitutes: looking up an ID in BQUnit returns the first match.
    private record Substitute(int oldId, int newId, int survivalRow, int arenaAndQuestRow) {}
    private static final List<Substitute> SUBSTITUTES = List.of(
            new Substitute(77, 75, 16, 50), // Iron File -> Iron Sickle, Dominion melee
            new Substitute(76, 79, 28, 63), // Iron Hammer -> Iron Shell, 200 HP ranged support
            new Substitute(65, 98, 14, 51)  // Messer -> Oroshi, missile support
    );

    private TrioOpponents() {}

    public static void install(Path baseline, Path output) throws IOException {
        require(Files.isDirectory(baseline), "Missing Tooru asset directory");
        if (Files.exists(output)) {
            require(!Files.isSameFile(baseline, output) && !Files.isSameFile(VANILLA, output),
                    "Opponent output overlaps the source");
        }
        var codec = new BsdxBinService();
        Map<Path, Dat> pending = new LinkedHashMap<>();
        for (String file : List.of(SURVIVAL, ARENA, QUEST)) {
            Path source = baseline.resolve(file);
            if (Files.notExists(source)) source = VANILLA.resolve(file);
            Path target = output.resolve(file);
            Dat table = read(codec, source);
            int columns = QUEST.equals(file) ? 26 : 6;
            require(table.getColumnCount() == columns && table.getColumnTypes().stream().allMatch(TYPE_INT_NEW::equals)
                    && table.getData().size() == (SURVIVAL.equals(file) ? 86 : 99), "Unexpected layout in " + file);
            redirect(file, table.getData());
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                require(!Files.isSymbolicLink(target) && !Files.isSameFile(source, target)
                        && !Files.isSameFile(VANILLA.resolve(file), target), "Aliased opponent file " + target);
                if (Files.mismatch(source, target) != -1) {
                    Dat existing = read(codec, target);
                    require(existing.getColumnTypes().equals(table.getColumnTypes())
                            && existing.getData().equals(table.getData()), "Conflicting opponent file " + target);
                    continue;
                }
            }
            pending.put(target, table);
        }
        Files.createDirectories(output);
        for (var entry : pending.entrySet()) {
            codec.generate(entry.getKey().toString(), entry.getValue(), ENCODING);
        }
    }

    private static void redirect(String file, List<List<Object>> rows) throws IOException {
        for (var sub : SUBSTITUTES) {
            int row = SURVIVAL.equals(file) ? sub.survivalRow : sub.arenaAndQuestRow;
            var replacement = rows.get(row);
            int original = -1;
            for (int i = 0; i < rows.size(); i++) {
                if (i == row) continue;
                Object id = rows.get(i).get(0);
                require(!id.equals(sub.oldId), "Unexpected second source in " + file + " row " + i);
                if (id.equals(sub.newId)) {
                    require(original < 0, "Duplicate substitute " + sub.newId + " in " + file);
                    original = i;
                }
            }
            require(original >= 0 && (SURVIVAL.equals(file) || original < row),
                    "Missing or shadowed substitute " + sub.newId + " in " + file);
            require(replacement.get(0).equals(sub.oldId) || replacement.get(0).equals(sub.newId),
                    "Unexpected opponent in " + file + " row " + row);
            // These are candidate rows. Preserve their order, quantity, level limits,
            // rewards and loadout fields, even when two survival draws now coincide.
            replacement.set(0, sub.newId);
        }
        if (QUEST.equals(file)) {
            // c19 usually follows the mech ID. Independent aliases (101 -> 95,
            // 102 -> 96) must survive. Other values such as c1=65 are levels.
            for (var row : rows) {
                for (var sub : SUBSTITUTES) {
                    if (row.get(19).equals(sub.oldId)) row.set(19, sub.newId);
                }
            }
        }
    }

    private static Dat read(BsdxBinService codec, Path path) throws IOException {
        return (Dat) codec.parse(path.toString(), ENCODING).getData();
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
