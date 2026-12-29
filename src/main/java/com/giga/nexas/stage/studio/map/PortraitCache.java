package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;

import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** One cache per open workspace. A missing portrait is a cacheable result. */
public final class PortraitCache {
    private final Map<Integer, Image> poses = new HashMap<>();

    public void clear() {
        poses.clear();
    }

    public Image get(GameLibrary library, int id) {
        if (!poses.containsKey(id)) poses.put(id, load(library, id));
        return poses.get(id);
    }

    private static Image load(GameLibrary library, int id) {
        try {
            var frame = library.portraitFrame(id);
            if (frame != null) {
                var sheet = image(frame.png());
                if (sheet != null && sheet.getPixelReader() != null && frame.width() > 0 && frame.height() > 0
                        && frame.left() >= 0 && frame.top() >= 0
                        && frame.width() <= sheet.getWidth() - frame.left()
                        && frame.height() <= sheet.getHeight() - frame.top()) {
                    return new WritableImage(sheet.getPixelReader(), frame.left(), frame.top(), frame.width(), frame.height());
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Old releases may have only the loose, two-pose sheet.
        }
        try {
            return firstPose(image(library.portrait(id)));
        } catch (IOException | RuntimeException ignored) {
            return null;  // The slot number remains visible.
        }
    }

    // 没有可读的 C_ SPM 时兼容旧版横排双帧 PNG。
    private static Image firstPose(Image sheet) {
        if (sheet == null || sheet.getPixelReader() == null) return null;
        int width = (int) sheet.getWidth() / 2, height = (int) sheet.getHeight();
        var pixels = sheet.getPixelReader();
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((pixels.getArgb(x, y) >>> 24) < 8) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        return right < left ? null : new WritableImage(pixels, left, top, right - left + 1, bottom - top + 1);
    }

    private static Image image(byte[] bytes) {
        return bytes == null ? null : new Image(new ByteArrayInputStream(bytes));
    }
}
