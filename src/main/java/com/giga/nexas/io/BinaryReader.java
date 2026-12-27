package com.giga.nexas.io;

import cn.hutool.core.util.CharsetUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;

public class BinaryReader {

    private final byte[] data;
    private int position = 0;
    private final ByteBuffer view;
    private Charset charset = Charset.forName("windows-31j");

    public BinaryReader(byte[] data) {
        this.data = data;
        this.view = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    public BinaryReader(byte[] data, String charsetName) {
        this(data);
        this.charset = CharsetUtil.charset(charsetName);
    }

    public void setLittleEndian(boolean littleEndian) {
        view.order(littleEndian ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    }

    public Charset getCharset() {
        return charset;
    }

    public void setCharset(String charsetName) {
        this.charset = CharsetUtil.charset(charsetName);
    }

    // Absolute reads keep seek() and the original byte offsets authoritative.
    // Avoid allocating a short-lived byte[] for every scalar in every tile.
    private int take(int size) {
        checkAvailable(size);
        int start = position;
        position += size;
        return start;
    }

    public byte readByte() { return data[take(1)]; }
    public int readInt() { return view.getInt(take(Integer.BYTES)); }
    public short readShort() { return view.getShort(take(Short.BYTES)); }
    public long readLong() { return view.getLong(take(Long.BYTES)); }
    public double readDouble() { return view.getDouble(take(Double.BYTES)); }

    public String readNullTerminatedString() {
        int start = position;
        while (position < data.length && data[position] != 0) {
            position++;
        }
        int end = take(1); // skip the terminator
        return new String(data, start, end - start, charset);
    }

    public byte[] readBytes(int length) {
        int start = take(length);
        return java.util.Arrays.copyOfRange(data, start, position);
    }

    private void checkAvailable(int length) {
        if (length < 0 || length > data.length - position) {
            throw new IndexOutOfBoundsException("not enough remaining bytes: " + (data.length - position) + " < " + length + ", offset = " + position);
        }
    }

    public void seek(int newPosition) {
        if (newPosition < 0 || newPosition > data.length) {
            throw new IllegalArgumentException("invalid seek position: " + newPosition);
        }
        this.position = newPosition;
    }

    public int getPosition() {
        return position;
    }

    public boolean hasRemaining() {
        return position < data.length;
    }

    public int remaining() {
        return data.length - position;
    }
}
