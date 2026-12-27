package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PacIndexFailureTest {
    @TempDir Path temp;

    @Test
    void acceptsOriginalPaddedSignatureRawMembersAndStrictJapaneseNames() throws Exception {
        Path source = Files.createDirectory(temp.resolve("files"));
        Files.write(source.resolve("空.bin"), new byte[0]);
        Files.writeString(source.resolve("表.dat"), "CP932 trail byte 5c");
        Files.writeString(source.resolve("Z.png"), "raw payload");
        Path archive = temp.resolve("mixed.pac");
        PacOverlay.pack(source, archive);
        var bytes = Files.readAllBytes(archive);
        bytes[3] = 'n';
        Files.write(archive, bytes);
        var index = PacIndex.open(archive);
        assertEquals(List.of("Z.png", "空.bin", "表.dat"), List.copyOf(index.names()));
        assertEquals(0, index.read("空.bin").length);
        assertArrayEquals(Files.readAllBytes(source.resolve("表.dat")), index.read("表.DAT"));
        assertArrayEquals(Files.readAllBytes(source.resolve("Z.png")), index.read("z.PNG"));
        assertThrows(IOException.class, () -> index.read("missing"));
        assertThrows(UnsupportedOperationException.class, () -> index.names().clear());
    }

    @Test
    void readsMultipleInputAndOutputChunksAndHandlesCompressedEmptyOrTinyMembers() throws Exception {
        var random = new byte[800_000];
        new Random(1904).nextBytes(random);
        for (byte[] bytes : List.of(random, new byte[1_048_576], new byte[0], new byte[]{1, 2, 3})) {
            byte[] stream = compressed(bytes);
            Path archive = streamArchive(stream, bytes.length);
            assertArrayEquals(bytes, PacIndex.open(archive).read("A.png"));
        }
    }

    @Test
    void rejectsTruncatedTrailingMalformedAndWrongSizedStreamsAndClosesEveryHandle() throws Exception {
        byte[] raw = new byte[90_000];
        Arrays.fill(raw, (byte) 57);
        byte[] valid = compressed(raw);
        byte[] corrupt = valid.clone();
        corrupt[corrupt.length - 1] ^= 0x7f;
        for (byte[] bad : List.of(corrupt, Arrays.copyOf(valid, valid.length - 1),
                Arrays.copyOf(valid, valid.length + 1), new byte[]{5, 6, 7})) {
            assertBadStream(bad, raw.length);
        }
        assertBadStream(valid, raw.length - 1);
        assertBadStream(valid, raw.length + 1);
        assertBadStream(valid, 0);
        assertBadStream(new byte[0], raw.length);
        var dictionary = new Deflater();
        try {
            dictionary.setDictionary(new byte[]{1, 2, 3});
            var packed = new ByteArrayOutputStream();
            try (var stream = new DeflaterOutputStream(packed, dictionary)) {
                stream.write(raw);
            }
            assertBadStream(packed.toByteArray(), raw.length);
        } finally {
            dictionary.end();
        }
    }

    @Test
    void rejectsInvalidCodedNamesDuplicatesRangesAndTreeTruncation() throws Exception {
        Path source = Files.createDirectory(temp.resolve("input"));
        Files.writeString(source.resolve("A.png"), "one");
        Files.writeString(source.resolve("B.png"), "two");
        Path path = temp.resolve("bad.pac");
        PacOverlay.pack(source, path);
        byte[] original = Files.readAllBytes(path);
        for (String invalid : List.of("../x", "a\\b", "B.PNG", "B:p", " ", "name.", "tail ")) {
            byte[] name = Arrays.copyOf(invalid.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 64);
            rejectDirectory(path, original, 0, name);
        }
        rejectDirectory(path, original, 0, new byte[]{(byte) 0x82, 0});
        rejectDirectory(path, original, 64, littleEndian(11));
        rejectDirectory(path, original, 64, littleEndian(-1));
        rejectDirectory(path, original, 68, littleEndian(256 * 1024 * 1024 + 1));
        rejectDirectory(path, original, 72, littleEndian(-1));
        rejectDirectory(path, original, 72, littleEndian(999));
        Path shortTree = temp.resolve("short.pac");
        Files.write(shortTree, ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x00434150).putInt(1).putInt(4).putShort((short) 0).putInt(2).array());
        assertThrows(Mode4Archive.TruncatedDirectory.class, () -> PacIndex.open(shortTree));
        Files.write(shortTree, ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x00434150).putInt(1).putInt(4).put(new byte[44]).putInt(44).array());
        assertThrows(IOException.class, () -> PacIndex.open(shortTree));
    }

    @Test
    void oneBitRunsCrossRowsButCannotReadPastTheDirectory() throws Exception {
        // Tree with two leaves. Each encoded payload bit stands for either 0x00 or 0xff.
        String tree = "1" + "0" + "00000000" + "0" + "11111111";
        String payload = "0".repeat(70) + "1".repeat(46) + "01".repeat(18);
        String bits = tree + payload;
        byte[] encoded = new byte[(bits.length() + 7) / 8];
        for (int i = 0; i < bits.length(); i++) {
            if (bits.charAt(i) == '0') encoded[i / 8] |= (byte) (0x80 >>> (i & 7));
        }
        byte[] expected = new byte[payload.length()];
        for (int i = 0; i < expected.length; i++) expected[i] = payload.charAt(i) == '0' ? 0 : (byte) 0xff;
        var directory = new Mode4Archive.Directory(encoded);
        byte[] row = new byte[76];
        for (int start : List.of(0, 76)) {
            directory.readFully(row);
            assertArrayEquals(Arrays.copyOfRange(expected, start, start + row.length), row);
        }
        assertThrows(Mode4Archive.TruncatedDirectory.class, () -> directory.readFully(row));
        assertArrayEquals(expected, new Mode4Archive.Directory(encoded).decode(expected.length).array());
    }

    @Test
    void rejectsInvalidHeaderCountModeAndDirectorySizeBeforeAllocating() throws IOException {
        Path archive = streamArchive(compressed(new byte[80]), 80);
        var original = Files.readAllBytes(archive);
        for (int[] patch : List.of(new int[]{0, 0}, new int[]{4, 0}, new int[]{4, 100_001},
                new int[]{8, 7}, new int[]{original.length - 4, Integer.MAX_VALUE})) {
            byte[] corrupt = original.clone();
            ByteBuffer.wrap(corrupt).order(ByteOrder.LITTLE_ENDIAN).putInt(patch[0], patch[1]);
            Files.write(archive, corrupt);
            assertThrows(IOException.class, () -> PacIndex.open(archive));
        }
        Files.write(archive, new byte[]{'P', 'A', 'C'});
        assertThrows(IOException.class, () -> PacIndex.open(archive));
    }

    @Test
    void interruptionIsPreservedAndDoesNotPoisonAnotherRead() throws Exception {
        var raw = new byte[400_000];
        Path path = streamArchive(compressed(raw), raw.length);
        var index = PacIndex.open(path);
        try {
            Thread.currentThread().interrupt();
            assertThrows(InterruptedIOException.class, () -> PacIndex.open(path));
            assertTrue(Thread.currentThread().isInterrupted());
            assertThrows(InterruptedIOException.class, () -> index.read("A.png"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        assertArrayEquals(raw, index.read("A.png"));
        Files.delete(path);
    }

    @Test
    void concurrentCallsAreIndependentAndChangedSourcesAreRejected() throws Exception {
        var raw = new byte[320_000];
        new Random(152).nextBytes(raw);
        Path path = streamArchive(compressed(raw), raw.length);
        var index = PacIndex.open(path);
        var workers = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> checks = new ArrayList<>();
            for (int i = 0; i < 32; i++) checks.add(workers.submit(() -> {
                byte[] copy = index.read("a.png");
                assertArrayEquals(raw, copy);
                copy[0] ^= 1;
                return null;
            }));
            for (var check : checks) check.get(5, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
        }
        Files.setLastModifiedTime(path, FileTime.fromMillis(Files.getLastModifiedTime(path).toMillis() - 10_000));
        assertThrows(IOException.class, index::verifySource);
        assertThrows(IOException.class, () -> index.read("A.png"));
        Files.delete(path);
    }

    private void assertBadStream(byte[] stored, int size) throws IOException {
        Path path = streamArchive(stored, size);
        assertThrows(IOException.class, () -> PacIndex.open(path).read("A.png"));
        Files.delete(path);
    }

    private static byte[] compressed(byte[] raw) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(bytes)) {
            zip.write(raw);
        }
        return bytes.toByteArray();
    }

    private Path streamArchive(byte[] payload, int declaredSize) throws IOException {
        // PacOverlay always stores .png bytes verbatim. Change only the plain-length directory field.
        Path source = Files.createTempDirectory(temp, "raw");
        Files.write(source.resolve("A.png"), payload);
        Path result = temp.resolve(source.getFileName() + ".pac");
        PacOverlay.pack(source, result);
        byte[] bytes = Files.readAllBytes(result);
        patch(bytes, 68, littleEndian(declaredSize));
        return Files.write(result, bytes);
    }

    private static void rejectDirectory(Path path, byte[] original, int offset, byte[] replacement) throws IOException {
        byte[] corrupt = original.clone();
        patch(corrupt, offset, replacement);
        Files.write(path, corrupt);
        assertThrows(IOException.class, () -> PacIndex.open(path));
    }

    private static byte[] littleEndian(int i) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(i).array();
    }

    /** Balanced PacOverlay fixtures use an inverted eight-bit code after a 255-branch tree. */
    private static void patch(byte[] pac, int field, byte[] data) {
        int length = ByteBuffer.wrap(pac).order(ByteOrder.LITTLE_ENDIAN).getInt(pac.length - 4);
        int cursor = (pac.length - 4 - length + field) * 8 + 255 + 256 * 9;
        for (byte value : data) {
            for (int shift = 7; shift >= 0; shift--, cursor++) {
                int mask = 0x80 >>> (cursor & 7);
                if ((value & (1 << shift)) == 0) pac[cursor >>> 3] |= (byte) mask;
                else pac[cursor >>> 3] &= (byte) ~mask;
            }
        }
    }
}
