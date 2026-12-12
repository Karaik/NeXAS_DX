package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.giga.nexas.dto.bfe.Bfe.*;

/** Container operations for the PS2 sprite companion and texture sheets. */
final class BfeArchive {
    private static final int PAGE = 2048;
    private static final int LIMIT = 16 * 1024 * 1024;

    private BfeArchive() {}

    static List<byte[]> split(byte[] data) {
        BinaryReader in = new BinaryReader(data);
        require(Arrays.equals(in.readBytes(6), "mrgd00".getBytes(StandardCharsets.US_ASCII)), "Expected mrgd00");
        int count = u16(in);
        int base = 8 + count * 8;
        int previous = base;
        List<byte[]> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int sector = u16(in);
            int displacement = u16(in);
            int pages = u16(in);
            int sizeLow = u16(in);
            int offset = base + sector * PAGE + displacement;
            int capacity = pages * PAGE - displacement;
            int size = capacity - ((capacity - sizeLow) & 0xffff);
            require(displacement < PAGE && offset >= previous && size > 0 && size >= capacity - PAGE &&
                    size <= data.length - offset, "Invalid MRG member " + i);
            entries.add(Arrays.copyOfRange(data, offset, offset + size));
            previous = offset + size;
        }
        return entries;
    }

    static byte[] join(List<byte[]> entries) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        try (BinaryWriter out = new BinaryWriter(result)) {
            out.writeBytes("mrgd00".getBytes(StandardCharsets.US_ASCII));
            u16(out, entries.size());
            int offset = 0;
            for (byte[] part : entries) {
                int displacement = offset % PAGE;
                u16(out, offset / PAGE);
                u16(out, displacement);
                u16(out, (displacement + part.length + PAGE - 1) / PAGE);
                u16(out, part.length & 0xffff);
                offset = Math.addExact(offset, (part.length + 7) & ~7);
            }
            for (byte[] part : entries) {
                out.writeBytes(part);
                out.writeBytes(new byte[(-part.length) & 7]);
            }
        }
        return result.toByteArray();
    }

    static byte[] unpack(BinaryReader in) {
        require(in.readInt() == 0x30585a4d, "Expected MZX0");
        int size = in.readInt();
        require(size > 0 && size <= LIMIT && size % 2 == 0, "Invalid MZX size");
        byte[] raw = new byte[size];
        int cursor = 0;
        int reset = 0;
        int[] dictionary = new int[64];
        int pos = 0;
        while (pos < size) {
            int token = u8(in);
            int type = token & 3;
            int key = token >>> 2;
            int count = type == 2 ? 1 : key + 1;
            int distance = type == 1 ? 2 * (u8(in) + 1) : 2;
            // Some PS2 tiles end in a run extending one or two words beyond the declared output.
            require(count <= (size - pos) / 2 + 2 && (type != 1 || distance <= pos), "Bad MZX reference");
            for (int j = 0; j < count; j++) {
                int word;
                if (type == 3) {
                    word = u16(in);
                    dictionary[cursor++ & 63] = word;
                } else if (type == 2) {
                    word = dictionary[key];
                } else if (type == 0 && reset == 0) {
                    word = 0;
                } else {
                    word = (raw[pos - distance] & 255) | ((raw[pos - distance + 1] & 255) << 8);
                }
                if (pos < size) {
                    raw[pos++] = (byte) word;
                    raw[pos++] = (byte) (word >>> 8);
                }
            }
            reset += count;
            if (reset >= 4096) reset = 0;
        }
        require(!in.hasRemaining(), "Unexpected MZX trailer");
        return raw;
    }

    // Literal runs are valid MZX. Repacking is deterministic and does not depend on the source tokenization.
    static byte[] pack(byte[] raw) throws IOException {
        require(raw.length > 0 && raw.length % 2 == 0 && raw.length <= LIMIT, "Invalid MZX input size");
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        try (BinaryWriter out = new BinaryWriter(result)) {
            out.writeInt(0x30585a4d);
            out.writeInt(raw.length);
            for (int pos = 0; pos < raw.length; pos += 128) {
                int length = Math.min(128, raw.length - pos);
                u8(out, (length / 2 - 1) * 4 + 3);
                out.writeBytes(Arrays.copyOfRange(raw, pos, pos + length));
            }
        }
        return result.toByteArray();
    }
}
