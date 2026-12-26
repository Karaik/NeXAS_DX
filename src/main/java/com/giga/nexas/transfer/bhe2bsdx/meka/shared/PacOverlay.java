package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.DeflaterOutputStream;

/**
 * Stage Studio edits the small script/AI layer of a cumulative mode-4 PAC.
 * Transfer unchanged compressed members verbatim. Check the completed archive
 * with the same reader as the game library before the caller publishes it.
 */
public final class PacOverlay {
    private static final Charset NAMES = Charset.forName("windows-31j");

    private PacOverlay() {}

    /** Pack one flat character stage with no open native helper or working
     * directory. This also handles long Unicode build paths. Files are read
     * one at a time, then the independent mode-4 verifier checks every byte.
     */
    public static void pack(Path source, Path destination) throws IOException {
        if (!source.toRealPath().getParent().equals(destination.toAbsolutePath().normalize().getParent()))
            throw new IOException("Expected a sibling PAC for the managed input");
        var files = new TreeMap<String, Path>(String.CASE_INSENSITIVE_ORDER);
        try (var stream = Files.list(source)) {
            for (var file : stream.toList()) {
                String name = file.getFileName().toString();
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        || files.putIfAbsent(name, file) != null || Files.size(file) > 256L * 1024 * 1024) {
                    throw new IOException("Unexpected PAC input · " + file);
                }
            }
        }
        if (files.isEmpty() || files.size() > 100_000) throw new IOException("Invalid PAC size");
        var directory = ByteBuffer.allocate(76 * files.size()).order(ByteOrder.LITTLE_ENDIAN);
        try (var out = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW)) {
            header(out, files.size());
            long offset = 12;
            for (var file : files.entrySet()) {
                var raw = Files.readAllBytes(file.getValue());
                var stored = compress(file.getKey(), raw);
                out.write(stored);
                addName(directory, file.getKey());
                directory.putInt(Math.toIntExact(offset)).putInt(raw.length).putInt(stored.length);
                offset += stored.length;
            }
            finish(out, directory);
        }
        PacDeliveryVerifier.verify(source, destination);
    }

    private static void header(java.io.OutputStream out, int size) throws IOException {
        out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(0x434150)
                .putInt(size).putInt(4).array());
    }

    private static void addName(ByteBuffer directory, String name) throws IOException {
        int start = directory.position();
        var encoded = NAMES.newEncoder().encode(CharBuffer.wrap(name));
        if (encoded.remaining() >= 64) throw new IOException("PAC name exceeds 63 bytes · " + name);
        directory.put(encoded).position(start + 64);
    }

    private static void finish(java.io.OutputStream out, ByteBuffer directory) throws IOException {
        var packed = new Directory(directory.array()).encode();
        out.write(packed);
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(packed.length).array());
    }

    public static void write(PacIndex source, Path destination, Map<String, byte[]> replacements,
                             Set<String> removed) throws IOException {
        var entries = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        for (String name : source.names()) {
            if (!removed.contains(name)) entries.put(name, name);
        }
        var changes = new TreeMap<String, byte[]>(String.CASE_INSENSITIVE_ORDER);
        for (var item : replacements.entrySet()) {
            String name = item.getKey();
            if (name.isBlank() || name.contains("/") || name.contains("\\") || name.contains(":")
                    || name.indexOf(0) >= 0 || name.endsWith(".") || name.endsWith(" ")
                    || changes.putIfAbsent(name, item.getValue()) != null) {
                throw new IOException("Invalid or duplicate PAC name · " + name);
            }
            entries.putIfAbsent(name, name);
        }
        if (entries.isEmpty() || entries.size() > 100_000) throw new IOException("Invalid PAC size");
        var directory = ByteBuffer.allocate(76 * entries.size()).order(ByteOrder.LITTLE_ENDIAN);
        source.verifySource();
        // CREATE_NEW is important for paths supplied by the editor. Only write
        // inside its private temporary directory and never follow an old file.
        try (var out = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW);
             var in = new RandomAccessFile(source.path().toFile(), "r")) {
            header(out, entries.size());
            long offset = 12;
            byte[] buffer = new byte[65536];
            for (String name : entries.values()) {
                addName(directory, name);
                int stored, plain;
                var replacement = changes.get(name);
                if (replacement != null) {
                    var bytes = compress(name, replacement);
                    plain = replacement.length;
                    stored = bytes.length;
                    out.write(bytes);
                } else {
                    var original = source.entry(name);
                    plain = original.plain();
                    stored = original.stored();
                    in.seek(original.offset());
                    for (int left = stored; left > 0; ) {
                        int n = Math.min(left, buffer.length);
                        in.readFully(buffer, 0, n);
                        out.write(buffer, 0, n);
                        left -= n;
                    }
                }
                directory.putInt(Math.toIntExact(offset)).putInt(plain).putInt(stored);
                offset += stored;
            }
            finish(out, directory);
        }
        var result = PacIndex.open(destination);
        if (!new ArrayList<>(result.names()).equals(new ArrayList<>(entries.values())))
            throw new IOException("Exported PAC directory differs from the intended member list.");
        for (String name : entries.values()) {
            byte[] data = changes.get(name);
            if (!Arrays.equals(data == null ? source.read(name) : data, result.read(name))) {
                throw new IOException("Exported PAC member differs · " + name);
            }
        }
        source.verifySource();
    }

    private static byte[] compress(String name, byte[] raw) throws IOException {
        String key = name.toLowerCase(Locale.ROOT);
        if (key.endsWith(".png") || key.endsWith(".ogg")) return raw;
        var bytes = new ByteArrayOutputStream();
        try (var stream = new DeflaterOutputStream(bytes)) {
            stream.write(raw);
        }
        return bytes.size() < raw.length ? bytes.toByteArray() : raw;
    }

    // The directory stores a prefix tree, then bits in MSB-first order, all
    // inverted. A balanced tree has exactly one eight-bit code per byte. At
    // 1,800 entries this costs 134 KiB and avoids a second native pack pass.
    private static final class Directory {
        private final byte[] raw;
        private final byte[] encoded;
        private int cursor;

        Directory(byte[] raw) {
            this.raw = raw;
            // 255 branches and 256 nine-bit leaves, rounded up to 320 bytes.
            encoded = new byte[320 + raw.length];
        }

        byte[] encode() {
            tree(0, 256);
            for (byte value : raw) octet(value);
            return encoded;
        }

        private void tree(int start, int count) {
            bit(count == 1 ? 0 : 1);
            if (count == 1) {
                octet(start);
            } else {
                tree(start, count / 2);
                tree(start + count / 2, count / 2);
            }
        }

        private void octet(int value) {
            for (int i = 7; i >= 0; i--) bit((value >>> i) & 1);
        }

        private void bit(int value) {
            if (value == 0) encoded[cursor / 8] |= (byte) (0x80 >>> (cursor % 8));
            cursor++;
        }
    }
}
