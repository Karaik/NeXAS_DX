package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** 模式 4 只读目录。打开地图和头像时只读取对应成员，每次读完即关闭文件。 */
public final class PacIndex {
    private static final int MEMBER_LIMIT = 256 * 1024 * 1024;
    private static final int IO_CHUNK = 128 * 1024;
    record Entry(String name, long offset, int plain, int stored) {}
    private final Map<String, Entry> entries;
    private final Path path;
    private final BasicFileAttributes source;

    public static PacIndex open(Path path) throws IOException {
        checkInterrupted();
        return new PacIndex(path.toRealPath());
    }

    private PacIndex(Path path) throws IOException {
        this.path = path;
        source = attributes();
        if (!source.isRegularFile()) throw new IOException("Expected a PAC file · " + path);
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            // 部分原盘容器的第 4 字节非零（如 System.pac 的 PACn）。
            if (file.readInt() >>> 8 != 0x504143) throw new IOException("Unrecognized PAC file · " + path);
            int count = Integer.reverseBytes(file.readInt());
            if (count < 1 || count > 100_000 || Integer.reverseBytes(file.readInt()) != 4) {
                throw new IOException("Expected a mode 4 PAC file · " + path);
            }
            file.seek(source.size() - 4);
            int size = Integer.reverseBytes(file.readInt());
            long start = source.size() - 4 - size;
            if (start < 12 || size <= 0 || size >= 16 * 1024 * 1024) throw new IOException("Invalid PAC directory · " + path);
            file.seek(start);
            var directory = new Mode4Archive.Directory(readBytes(file, size));
            var row = ByteBuffer.allocate(Mode4Archive.ENTRY_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            var decoder = Mode4Archive.NAMES.newDecoder();
            entries = new LinkedHashMap<>((count * 4 + 2) / 3);
            // 逐行复用缓冲和解码器。索引只保留名称及偏移，不持有整张解压表。
            for (int i = 0; i < count; i++) {
                if ((i & 63) == 0) checkInterrupted();
                directory.readFully(row.array());
                row.clear();
                String name = Mode4Archive.readName(row, decoder);
                long offset = Integer.toUnsignedLong(row.getInt());
                int plain = row.getInt(), stored = row.getInt();
                if (name.isBlank() || name.contains("/") || name.contains("\\") || name.contains(":")
                        || name.equals(".") || name.endsWith(".") || name.endsWith(" ")
                        || offset < 12 || plain < 0 || stored < 0 || Math.max(plain, stored) > MEMBER_LIMIT
                        || offset + stored > start || entries.putIfAbsent(key(name), new Entry(name, offset, plain, stored)) != null) {
                    throw new IOException("Invalid PAC entry · " + name);
                }
            }
        }
        verifySource();
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    public Collection<String> names() { return entries.values().stream().map(Entry::name).toList(); }
    public boolean contains(String name) { return entries.containsKey(key(name)); }

    Path path() { return path; }
    Entry entry(String name) { return entries.get(key(name)); }

    private BasicFileAttributes attributes() throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    public void verifySource() throws IOException {
        checkInterrupted();
        var current = attributes();
        if (!current.isRegularFile() || source.size() != current.size()
                || !source.lastModifiedTime().equals(current.lastModifiedTime())
                || !source.creationTime().equals(current.creationTime())
                || !Objects.equals(source.fileKey(), current.fileKey())) {
            throw new IOException("The game files changed. Reconnect the game folder · " + path);
        }
    }

    public byte[] read(String name) throws IOException {
        Entry entry = entries.get(key(name));
        if (entry == null) throw new IOException("Missing PAC entry " + name + " · " + path);
        verifySource();
        byte[] result;
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            file.seek(entry.offset());
            result = entry.plain() == entry.stored() ? readBytes(file, entry.plain()) : inflate(file, entry);
        }
        verifySource();
        return result;
    }

    private static byte[] readBytes(RandomAccessFile file, int length) throws IOException {
        var result = new byte[length];
        for (int pos = 0; pos < length; pos += IO_CHUNK) {
            checkInterrupted();
            file.readFully(result, pos, Math.min(IO_CHUNK, length - pos));
        }
        return result;
    }

    /** Inflate directly into the caller's array. Do not retain native state or share buffers across concurrent reads. */
    private static byte[] inflate(RandomAccessFile file, Entry entry) throws IOException {
        // A DEFLATE match can emit at most 258 bytes and needs at least two Huffman bits.
        // Reject impossible declarations before allocating the output for a tiny corrupt stream.
        if (entry.stored() == 0 || entry.plain() > 1032L * entry.stored()) {
            throw new IOException("Invalid compressed size · " + entry.name());
        }
        byte[] result = new byte[entry.plain()];
        byte[] packed = new byte[Math.min(8 * 1024, entry.stored())];
        int left = entry.stored();
        int position = 0;
        var inflater = new Inflater();
        try {
            while (!inflater.finished()) {
                checkInterrupted();
                if (inflater.needsInput()) {
                    if (left == 0) throw new IOException("Truncated compressed member · " + entry.name());
                    int count = Math.min(left, packed.length);
                    file.readFully(packed, 0, count);
                    left -= count;
                    inflater.setInput(packed, 0, count);
                }
                // A zlib trailer may start in the next input chunk even when the expected output is full.
                int room = result.length - position;
                int written = room == 0 ? inflater.inflate(new byte[1])
                        : inflater.inflate(result, position, Math.min(room, IO_CHUNK));
                if (written > room || inflater.needsDictionary()
                        || (written == 0 && !inflater.finished() && !inflater.needsInput())) {
                    throw new IOException("Invalid compressed member · " + entry.name());
                }
                position += written;
            }
            if (position != result.length || inflater.getBytesRead() != entry.stored()) {
                throw new IOException("Wrong compressed member length · " + entry.name());
            }
            return result;
        } catch (DataFormatException ex) {
            throw new IOException("Could not decompress " + entry.name(), ex);
        } finally {
            inflater.end();
        }
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("PAC read cancelled.");
    }
}
