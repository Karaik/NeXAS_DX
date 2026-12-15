package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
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

class SecondOpponentsTest {
    private static final Path WORK = Path.of("target/bfe-second-tmp/slots");
    private static final Path VANILLA = Path.of("src/main/resources/game/bsdx/dat");
    private static final String ZAKO = "SurvivalMekaZako.dat";
    private static final String RARE = "SurvivalMekaRare.dat";
    private static final String ARENA = "TournamentMekaData.dat";
    private static final String QUEST = "BQUnit.dat";
    private static final Set<String> FILES = Set.of(ZAKO, RARE, ARENA, QUEST);

    public static void main(String[] args) throws IOException {
        var test = new SecondOpponentsTest();
        test.changesOnlyTheIntendedDrawsAndAliases();
        test.fallbackKeepsTheTrioAndRejectsConflictsBeforeWriting();
        test.preservesNonIdDataAndRejectsMovedOrShadowedEntries();
    }

    private static Path separate() throws IOException {
        return Files.createTempDirectory(Files.createDirectories(WORK), "pool-");
    }

    private static Path trio() throws IOException {
        var receipt = new ObjectMapper().readTree(Path.of("target/bfe-trio-builds/latest.json").toFile());
        return Path.of(receipt.required("assetRoot").asText());
    }

    private static ByteBuffer read(Path input) throws IOException {
        return ByteBuffer.wrap(Files.readAllBytes(input)).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int cell(int width, int row, int column) {
        return 4 * (1 + width + row * width + column);
    }

    @Test
    void changesOnlyTheIntendedDrawsAndAliases() throws IOException {
        Path baseline = trio(), output = separate(), again = separate();
        SecondOpponents.install(baseline, output);
        try (var files = Files.list(output)) {
            assertEquals(FILES, files.map(p -> p.getFileName().toString()).collect(Collectors.toSet()));
        }
        SecondOpponents.install(baseline, output);
        SecondOpponents.install(output, again);
        for (String file : FILES) {
            Path input = Files.exists(baseline.resolve(file)) ? baseline.resolve(file) : VANILLA.resolve(file);
            ByteBuffer expected = read(input);
            int width = file.equals(QUEST) ? 26 : 6;
            Map<Integer, Integer> edits = switch (file) {
                case ZAKO -> Map.of(0, 59, 1, 32);
                case RARE -> Map.of(6, 32, 8, 38, 16, 32);
                default -> Map.of(30, 36, 31, 31, 32, 34);
            };
            edits.forEach((row, id) -> {
                expected.putInt(cell(width, row, 0), id);
                if (width == 26) expected.putInt(cell(width, row, 19), id);
            });
            assertArrayEquals(expected.array(), Files.readAllBytes(output.resolve(file)), file);
            assertEquals(-1L, Files.mismatch(output.resolve(file), again.resolve(file)));
            var reserved = Set.of(33, 39, 56, 65, 76, 77);
            for (int i = 0; cell(width, i, 0) < expected.capacity(); i++) {
                assertFalse(reserved.contains(expected.getInt(cell(width, i, 0))));
                if (width == 26) assertFalse(reserved.contains(expected.getInt(cell(width, i, 19))));
            }
            if (file.equals(ARENA) || file.equals(QUEST)) {
                for (int i = 27; i <= 29; i++) {
                    assertEquals(List.of(31, 34, 36).get(i - 27), expected.getInt(cell(width, i, 0)));
                }
            }
        }
    }

    @Test
    void fallbackKeepsTheTrioAndRejectsConflictsBeforeWriting() throws IOException {
        Path baseline = separate(), output = separate(), expected = separate();
        SecondOpponents.install(baseline, output);
        SecondOpponents.install(trio(), expected);
        for (String file : FILES) assertEquals(-1L, Files.mismatch(expected.resolve(file), output.resolve(file)));

        Path conflict = separate();
        Files.write(conflict.resolve(QUEST), new byte[]{7});
        assertThrows(IOException.class, () -> SecondOpponents.install(baseline, conflict));
        assertArrayEquals(new byte[]{7}, Files.readAllBytes(conflict.resolve(QUEST)));
        for (String file : List.of(ZAKO, RARE, ARENA)) assertFalse(Files.exists(conflict.resolve(file)));
        assertThrows(IOException.class, () -> SecondOpponents.install(output, output));
        assertThrows(IOException.class, () -> SecondOpponents.install(baseline, baseline));
        assertThrows(IOException.class, () -> SecondOpponents.install(baseline, VANILLA));
    }

    @Test
    void preservesNonIdDataAndRejectsMovedOrShadowedEntries() throws IOException {
        Path input = separate(), output = separate();
        ByteBuffer quest = read(trio().resolve(QUEST));
        quest.putInt(cell(26, 30, 19), 95);
        quest.putInt(cell(26, 31, 1), 56);
        Files.write(input.resolve(QUEST), quest.array());
        SecondOpponents.install(input, output);
        var actual = read(output.resolve(QUEST));
        assertEquals(95, actual.getInt(cell(26, 30, 19)));
        assertEquals(56, actual.getInt(cell(26, 31, 1)));
        assertEquals(32, actual.getInt(cell(26, 31, 17)));
        assertArrayEquals(quest.array(), Files.readAllBytes(input.resolve(QUEST)));
        for (int badId : List.of(33, 56, 39, 31, 34, 36, 65, 76, 77)) {
            quest.putInt(cell(26, 25, 0), badId);
            Files.write(input.resolve(QUEST), quest.array());
            Path reject = separate();
            assertThrows(IOException.class, () -> SecondOpponents.install(input, reject));
            for (String file : FILES) assertFalse(Files.exists(reject.resolve(file)));
        }
    }
}
