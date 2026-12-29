package com.giga.nexas.transfer.bfe2bsdx.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static com.giga.nexas.transfer.bfe2bsdx.runtime.ModGameIcon.*;
import static org.junit.jupiter.api.Assertions.*;

class ModGameIconTest {
    private static byte[] input() throws IOException {
        var build = new ObjectMapper().readTree(Path.of("target/bfe-eight-builds/latest.json").toFile());
        return Files.readAllBytes(Path.of(build.required("exe").asText()));
    }

    @Test void finalModUsesTheProjectImageAndKeepsTheNativeIconLayout() throws IOException {
        byte[] source = input();
        byte[] unchanged = source.clone();
        byte[] output = RosterExpansion.expand(source, 123, 127);
        assertArrayEquals(unchanged, source);
        byte[] expected = Files.readAllBytes(Path.of("src/main/resources/icon.ico"));
        var image = read32(expected);
        var data = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN);
        int pixels = OFFSET + HEADER;
        int mask = pixels + 4 * SIZE * SIZE;
        assertFalse(Arrays.equals(source, OFFSET, OFFSET + LENGTH, output, OFFSET, OFFSET + LENGTH));
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int color = image.getRGB(x, y);
                int row = SIZE - y - 1;
                assertEquals(color, data.getInt(pixels + (row * SIZE + x) * 4));
                assertEquals((color >>> 24) == 0, (output[mask + row * 4 + x / 8] & (0x80 >>> (x % 8))) != 0);
            }
        }
        byte[] isolated = source.clone();
        install(isolated);
        assertTrue(Arrays.equals(source, 0, pixels, isolated, 0, pixels));
        assertTrue(Arrays.equals(source, OFFSET + LENGTH, source.length, isolated, OFFSET + LENGTH, isolated.length));
        assertTrue(Arrays.equals(output, OFFSET, OFFSET + LENGTH, isolated, OFFSET, OFFSET + LENGTH));
    }

    @Test void unexpectedResourcesAndTruncatedIconsAreRejectedBeforeWriting() throws IOException {
        for (int pos : new int[]{0x46b610, 0x46b614, 0x46b8d0, 0x46b8d4, OFFSET, OFFSET + 53, 0x472528}) {
            byte[] copy = input();
            copy[pos] ^= 0x11;
            byte[] before = copy.clone();
            assertThrows(IllegalStateException.class, () -> install(copy));
            assertArrayEquals(before, copy);
        }
        assertThrows(IllegalStateException.class, () -> install(new byte[8]));
        var ico = Files.readAllBytes(Path.of("src/main/resources/icon.ico"));
        assertThrows(IOException.class, () -> read32(Arrays.copyOf(ico, 5)));
        assertThrows(IOException.class, () -> read32(Arrays.copyOf(ico, 60)));
        assertThrows(IOException.class, () -> read32(Arrays.copyOf(ico, 240)));
    }
}
