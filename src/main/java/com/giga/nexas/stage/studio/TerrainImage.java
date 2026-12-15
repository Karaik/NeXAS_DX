package com.giga.nexas.stage.studio;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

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
        var source = decode(bytes, sample);
        int px = 16 / sample, width = map.cols() * px, height = map.rows() * px;
        int[] pixels = new int[width * height];
        int[] texture = source.getRGB(0, 0, source.getWidth(), source.getHeight(), null, 0, source.getWidth());
        for (int i = 0; i < map.tiles().length; i++) {
            int u = map.textureX()[i] / sample;
            int v = map.textureY()[i] / sample;
            if (u < 0 || v < 0 || u + px > source.getWidth() || v + px > source.getHeight()) continue;
            int start = (i / map.cols()) * px * width + (i % map.cols()) * px;
            for (int y = 0; y < px; y++) {
                System.arraycopy(texture, (v + y) * source.getWidth() + u, pixels, start + y * width, px);
            }
        }
        var result = new WritableImage(width, height);
        result.getPixelWriter().setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return result;
    }

    private static BufferedImage decode(byte[] data, int sample) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var codecs = ImageIO.getImageReaders(stream);
            if (!codecs.hasNext()) throw new IOException("Could not decode the map texture.");
            var decoder = codecs.next();
            try {
                decoder.setInput(stream);
                var parameters = decoder.getDefaultReadParam();
                parameters.setSourceSubsampling(sample, sample, 0, 0);
                return decoder.read(0, parameters);
            } finally {
                decoder.dispose();
            }
        }
    }
}
