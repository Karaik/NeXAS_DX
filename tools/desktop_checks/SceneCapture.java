package com.giga.nexas.stage.studio;

import javafx.scene.Parent;
import javafx.scene.image.PixelFormat;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

final class SceneCapture {
    private SceneCapture() {}

    static void save(Parent root, Path output, String name) throws Exception {
        if (output == null) return;
        root.applyCss();
        root.layout();
        var image = root.snapshot(null, null);
        int width = (int) image.getWidth(), height = (int) image.getHeight();
        var pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var buffer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        buffer.setRGB(0, 0, width, height, pixels, 0, width);
        if (!ImageIO.write(buffer, "png", output.resolve(name + ".png").toFile())) throw new AssertionError(name);
    }
}
