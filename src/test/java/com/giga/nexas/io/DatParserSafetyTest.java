package com.giga.nexas.io;

import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DatParserSafetyTest {
    private static final String CP932 = "windows-31j";
    private static final Path GAME = Path.of("src/main/resources/game");
    private final DatParser bsdx = new DatParser();

    @TempDir Path temp;

    private static byte[] words(int... values) {
        var buffer = ByteBuffer.allocate(Integer.BYTES * values.length).order(ByteOrder.LITTLE_ENDIAN);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    private static byte[] join(byte[]... parts) {
        var buffer = ByteBuffer.allocate(Arrays.stream(parts).mapToInt(p -> p.length).sum());
        for (byte[] part : parts) buffer.put(part);
        return buffer.array();
    }

    private void reject(byte[] bytes) {
        assertThrows(IllegalArgumentException.class, () -> bsdx.parse(bytes, "broken", CP932));
    }

    @Test
    void rejectsImpossibleColumnCountsBeforeAllocatingAnyRows() {
        reject(null);
        reject(new byte[0]);
        reject(new byte[3]);
        reject(words(-1));
        reject(words(2, 0));
        reject(words(Integer.MAX_VALUE, 0, 0));
        reject(words(1 << 30, 0));
    }

    @Test
    void aPayloadAlwaysNeedsAtLeastOneColumnThatConsumesBytes() {
        reject(words(0, 123));
        reject(words(2, -1, 711, 42));
        assertThrows(IllegalArgumentException.class, () -> bsdx.parse(words(1, 3, 10), "byte-only", CP932));
        reject(join(words(1, 1), new byte[]{'a', 'b'}));
        reject(join(words(1, 2, 1), new byte[]{1, 2, 3}));
        reject(join(words(2, 1, 0), new byte[]{'x', 'y', 0, 9, 8, 7}));
    }

    @Test
    void emptyTablesUnknownFlagsAndPlaceholderColumnsKeepTheirHistoricalShape() {
        assertEquals(0, bsdx.parse(words(0), "zero", null).getColumnCount());
        byte[] empty = words(2, -1, 64);
        assertEquals(List.of("-1", "64"), bsdx.parse(empty, "unknown", null).getColumnTypes());
        byte[] mixed = words(4, 0, 64, 2, -1, 5, 6, 8, 9);
        var expected = List.of(Arrays.asList(5, null, 6, null), Arrays.asList(8, null, 9, null));
        var parsed = bsdx.parse(mixed, "mixed", CP932);
        assertEquals(List.of("Integer", "64", "IntegerNew", "-1"), parsed.getColumnTypes());
        assertEquals(expected, parsed.getData());
        parsed.getData().get(0).set(1, "patched");
        assertNull(parsed.getData().get(1).get(1));
    }

    @Test
    void rawPlaceholderRoundTripSkipsOnlyZeroWidthUnknownCellsAndKeepsUserValues() throws Exception {
        byte[] raw = words(2, 0, 64, 5);
        var dx = bsdx.parse(raw, "mixed", CP932);
        var dxWriter = new com.giga.nexas.dto.bsdx.dat.generator.DatGenerator();
        var file = temp.resolve("mixed.dat");
        dxWriter.generate(file.toString(), dx, CP932);
        assertArrayEquals(raw, Files.readAllBytes(file));

        // A value supplied by an editor is no longer an empty placeholder. Keep the existing
        // unknown-type string fallback for manually supplied text.
        dx.getData().get(0).set(1, "abc");
        byte[] edited = join(raw, new byte[]{'a', 'b', 'c', 0});
        dxWriter.generate(file.toString(), dx, CP932);
        assertArrayEquals(edited, Files.readAllBytes(file));
    }

    @Test
    void stringsUseCp932ByDefaultAndRespectExplicitEncodings() throws IOException {
        String text = "日本語①";
        byte[] legacy = join(words(3, 1, 1, 0), (text + "\0\0").getBytes(Charset.forName(CP932)), words(-12));
        var expected = List.of(List.of(text, "", -12));
        assertEquals(expected, bsdx.parse(legacy, "names", null).getData());
        assertEquals(expected, bsdx.parse(legacy, "names", "CP932").getData());
        byte[] utf = join(words(1, 1), "αβ語\0".getBytes(StandardCharsets.UTF_8));
        assertEquals(List.of(List.of("αβ語")), bsdx.parse(utf, "other", "UTF-8").getData());
        Path file = temp.resolve("default.dat");
        var dxWriter = new com.giga.nexas.dto.bsdx.dat.generator.DatGenerator();
        for (String encoding : new String[]{null, " ", "cp932", "CP932", CP932, "UTF-8"}) {
            byte[] expectedBytes = "UTF-8".equals(encoding) ? utf : legacy;
            dxWriter.generate(file.toString(), bsdx.parse(expectedBytes, "names", encoding), encoding);
            assertArrayEquals(expectedBytes, Files.readAllBytes(file), "BSDX / " + encoding);
        }
    }

    @Test
    void sparseMixedRowsKeepTheirShapeWithoutAllocatingTheWholeNullGrid() {
        int columns = 20000;
        int rows = 4096;
        int actualColumn = columns / 2;
        var source = ByteBuffer.allocate((columns + rows + 1) * 4).order(ByteOrder.LITTLE_ENDIAN);
        source.putInt(columns);
        for (int i = 0; i < columns; i++) source.putInt(i == actualColumn ? 2 : 80);
        for (int i = 0; i < rows; i++) source.putInt(i);
        var table = bsdx.parse(source.array(), "sparse", CP932);
        assertEquals(rows, table.getData().size());
        for (int i = 0; i < rows; i++) {
            var row = table.getData().get(i);
            assertEquals(columns, row.size());
            assertEquals(i, row.get(actualColumn));
            assertNull(row.get(0));
            assertNull(row.get(columns - 1));
        }
        var first = table.getData().get(0);
        first.add(1, "new");
        assertEquals("new", first.remove(1));
        assertEquals(0, first.get(actualColumn));
        first.set(0, 100);
        assertEquals(100, first.get(0));
        assertThrows(IndexOutOfBoundsException.class, () -> first.get(-1));
        assertNull(table.getData().get(1).get(0));
    }

    @Test
    void allStockTablesRoundTripWhileTheNonTabularBheOutlierIsRejected() throws Exception {
        var output = temp.resolve("verified.dat");
        var dxWriter = new com.giga.nexas.dto.bsdx.dat.generator.DatGenerator();
        int verified = 0;
        for (String engine : List.of("bsdx", "bhe", "jinki")) {
            try (var files = Files.newDirectoryStream(GAME.resolve(engine).resolve("dat"), "*.dat")) {
                for (Path input : files) {
                    var bytes = Files.readAllBytes(input);
                    var name = input.getFileName().toString();
                    if (engine.equals("bhe") && name.equalsIgnoreCase("feimessagedefine.dat")) {
                        assertThrows(IllegalArgumentException.class, () -> bsdx.parse(bytes, name, CP932));
                        continue;
                    }
                    dxWriter.generate(output.toString(), bsdx.parse(bytes, name, CP932), CP932);
                    assertEquals(-1L, Files.mismatch(input, output), input.toString());
                    verified++;
                }
            }
        }
        // Includes the header-only BQLevel.dat and the 1000+ column system table.
        assertTrue(verified >= 114, "Checked only " + verified + " stock tables");
    }
}
