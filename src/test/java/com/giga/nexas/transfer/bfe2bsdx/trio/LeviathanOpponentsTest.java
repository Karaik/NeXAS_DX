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

class LeviathanOpponentsTest {
    private static final Path WORK = Path.of("target/bfe-second-tmp/last-slots");
    private static final String ZAKO = "SurvivalMekaZako.dat";
    private static final String RARE = "SurvivalMekaRare.dat";
    private static final String ARENA = "TournamentMekaData.dat";
    private static final String QUEST = "BQUnit.dat";
    private static final Set<String> FILES = Set.of(ZAKO, RARE, ARENA, QUEST);

    public static void main(String[] args) throws IOException {
        var test = new LeviathanOpponentsTest();
        test.preservesPriorRedirectsAndAllTuning();
        test.keepsIndependentAliasesAndRejectsChangedRows();
        test.validatesAllInputsBeforeWriting();
    }

    private static Path separate() throws IOException {
        return Files.createTempDirectory(Files.createDirectories(WORK), "pool-");
    }

    private static Path second() throws IOException {
        var receipt = new ObjectMapper().readTree(Path.of("target/bfe-second-builds/latest.json").toFile());
        return Path.of(receipt.required("assetRoot").asText());
    }

    private static ByteBuffer read(Path path) throws IOException {
        return ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int cell(int width, int row, int column) {
        return 4 * (1 + width + row * width + column);
    }

    @Test
    void preservesPriorRedirectsAndAllTuning() throws IOException {
        Path baseline = second(), output = separate(), again = separate(), fallback = separate();
        for (String file : FILES) Files.copy(baseline.resolve(file), output.resolve(file));
        LeviathanOpponents.install(baseline, output);
        LeviathanOpponents.install(baseline, output);
        LeviathanOpponents.install(output, again);
        LeviathanOpponents.install(separate(), fallback);
        try (var files = Files.list(again)) {
            assertEquals(FILES, files.map(p -> p.getFileName().toString()).collect(Collectors.toSet()));
        }
        for (String file : FILES) {
            var expected = read(baseline.resolve(file));
            int width = file.equals(QUEST) ? 26 : 6;
            Map<Integer, Integer> edits = switch (file) {
                case ZAKO -> Map.of(9, 88, 42, 41);
                case RARE -> Map.of(20, 88);
                default -> Map.of(42, 88, 77, 41);
            };
            edits.forEach((row, id) -> {
                assertEquals(id == 88 ? 35 : 53, expected.getInt(cell(width, row, 0)));
                expected.putInt(cell(width, row, 0), id);
                if (width == 26) expected.putInt(cell(width, row, 19), id);
            });
            for (Path root : List.of(output, again, fallback)) {
                assertArrayEquals(expected.array(), Files.readAllBytes(root.resolve(file)), file);
            }
            var reserved = Set.of(33, 35, 39, 53, 56, 65, 76, 77);
            for (int i = 0; cell(width, i, 0) < expected.capacity(); i++) {
                assertFalse(reserved.contains(expected.getInt(cell(width, i, 0))));
                if (width == 26) assertFalse(reserved.contains(expected.getInt(cell(width, i, 19))));
            }
            if (file.equals(QUEST) || file.equals(ARENA)) {
                assertEquals(88, expected.getInt(cell(width, 37, 0)));
                assertEquals(41, expected.getInt(cell(width, 55, 0)));
            }
        }
    }

    @Test
    void keepsIndependentAliasesAndRejectsChangedRows() throws IOException {
        Path input = separate(), output = separate();
        var quest = read(second().resolve(QUEST));
        quest.putInt(cell(26, 42, 19), 95);
        quest.putInt(cell(26, 77, 1), 35);
        Files.write(input.resolve(QUEST), quest.array());
        LeviathanOpponents.install(input, output);
        var actual = read(output.resolve(QUEST));
        assertEquals(95, actual.getInt(cell(26, 42, 19)));
        assertEquals(35, actual.getInt(cell(26, 77, 1)));
        assertArrayEquals(quest.array(), Files.readAllBytes(input.resolve(QUEST)));
        for (int badId : List.of(35, 53, 88, 41, 33, 56, 39, 65, 76, 77)) {
            quest.putInt(cell(26, 23, 0), badId);
            Files.write(input.resolve(QUEST), quest.array());
            rejectsBeforeWriting(input);
        }
        var rarity = read(second().resolve(RARE));
        rarity.putInt(cell(6, 25, 0), 53);
        Path bad = separate();
        Files.write(bad.resolve(RARE), rarity.array());
        rejectsBeforeWriting(bad);
    }

    private static void rejectsBeforeWriting(Path input) throws IOException {
        Path output = separate();
        assertThrows(IOException.class, () -> LeviathanOpponents.install(input, output));
        for (String file : FILES) assertFalse(Files.exists(output.resolve(file)));
    }

    @Test
    void validatesAllInputsBeforeWriting() throws IOException {
        Path baseline = second(), conflict = separate();
        Files.write(conflict.resolve(QUEST), new byte[]{7});
        assertThrows(IOException.class, () -> LeviathanOpponents.install(baseline, conflict));
        assertArrayEquals(new byte[]{7}, Files.readAllBytes(conflict.resolve(QUEST)));
        for (String file : List.of(ZAKO, RARE, ARENA)) assertFalse(Files.exists(conflict.resolve(file)));
        assertThrows(IOException.class, () -> LeviathanOpponents.install(baseline, baseline));
        assertThrows(IOException.class, () -> LeviathanOpponents.install(baseline,
                Path.of("src/main/resources/game/bsdx/dat")));
    }
}
