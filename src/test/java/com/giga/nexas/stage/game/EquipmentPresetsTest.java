package com.giga.nexas.stage.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class EquipmentPresetsTest {
    private static final int BEGIN = 0x443c + 5 * 168 * 127 + 41;
    private static final int STRIDE = 0x1484;
    private static final List<Integer> EXPECTED = List.of(19, 20, 2, 0, 21, 22, 23, 11, 12, 24, 5, 1, 13, 18);
    @TempDir Path temp;

    private static int offset(int id, int set) {
        return BEGIN + id * STRIDE + 0x7c + (set - 1) * 0xd0;
    }

    private static byte[] raw() {
        var b = ByteBuffer.allocate(BEGIN + 127 * STRIDE + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, 0x4cec).putInt(0x4438, 127 * 168);
        for (int id = 0; id < 127; id++) {
            b.putInt(BEGIN + id * STRIDE + 0x1080, 512);
            b.putInt(BEGIN + id * STRIDE + 4, 45);
            b.putInt(BEGIN + id * STRIDE + 0x1084, 0x89abcdef);
            for (int slot = 1; slot <= 20; slot++) {
                int pos = offset(id, slot);
                String label = "装備セット" + (char)('０' + slot / 10) + (char)('０' + slot % 10);
                b.position(pos - 64).put(label.getBytes(Charset.forName("windows-31j")));
                for (int i = 1; i < 14; i++) b.putInt(pos + 4 * i, -1);
            }
        }
        return b.array();
    }

    private static byte[] config(byte[] raw) throws IOException {
        var compressed = new ByteArrayOutputStream();
        try (var stream = new DeflaterOutputStream(compressed)) { stream.write(raw); }
        return ByteBuffer.allocate(104 + compressed.size()).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(101).position(84).putInt(123456).position(96)
                .putInt(raw.length).putInt(compressed.size()).put(compressed.toByteArray()).array();
    }

    @Test void onlyOneSetChangesEvenWithCustomWorkAndUnlocks() throws Exception {
        byte[] raw = raw();
        var input = temp.resolve("Config.dat");
        var original = config(raw);
        Files.write(input, original);
        var output = temp.resolve("copy");
        var preset = EquipmentPresets.read(input);
        var file = preset.writeCopy(output, 20, Map.of(104, EXPECTED));
        assertEquals(output.resolve("Config.dat"), file);
        assertArrayEquals(original, Files.readAllBytes(input));
        var after = Files.readAllBytes(file);
        assertArrayEquals(Arrays.copyOf(original, 96), Arrays.copyOf(after, 96));
        var target = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).position(offset(104, 20));
        EXPECTED.forEach(target::putInt);
        try (var z = new InflaterInputStream(new java.io.ByteArrayInputStream(after, 104, after.length - 104))) {
            assertArrayEquals(raw, z.readAllBytes());
        }
        assertThrows(IOException.class, () -> preset.writeCopy(output, 20, Map.of(104, EXPECTED)));
        assertThrows(IOException.class, () -> preset.writeCopy(temp, 20, Map.of(104, EXPECTED)));
        assertArrayEquals(after, Files.readAllBytes(file));
    }

    @Test void migrateSouChangesOnlyEquippedIdsInAllTwentySetsAndTheActiveRow() throws Exception {
        byte[] source = raw();
        var input = temp.resolve("Config.dat");
        var data = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        for (int set = 0; set <= 20; set++) {
            int base = set == 0 ? BEGIN + 113 * STRIDE + 4 : offset(113, set);
            if (set > 0) data.put(base - 64, (byte) 'Q');
            for (int k = 0; k < 14; k++) data.putInt(base + 4 * k, -1);
            data.putInt(base, 33).putInt(base + 36, 38).putInt(base + 48, 139).putInt(base + 4, 134);
            data.putInt(base + 8, 37).putInt(base + 12, 83).putInt(base + 16, 43).putInt(base + 20, 138);
        }
        byte[] old = config(source);
        Files.write(input, old);
        var folder = temp.resolve("migrated");
        var result = EquipmentPresets.read(input).migrateSou(folder);
        assertEquals(42, result.moved());
        assertEquals(0, result.cleared());
        for (int set = 0; set <= 20; set++) {
            int base = set == 0 ? BEGIN + 113 * STRIDE + 4 : offset(113, set);
            data.putInt(base + 16, 163).putInt(base + 20, 153);
        }
        byte[] output = Files.readAllBytes(result.config());
        try (var z = new InflaterInputStream(new java.io.ByteArrayInputStream(output, 104, output.length - 104))) {
            assertArrayEquals(source, z.readAllBytes());
        }
        assertArrayEquals(old, Files.readAllBytes(input));
        assertThrows(IOException.class, () -> EquipmentPresets.read(input).migrateSou(folder));
        assertArrayEquals(output, Files.readAllBytes(result.config()));
    }

    @Test void unchangedEquipmentIsCopiedWithItsOriginalCompression() throws Exception {
        var input = temp.resolve("Config.dat");
        byte[] source = raw();
        var data = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        for (int set = 0; set <= 20; set++) {
            int base = set == 0 ? BEGIN + 113 * STRIDE + 4 : offset(113, set);
            for (int k = 0; k < 14; k++) data.putInt(base + 4 * k, -1);
            data.putInt(base, 33).putInt(base + 36, 38).putInt(base + 48, 139);
        }
        Files.write(input, config(source));
        var result = EquipmentPresets.read(input).migrateSou(temp.resolve("same"));
        assertEquals(0, result.cleared() + result.moved());
        assertEquals(-1L, Files.mismatch(input, result.config()));
    }

    @Test void invalidLastSouSlotAndUnspecifiedSourceVersionProduceNoCopy() throws Exception {
        var data = raw();
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(offset(113, 20) + 52, 153);
        var input = Files.write(temp.resolve("Config.dat"), config(data));
        var folder = temp.resolve("migrated");
        assertThrows(IOException.class, () -> EquipmentPresets.read(input).migrateSou(folder));
        assertThrows(IllegalArgumentException.class,
                () -> SouEquipmentMigration.main(new String[]{input.toString(), folder.toString()}));
        assertFalse(Files.exists(folder));
    }

    @Test void noCustomNamedPresetNoSouNoPartialCopy() throws Exception {
        var data = raw();
        data[offset(105, 2)] = 9;
        data[offset(106, 2) - 64] = 'B';
        var source = temp.resolve("original.dat");
        Files.write(source, config(data));
        var preset = EquipmentPresets.read(source);
        for (int id : List.of(105, 106, 113, 114, 102)) {
            assertFalse(preset.available(id, 2));
            assertThrows(IOException.class, () -> preset.writeCopy(temp.resolve("no"), 2, Map.of(104, EXPECTED, id, EXPECTED)));
        }
        assertThrows(IOException.class, () -> preset.writeCopy(temp.resolve("no"), 0, Map.of(104, EXPECTED)));
        assertThrows(IOException.class, () -> preset.writeCopy(temp.resolve("no"), 21, Map.of(104, EXPECTED)));
        assertFalse(Files.exists(temp.resolve("no")));
        Files.write(source, config(raw()));
        assertThrows(IOException.class, () -> preset.writeCopy(temp.resolve("no"), 2, Map.of(104, EXPECTED)));
    }

    @Test void malformedOrOldDataCannotBeWritten() throws Exception {
        var input = temp.resolve("Config.dat");
        for (int off : new int[]{0, 0x4438, BEGIN + 0x1080, raw().length - 1}) {
            var data = raw();
            data[off] ^= 1;
            Files.write(input, config(data));
            assertThrows(IOException.class, () -> EquipmentPresets.read(input));
        }
        var good = config(raw());
        for (byte[] invalid : List.of(new byte[15], Arrays.copyOf(good, good.length - 2),
                Arrays.copyOf(good, good.length + 1), ByteBuffer.wrap(good.clone())
                        .order(ByteOrder.LITTLE_ENDIAN).putInt(96, Integer.MAX_VALUE).array())) {
            Files.write(input, invalid);
            assertThrows(IOException.class, () -> EquipmentPresets.read(input));
        }
    }

    @Test void actualModValidatesNormalFcAndInitializerSlots() throws Exception {
        var game = Path.of("target/bhe-user-playable/game");
        assumeTrue(Files.isRegularFile(game.resolve("05ModBfe.pac")));
        var recommendations = EquipmentPresets.recommendations(GameLibrary.open(game));
        assertEquals(10, recommendations.size());
        assertEquals(EXPECTED, recommendations.get(104));
        assertEquals(List.of(17, 21), recommendations.get(103).subList(12, 14));
        assertTrue(recommendations.get(103).subList(0, 12).contains(10));
        assertFalse(recommendations.containsKey(113));
    }
}
