package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.StandardCharsets;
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
    static final Charset NAMES = Charset.forName("windows-31j");
    private static final int NAME_BYTES = 64;
    static final int ENTRY_BYTES = NAME_BYTES + 3 * Integer.BYTES;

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
            var decoder = NAMES.newDecoder();
            for (int i = 0; i < count; i++) {
                String name = readName(entries, decoder);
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

    /** Names occupy 64 bytes even when NUL-terminated. Non-ASCII names must pass strict CP932 decoding. */
    static String readName(ByteBuffer row, CharsetDecoder decoder) throws IOException {
        byte[] data = row.array();
        int start = row.arrayOffset() + row.position();
        int length = 0;
        boolean ascii = true;
        while (length < NAME_BYTES && data[start + length] != 0) {
            if (data[start + length] < 0) ascii = false;
            length++;
        }
        row.position(row.position() + NAME_BYTES);
        if (ascii) return new String(data, start, length, StandardCharsets.US_ASCII);
        return decoder.decode(ByteBuffer.wrap(data, start, length)).toString();
    }

    /** 先序存储的 Huffman 树。比特取反后从最高位读取，1 为分支，0 后接一个字节。 */
    static final class Directory {
        private record Node(Node zero, Node one, byte value) {}
        private final byte[] bytes;
        private final Node root;
        private final Node[] prefixes = new Node[256];
        private final byte[] widths = new byte[256];
        private int cursor;
        private int branches;

        Directory(byte[] bytes) throws IOException {
            this.bytes = bytes;
            root = tree();
            // 对每个八位前缀预走到叶子或第 8 层。长码和末尾不足八位的码仍按位读取。
            for (int prefix = 0; prefix < prefixes.length; prefix++) {
                Node node = root;
                int width = 0;
                while (width < 8 && node.zero() != null) {
                    node = (prefix & (0x80 >>> width)) == 0 ? node.zero() : node.one();
                    width++;
                }
                prefixes[prefix] = node;
                widths[prefix] = (byte) width;
            }
        }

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

        /** The read-only index reuses a single row. The delivery verifier still checks the entire directory first. */
        void readFully(byte[] result) throws IOException {
            for (int i = 0; i < result.length; i++) {
                Node node = root;
                int offset = cursor >>> 3;
                if (offset + 1 < bytes.length) {
                    int pair = (bytes[offset] << 8) | Byte.toUnsignedInt(bytes[offset + 1]);
                    int prefix = (~pair >>> (8 - (cursor & 7))) & 0xff;
                    node = prefixes[prefix];
                    // Native archives typically encode the 64-byte name field's NUL padding with one bit.
                    // Eight identical bits then spell eight identical symbols. Never span a row boundary.
                    if ((prefix == 0 || prefix == 0xff) && widths[prefix] == 1 && result.length - i >= 8) {
                        Arrays.fill(result, i, i + 8, node.value());
                        cursor += 8;
                        i += 7;
                        continue;
                    }
                    cursor += widths[prefix];
                }
                while (node.zero() != null) node = bit() == 0 ? node.zero() : node.one();
                result[i] = node.value();
            }
        }

        ByteBuffer decode(int length) throws IOException {
            byte[] result = new byte[length];
            readFully(result);
            return ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
}
