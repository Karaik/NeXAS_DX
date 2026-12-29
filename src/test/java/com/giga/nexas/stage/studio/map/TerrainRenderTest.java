package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;

import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TerrainRenderTest {
    private static final Path GAME = Path.of("target/bhe-user-playable/game");

    @Test void visualPreviewMatchesTheOriginalRasterAndClearsInvalidTiles() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var game = GameLibrary.open(GAME);
        for (int id : new int[]{4, 373, 452}) {
            var arena = game.map(id);
            var map = game.terrain(arena);
            var bytes = game.background(map);
            assertNotNull(bytes);
            // Keep the live cache untouched. One invalid tile on the second row exercises buffer reuse.
            var x = map.textureX().clone();
            x[map.cols()] = Integer.MAX_VALUE;
            var testMap = new GameLibrary.Terrain(map.cols(), map.rows(), map.left(), map.top(), map.right(),
                    map.bottom(), map.tiles(), map.image(), x, map.textureY());
            var actual = TerrainImage.render(game, arena, testMap);
            int sample = 2;
            while (Math.max(map.width(), map.height()) / sample > 2100 && sample < 16) sample *= 2;
            int edge = 16 / sample, width = map.cols() * edge, height = map.rows() * edge;
            assertEquals(width, actual.getWidth());
            assertEquals(height, actual.getHeight());
            var expected = new WritableImage(width, height);
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var decoder = ImageIO.getImageReaders(stream).next();
                try {
                    decoder.setInput(stream);
                    var parameters = decoder.getDefaultReadParam();
                    parameters.setSourceSubsampling(sample, sample, 0, 0);
                    var atlas = decoder.read(0, parameters);
                    var pixel = new int[edge * edge];
                    for (int i = 0; i < x.length; i++) {
                        int u = x[i] / sample, v = map.textureY()[i] / sample;
                        if (u < 0 || v < 0 || u + edge > atlas.getWidth() || v + edge > atlas.getHeight()) continue;
                        atlas.getRGB(u, v, edge, edge, pixel, 0, edge);
                        expected.getPixelWriter().setPixels(i % map.cols() * edge, i / map.cols() * edge,
                                edge, edge, PixelFormat.getIntArgbInstance(), pixel, 0, edge);
                    }
                } finally {
                    decoder.dispose();
                }
            }
            int[] a = new int[width], b = new int[width];
            for (int y = 0; y < height; y++) {
                expected.getPixelReader().getPixels(0, y, width, 1, PixelFormat.getIntArgbInstance(), a, 0, width);
                actual.getPixelReader().getPixels(0, y, width, 1, PixelFormat.getIntArgbInstance(), b, 0, width);
                assertArrayEquals(a, b, "Map " + id + " at y=" + y);
            }
        }
    }

    @Test void cancelledRenderingLeavesTheFlagSet() throws IOException {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var game = GameLibrary.open(GAME);
        var map = game.map(373);
        var terrain = game.terrain(map);
        try {
            Thread.currentThread().interrupt();
            assertThrows(InterruptedIOException.class, () -> TerrainImage.render(game, map, terrain));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
