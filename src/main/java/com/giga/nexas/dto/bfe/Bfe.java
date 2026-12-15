package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.Arrays;

/** Shared little-endian IO for the fixed-width BFE records. */
@Getter
@Setter
public abstract class Bfe {
    public static final Charset JAPANESE = Charset.forName("windows-31j");
    private String extensionName;
    private String charset;

    protected final void load(String extensionName, byte[] bytes, Charset encoding) throws IOException {
        this.extensionName = extensionName;
        this.charset = encoding.name();
        BinaryReader in = new BinaryReader(bytes, charset);
        try {
            readData(in);
        } catch (IndexOutOfBoundsException ex) {
            throw new IOException("Truncated BFE " + extensionName + " at " + in.getPosition(), ex);
        }
        if (in.hasRemaining()) {
            throw new IOException("Unexpected trailing bytes in BFE " + extensionName + " at " + in.getPosition());
        }
    }

    protected abstract void readData(BinaryReader in) throws IOException;
    protected abstract void writeData(BinaryWriter out) throws IOException;

    public final byte[] toBytes() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BinaryWriter out = new BinaryWriter(bytes, charset)) {
            writeData(out);
        }
        return bytes.toByteArray();
    }

    static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }

    static int u8(BinaryReader in) {
        return Byte.toUnsignedInt(in.readByte());
    }

    static int u16(BinaryReader in) {
        return Short.toUnsignedInt(in.readShort());
    }

    static void u8(BinaryWriter out, int value) throws IOException {
        require(value >= 0 && value <= 255, "Unsigned byte out of range: " + value);
        out.writeByte((byte) value);
    }

    static void i8(BinaryWriter out, int value) throws IOException {
        require(value >= -128 && value <= 127, "Signed byte out of range: " + value);
        out.writeByte((byte) value);
    }

    static void u16(BinaryWriter out, int value) throws IOException {
        require(value >= 0 && value <= 65535, "Unsigned short out of range: " + value);
        out.writeShort((short) value);
    }

    static short[] shorts(BinaryReader in, int count) {
        short[] fields = new short[count];
        for (int i = 0; i < count; i++) fields[i] = in.readShort();
        return fields;
    }

    static void shorts(BinaryWriter out, short[] fields, int count) throws IOException {
        require(fields.length == count, "Expected " + count + " shorts");
        for (short field : fields) out.writeShort(field);
    }

    static void bytes(BinaryWriter out, byte[] fields, int count) throws IOException {
        require(fields.length == count, "Expected " + count + " bytes");
        out.writeBytes(fields);
    }

    record Text(String value, byte[] tail) {}

    static Text fixedString(BinaryReader in, int width) throws IOException {
        byte[] raw = in.readBytes(width);
        int end = 0;
        while (end < width && raw[end] != 0) end++;
        String value = in.getCharset().newDecoder().decode(ByteBuffer.wrap(raw, 0, end)).toString();
        return new Text(value, Arrays.copyOfRange(raw, end, width));
    }

    static void fixedString(BinaryWriter out, int width, String value, byte[] tail) throws IOException {
        require(value.indexOf(0) < 0 && out.getCharset().newEncoder().canEncode(value),
                "Invalid text for " + out.getCharset());
        byte[] encoded = value.getBytes(out.getCharset());
        require(encoded.length < width || (encoded.length == width && tail.length == 0),
                "Text exceeds fixed width " + width);
        require(tail.length <= width && (tail.length == 0 || tail[0] == 0), "Invalid string tail");
        // Preserve the absolute position of bytes beyond the NUL, including MSVC 0xcc padding.
        byte[] raw = Arrays.copyOf(encoded, width);
        int kept = Math.min(tail.length, width - encoded.length - 1);
        if (kept > 0) System.arraycopy(tail, tail.length - kept, raw, width - kept, kept);
        out.writeBytes(raw);
    }
}
