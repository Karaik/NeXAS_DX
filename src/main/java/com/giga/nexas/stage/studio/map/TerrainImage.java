package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Arrays;

/** 从 MAP 的逐格贴图坐标重绘地面。无需把几千像素的整张原图常驻在 JavaFX 纹理中。 */
final class TerrainImage {
    private TerrainImage() {}

    static Image render(GameLibrary game, GameLibrary.Arena arena, GameLibrary.Terrain map) throws IOException {
        var bytes = game.background(map);
        if (bytes == null) {
            byte[] tiny = game.preview(arena);
            return tiny == null ? null : new Image(new ByteArrayInputStream(tiny));
        }
        int sample = 2;
        while (Math.max(map.width(), map.height()) / sample > 2100 && sample < 16) sample *= 2;
        cancelled();
        var source = decode(bytes, sample);
        cancelled();
        int px = 16 / sample, width = map.cols() * px, height = map.rows() * px;
        var result = new WritableImage(width, height);
        var writer = result.getPixelWriter();
        int stride = source.getWidth();
        int[] texture = source.getRGB(0, 0, stride, source.getHeight(), null, 0, stride);
        // Upload one tile row at a time instead of retaining a second full-sized raster.
        int[] band = new int[width * px];
        for (int row = 0; row < map.rows(); row++) {
            cancelled();
            Arrays.fill(band, 0);
            for (int column = 0; column < map.cols(); column++) {
                int i = row * map.cols() + column;
                int u = map.textureX()[i] / sample;
                int v = map.textureY()[i] / sample;
                if (u < 0 || v < 0 || u + px > stride || v + px > source.getHeight()) continue;
                for (int y = 0; y < px; y++) {
                    System.arraycopy(texture, (v + y) * stride + u, band, y * width + column * px, px);
                }
            }
            writer.setPixels(0, row * px, width, px, PixelFormat.getIntArgbInstance(), band, 0, width);
        }
        return result;
    }

    private static void cancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Map loading cancelled.");
    }

    private static BufferedImage decode(byte[] data, int sample) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var codecs = ImageIO.getImageReaders(stream);
            if (!codecs.hasNext()) throw new IOException("Could not decode the map texture.");
            var decoder = codecs.next();
            try {
                decoder.setInput(stream, true, true);
                var parameters = decoder.getDefaultReadParam();
                parameters.setSourceSubsampling(sample, sample, 0, 0);
                return decoder.read(0, parameters);
            } finally {
                decoder.dispose();
            }
        }
    }
}
