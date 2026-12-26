package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** 模式 4 只读目录。打开地图和头像时只读取对应成员，每次读完即关闭文件。 */
public final class PacIndex {
    private static final Charset NAMES = Charset.forName("windows-31j");
    record Entry(String name, long offset, int plain, int stored) {}
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Path path;
    private final FileTime modified;
    private final long length;

    public static PacIndex open(Path path) throws IOException {
        return new PacIndex(path.toRealPath());
    }

    private PacIndex(Path path) throws IOException {
        this.path = path;
        modified = Files.getLastModifiedTime(path);
        length = Files.size(path);
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            // 部分原盘容器的第 4 字节非零（如 System.pac 的 PACn）。
            if (file.readInt() >>> 8 != 0x504143) throw new IOException("Unrecognized PAC file · " + path);
            int count = Integer.reverseBytes(file.readInt());
            if (count < 1 || count > 100_000 || Integer.reverseBytes(file.readInt()) != 4) {
                throw new IOException("Expected a mode 4 PAC file · " + path);
            }
            file.seek(length - 4);
            int size = Integer.reverseBytes(file.readInt());
            long start = length - 4 - size;
            if (start < 12 || size <= 0 || size >= 16 * 1024 * 1024) throw new IOException("Invalid PAC directory · " + path);
            var encoded = new byte[size];
            file.seek(start);
            file.readFully(encoded);
            var table = new Mode4Archive.Directory(encoded).decode(count * 76);
            for (int i = 0; i < count; i++) {
                byte[] raw = new byte[64];
                table.get(raw);
                int n = 0;
                while (n < raw.length && raw[n] != 0) n++;
                String name = NAMES.newDecoder().decode(ByteBuffer.wrap(raw, 0, n)).toString();
                long offset = Integer.toUnsignedLong(table.getInt());
                int plain = table.getInt(), stored = table.getInt();
                if (name.isBlank() || name.contains("/") || name.contains("\\") || name.contains(":")
                        || name.equals(".") || name.endsWith(".") || name.endsWith(" ")
                        || offset < 12 || plain < 0 || stored < 0 || Math.max(plain, stored) > 256 * 1024 * 1024
                        || offset + stored > start || entries.putIfAbsent(key(name), new Entry(name, offset, plain, stored)) != null) {
                    throw new IOException("Invalid PAC entry · " + name);
                }
            }
        }
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    public Collection<String> names() { return entries.values().stream().map(Entry::name).toList(); }
    public boolean contains(String name) { return entries.containsKey(key(name)); }

    Path path() { return path; }
    Entry entry(String name) { return entries.get(key(name)); }

    public void verifySource() throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || length != Files.size(path)
                || !modified.equals(Files.getLastModifiedTime(path))) {
            throw new IOException("The game files changed. Reconnect the game folder · " + path);
        }
    }

    public byte[] read(String name) throws IOException {
        Entry entry = entries.get(key(name));
        if (entry == null) throw new IOException("Missing PAC entry " + name + " · " + path);
        verifySource();
        byte[] raw = new byte[entry.stored()];
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            file.seek(entry.offset());
            file.readFully(raw);
        }
        if (entry.plain() == raw.length) return raw;
        var inflater = new Inflater();
        try (var in = new InflaterInputStream(new ByteArrayInputStream(raw), inflater)) {
            byte[] data = in.readNBytes(entry.plain());
            if (data.length != entry.plain() || in.read() != -1 || !inflater.finished()
                    || inflater.getBytesRead() != raw.length) throw new IOException("Could not decompress " + name);
            return data;
        } finally {
            inflater.end();
        }
    }
}
