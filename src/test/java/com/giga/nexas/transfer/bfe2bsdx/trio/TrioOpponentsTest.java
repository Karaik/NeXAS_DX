package com.giga.nexas.transfer.bfe2bsdx.trio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TrioOpponentsTest {
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx/dat");
    private static final Path WORK = Path.of("target/bfe-trio-tmp/opponents");
    private static final String SURVIVAL = "SurvivalMekaZako.dat";
    private static final String ARENA = "TournamentMekaData.dat";
    private static final String QUEST = "BQUnit.dat";
    private static final List<String> TABLES = List.of(SURVIVAL, ARENA, QUEST);

    public static void main(String[] args) throws IOException {
        var tests = new TrioOpponentsTest();
        tests.onlyReplacementAndMatchingAliasCellsChange();
        tests.keepsBaselineTuningAndIndependentQuestAliases();
        tests.rejectsConflictsBeforePublishingAnyTables();
        if (args.length == 1) verify(Path.of(args[0]), scratch());
    }

    private static Path scratch() throws IOException {
        return Files.createTempDirectory(Files.createDirectories(WORK), "test-");
    }

    private static int cell(int width, int row, int column) {
        return 4 * (1 + width + row * width + column);
    }

    private static ByteBuffer read(Path path) throws IOException {
        return ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Test
    void onlyReplacementAndMatchingAliasCellsChange() throws IOException {
        verify(scratch(), scratch());
    }

    private static void verify(Path baseline, Path output) throws IOException {
        TrioOpponents.install(baseline, output);
        try (var files = Files.list(output)) {
            assertEquals(Set.copyOf(TABLES), files.map(p -> p.getFileName().toString()).collect(Collectors.toSet()));
        }
        for (String file : TABLES) {
            boolean survival = file.equals(SURVIVAL);
            int columns = file.equals(QUEST) ? 26 : 6;
            int rows = survival ? 86 : 99;
            Path source = baseline.resolve(file);
            ByteBuffer expected = read(Files.exists(source) ? source : VANILLA.resolve(file));
            assertEquals(columns, expected.getInt(0));
            assertEquals(cell(columns, rows, 0), expected.capacity());
            Map<Integer, Integer> changes = survival ? Map.of(14, 98, 16, 75, 28, 79) : Map.of(50, 75, 51, 98, 63, 79);
            changes.forEach((row, id) -> {
                expected.putInt(cell(columns, row, 0), id);
                if (columns == 26) expected.putInt(cell(columns, row, 19), id);
            });
            assertArrayEquals(expected.array(), Files.readAllBytes(output.resolve(file)), file);
            for (int row = 0; row < rows; row++) {
                assertFalse(Set.of(65, 76, 77).contains(expected.getInt(cell(columns, row, 0))));
            }
        }
        // Existing output and a second pass over already redirected inputs must both be stable.
        TrioOpponents.install(baseline, output);
        Path second = scratch();
        TrioOpponents.install(output, second);
        for (String file : TABLES) assertEquals(-1L, Files.mismatch(output.resolve(file), second.resolve(file)));
    }

    @Test
    void keepsBaselineTuningAndIndependentQuestAliases() throws IOException {
        Path source = scratch(), output = scratch();
        ByteBuffer quest = read(VANILLA.resolve(QUEST));
        quest.putInt(cell(26, 50, 1), 65);
        quest.putInt(cell(26, 50, 19), 95);
        Files.write(source.resolve(QUEST), quest.array());
        TrioOpponents.install(source, output);
        ByteBuffer actual = read(output.resolve(QUEST));
        assertEquals(75, actual.getInt(cell(26, 50, 0)));
        assertEquals(65, actual.getInt(cell(26, 50, 1)));
        assertEquals(95, actual.getInt(cell(26, 50, 19)));
        assertEquals(95, actual.getInt(cell(26, 86, 19)));
        assertEquals(96, actual.getInt(cell(26, 98, 19)));
        assertArrayEquals(quest.array(), Files.readAllBytes(source.resolve(QUEST)));
    }

    @Test
    void rejectsConflictsBeforePublishingAnyTables() throws IOException {
        Path source = scratch(), output = scratch();
        for (int badId : List.of(77, 75, 98)) {
            ByteBuffer quest = read(VANILLA.resolve(QUEST));
            quest.putInt(cell(26, 31, 0), badId);
            Files.write(source.resolve(QUEST), quest.array());
            assertThrows(IOException.class, () -> TrioOpponents.install(source, output));
            assertFalse(Files.exists(output.resolve(SURVIVAL)));
            assertFalse(Files.exists(output.resolve(ARENA)));
            assertFalse(Files.exists(output.resolve(QUEST)));
        }
        assertThrows(IOException.class, () -> TrioOpponents.install(source, source));
        assertThrows(IOException.class, () -> TrioOpponents.install(source, VANILLA));
    }
}
