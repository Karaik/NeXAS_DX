package com.giga.nexas.stage.studio.map;

/** 地图坐标与画布像素之间的等比变换。缩放时鼠标指向的世界坐标保持不变。 */
final class ViewTransform {
    double width, height;
    double x, y, scale = 1;

    double px(double world) { return (world - x) * scale + width / 2; }
    double py(double world) { return (world - y) * scale + height / 2; }
    double wx(double pixel) { return (pixel - width / 2) / scale + x; }
    double wy(double pixel) { return (pixel - height / 2) / scale + y; }

    void zoomAt(double mouseX, double mouseY, double factor) {
        double fixedX = wx(mouseX), fixedY = wy(mouseY);
        scale = Math.max(.025, Math.min(3, scale * factor));
        x += fixedX - wx(mouseX);
        y += fixedY - wy(mouseY);
    }

    void pan(double dx, double dy) {
        x -= dx / scale;
        y -= dy / scale;
    }

    void fit(double centerX, double centerY, double spanX, double spanY) {
        x = centerX;
        y = centerY;
        scale = Math.max(.025, Math.min(1.5, Math.min(width / spanX, height / spanY)));
    }
}
