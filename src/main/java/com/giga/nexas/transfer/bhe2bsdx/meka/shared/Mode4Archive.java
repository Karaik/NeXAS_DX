package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** 与 tools/bfe_delivery/pac.py 相同的 NeXAS 模式 4 目录和载荷格式。逐成员解压和比较，不另存整份游戏。 */
final class Mode4Archive {
    private static final Charset NAMES = Charset.forName("windows-31j");
    private static final int NAME_BYTES = 64;
    private static final int ENTRY_BYTES = NAME_BYTES + 3 * Integer.BYTES;

    private Mode4Archive() {}

    static final class TruncatedDirectory extends IOException {
        TruncatedDirectory() { super("PAC 目录被截断"); }
    }

    static boolean verifyIfSupported(Path source, Path pac) throws IOException {
        try (var file = new RandomAccessFile(pac.toFile(), "r")) {
            if (file.readInt() != 0x50414300) throw new IOException("无效的 PAC 文件头: " + pac);
            int count = Integer.reverseBytes(file.readInt());
            if (Integer.reverseBytes(file.readInt()) != 4) return false;
            Map<String, Path> remaining = new HashMap<>();
            try (var paths = Files.list(source)) {
                for (Path path : paths.toList()) {
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("需要平铺资源: " + path);
                    remaining.put(path.getFileName().toString(), path);
                }
            }
            if (count != remaining.size() || count <= 0 || count > 100_000) throw new IOException("PAC 成员数量不匹配");
            file.seek(file.length() - Integer.BYTES);
            int size = Integer.reverseBytes(file.readInt());
            long start = file.length() - Integer.BYTES - size;
            if (start < 12 || size <= 0 || size >= 16 * 1024 * 1024) throw new IOException("PAC 目录范围错误");
            byte[] encoded = new byte[size];
            file.seek(start);
            file.readFully(encoded);
            ByteBuffer entries = new Directory(encoded).decode(count * ENTRY_BYTES);
            byte[] expected = new byte[64 * 1024], actual = new byte[expected.length];
            for (int i = 0; i < count; i++) {
                byte[] raw = new byte[NAME_BYTES];
                entries.get(raw);
                int length = 0;
                while (length < raw.length && raw[length] != 0) length++;
                String name = NAMES.newDecoder().decode(ByteBuffer.wrap(raw, 0, length)).toString();
                // 只允许源目录中实际存在的文件名，并且每个名称只能消费一次。
                Path input = remaining.remove(name);
                long offset = Integer.toUnsignedLong(entries.getInt());
                int plain = entries.getInt(), stored = entries.getInt();
                // 小文件的 zlib 头可能令压缩流比原文更长。
                if (input == null || Files.size(input) != plain || offset < 12 || stored < 0
                        || offset + stored > start) throw new IOException("PAC 成员不匹配: " + name);
                file.seek(offset);
                compare(input, file, stored, plain, expected, actual);
            }
            return true;
        }
    }

    private static void compare(Path file, RandomAccessFile pac, int stored, int length,
                                byte[] expected, byte[] actual) throws IOException {
        InputStream compressed = new InputStream() {
            private int remaining = stored;
            @Override public int read() throws IOException {
                if (remaining == 0) return -1;
                remaining--;
                return pac.readUnsignedByte();
            }
            @Override public int read(byte[] b, int off, int len) throws IOException {
                if (len == 0) return 0;
                if (remaining == 0) return -1;
                int count = Math.min(len, remaining);
                pac.readFully(b, off, count);
                remaining -= count;
                return count;
            }
        };
        Inflater inflater = stored == length ? null : new Inflater();
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
             InputStream decoded = inflater == null ? compressed : new InflaterInputStream(compressed, inflater, 32 * 1024)) {
            int read;
            while ((read = input.read(expected)) != -1) {
                if (decoded.readNBytes(actual, 0, read) != read || !Arrays.equals(expected, 0, read, actual, 0, read)) {
                    throw new IOException("PAC 解压内容不一致: " + file);
                }
            }
            if (decoded.read() != -1 || inflater != null && (!inflater.finished() || inflater.getBytesRead() != stored)) {
                throw new IOException("PAC 压缩流长度不一致: " + file);
            }
        } finally {
            if (inflater != null) inflater.end();
        }
    }

    /** 先序存储的 Huffman 树。比特取反后从最高位读取，1 为分支，0 后接一个字节。 */
    private static final class Directory {
        private record Node(Node zero, Node one, byte value) {}
        private final byte[] bytes;
        private int cursor;
        private int branches;

        Directory(byte[] bytes) { this.bytes = bytes; }

        private int bit() throws IOException {
            if (cursor >= bytes.length * 8) throw new TruncatedDirectory();
            int index = cursor++;
            return 1 ^ ((bytes[index / 8] >> (7 - index % 8)) & 1);
        }

        private Node tree() throws IOException {
            if (bit() == 1) {
                if (++branches >= 256) throw new IOException("PAC 目录树过大");
                return new Node(tree(), tree(), (byte) 0);
            }
            int value = 0;
            for (int i = 0; i < 8; i++) value = value * 2 + bit();
            return new Node(null, null, (byte) value);
        }

        ByteBuffer decode(int length) throws IOException {
            Node root = tree();
            byte[] result = new byte[length];
            for (int i = 0; i < length; i++) {
                Node node = root;
                while (node.zero() != null) node = bit() == 0 ? node.zero() : node.one();
                result[i] = node.value();
            }
            return ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
}
