package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Getter
@Setter
public final class BfeGrp extends Bfe {
    public enum Format { GR2, PS2 }
    private Format format;
    private int width, height;
    private int bitsPerPixel;
    private byte[] pixels, palette;
    private int tileWidth, tileHeight, columns, rows, shortField12, shortField14;
    private byte[] tileFlags;
    private List<byte[]> tiles = new ArrayList<>();

    public static BfeGrp parse(byte[] data, Charset encoding) throws IOException {
        BfeGrp result = new BfeGrp();
        result.load("grp", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) {
        if (Arrays.equals(in.readBytes(3), "GR2".getBytes(StandardCharsets.US_ASCII))) {
            format = Format.GR2;
            bitsPerPixel = u16(in);
            width = in.readInt();
            height = in.readInt();
            int pixelCount = pixelBytes();
            int unpacked = in.readInt();
            require(unpacked == pixelCount + paletteBytes(), "Unexpected GR2 dimensions");
            byte[] raw = decodeGr2(in, unpacked);
            pixels = Arrays.copyOf(raw, pixelCount);
            palette = Arrays.copyOfRange(raw, pixelCount, unpacked);
        } else {
            in.seek(0);
            format = Format.PS2;
            List<byte[]> sections = BfeArchive.split(in.readBytes(in.remaining()));
            require(!sections.isEmpty(), "Missing PS2 sheet header");
            BinaryReader header = new BinaryReader(sections.get(0));
            width = u16(header);
            height = u16(header);
            tileWidth = u16(header);
            tileHeight = u16(header);
            columns = u16(header);
            rows = u16(header);
            shortField12 = u16(header);
            shortField14 = u16(header);
            tileFlags = header.readBytes(header.remaining());
            for (int i = 1; i < sections.size(); i++) {
                tiles.add(BfeArchive.unpack(new BinaryReader(sections.get(i))));
            }
            validateTiles();
        }
    }

    private static byte[] decodeGr2(BinaryReader in, int unpacked) {
        int count = in.readInt();
        require(count > 0 && count <= unpacked, "Invalid GR2 token count");
        byte[] controls = in.readBytes((count + 7) / 8);
        require(in.readInt() == in.remaining(), "Invalid GR2 payload length");
        byte[] raw = new byte[unpacked];
        int pos = 0;
        for (int i = 0; i < count; i++) {
            if ((controls[i / 8] & (1 << (i % 8))) == 0) {
                raw[pos++] = in.readByte();
            } else {
                int token = u16(in);
                int distance = (token >>> 5) + 1;
                int length = (token & 31) + 1;
                require(pos + length <= unpacked, "Overlong GR2 reference");
                for (int j = 0; j < length; j++, pos++) {
                    if (pos >= distance) raw[pos] = raw[pos - distance];
                }
            }
        }
        require(pos == unpacked, "Short GR2 payload");
        return raw;
    }

    private int pixelBytes() {
        require(bitsPerPixel == 8 || bitsPerPixel == 24, "Expected 8 or 24 bit GR2");
        require(width > 0 && height > 0 && (long) width * height <= 16 * 1024 * 1024, "Invalid GR2 size");
        return width * height * (bitsPerPixel / 8);
    }

    private int paletteBytes() {
        return bitsPerPixel == 8 ? 768 : 0;
    }

    private void validateTiles() {
        require(tileWidth == 128 && tileHeight == 128 && width > 0 && height > 0 &&
                columns == (width + 127) / 128 && rows == (height + 127) / 128, "Invalid PS2 sheet grid");
        require(tiles.size() == columns * rows && tileFlags.length == tiles.size(), "Invalid PS2 tile count");
        for (byte[] tile : tiles) require(tile.length == 6144, "Expected a 6144-byte PS2 tile");
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        if (format == Format.GR2) {
            require(pixels.length == pixelBytes() && palette.length == paletteBytes(), "Invalid GR2 payload");
            out.writeBytes("GR2".getBytes(StandardCharsets.US_ASCII));
            u16(out, bitsPerPixel);
            out.writeInt(width);
            out.writeInt(height);
            int size = pixels.length + palette.length;
            out.writeInt(size);
            out.writeInt(size);
            out.writeBytes(new byte[(size + 7) / 8]);
            out.writeInt(size);
            out.writeBytes(pixels);
            out.writeBytes(palette);
        } else {
            require(format == Format.PS2, "Missing GRP format");
            validateTiles();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (BinaryWriter header = new BinaryWriter(bytes)) {
                u16(header, width);
                u16(header, height);
                u16(header, tileWidth);
                u16(header, tileHeight);
                u16(header, columns);
                u16(header, rows);
                u16(header, shortField12);
                u16(header, shortField14);
                header.writeBytes(tileFlags);
            }
            List<byte[]> sections = new ArrayList<>();
            sections.add(bytes.toByteArray());
            for (byte[] tile : tiles) sections.add(BfeArchive.pack(tile));
            out.writeBytes(BfeArchive.join(sections));
        }
    }
}
