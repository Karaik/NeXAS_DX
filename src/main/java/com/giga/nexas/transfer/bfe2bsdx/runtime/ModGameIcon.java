package com.giga.nexas.transfer.bfe2bsdx.runtime;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Use the project's existing 32 px artwork in the final MOD executable.
 * DiveX calls LoadIconA(hInstance, 150). Its one RT_ICON is already an exact
 * fit for a 32-bit DIB with a 1-bit AND mask. Preserve all resource offsets.
 */
final class ModGameIcon {
    static final int OFFSET = 0x471480;
    static final int SIZE = 32;
    static final int HEADER = 40;
    static final int LENGTH = HEADER + SIZE * SIZE * 4 + SIZE * 4;
    private static final String STOCK_SHA = "26fef45e5d0f08691c2a513b4fefa5457aa3ff7115707be2a865a0611cc3a611";

    private ModGameIcon() {}

    static void install(byte[] mod) {
        var pe = ByteBuffer.wrap(mod).order(ByteOrder.LITTLE_ENDIAN);
        var group = HexFormat.of().parseHex("0000010001002020000001002000a81000000100");
        if (mod.length < 0x472600 || pe.getInt(0x46b610) != 0x8bf480 || pe.getInt(0x46b614) != LENGTH
                || pe.getInt(0x46b8d0) != 0x8c0528 || pe.getInt(0x46b8d4) != group.length
                || !Arrays.equals(mod, 0x472528, 0x472528 + group.length, group, 0, group.length)
                || !digest(mod).equals(STOCK_SHA)) {
            throw new IllegalStateException("Unexpected DiveX 1.08 icon resource");
        }
        try {
            var image = read32(Files.readAllBytes(Path.of("src/main/resources/icon.ico")));
            // The ICO contains PNGs. Repack the native-size frame as bottom-up
            // BGRA, keeping the original BITMAPINFOHEADER and resource directory.
            var pixels = ByteBuffer.allocate(LENGTH - HEADER).order(ByteOrder.LITTLE_ENDIAN);
            for (int row = 0; row < SIZE; row++) {
                for (int x = 0; x < SIZE; x++) {
                    int argb = image.getRGB(x, SIZE - row - 1);
                    pixels.putInt(argb);
                    if ((argb >>> 24) == 0) {
                        int index = SIZE * SIZE * 4 + row * 4 + x / 8;
                        pixels.put(index, (byte) (pixels.get(index) | (0x80 >>> (x % 8))));
                    }
                }
            }
            System.arraycopy(pixels.array(), 0, mod, OFFSET + HEADER, pixels.capacity());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the project icon", e);
        }
    }

    private static String digest(byte[] mod) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(mod, OFFSET, LENGTH);
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static BufferedImage read32(byte[] ico) throws IOException {
        var data = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        if (ico.length < 6 || data.getInt(0) != 0x10000) throw new IOException("Invalid ICO header");
        int count = Short.toUnsignedInt(data.getShort(4));
        int end = 6 + 16 * count;
        if (end > ico.length) throw new IOException("Truncated ICO directory");
        for (int entry = 6; entry < end; entry += 16) {
            if (data.get(entry) != SIZE || data.get(entry + 1) != SIZE || data.getShort(entry + 6) != 32) continue;
            int length = data.getInt(entry + 8);
            int start = data.getInt(entry + 12);
            if (start < end || length < 1 || start > ico.length - length) throw new IOException("Invalid ICO range");
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(ico, start, length))) {
                var png = ImageIO.getImageReadersByFormatName("png").next();
                try {
                    png.setInput(input);
                    if (png.getWidth(0) == SIZE && png.getHeight(0) == SIZE) return png.read(0);
                } finally {
                    png.dispose();
                }
            }
        }
        throw new IOException("Expected the 32-bit, 32-pixel project icon");
    }
}
