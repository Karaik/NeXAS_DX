package com.giga.nexas.stage.studio.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ViewTransformTest {
    @Test
    void zoomKeepsThePointerAnchoredAndPanUsesPixels() {
        var camera = new ViewTransform();
        camera.width = 745;
        camera.height = 504;
        camera.fit(1744, 1900, 900, 785);
        double x = camera.wx(355), y = camera.wy(172);
        camera.zoomAt(355, 172, 2.45);
        assertEquals(x, camera.wx(355), 1e-8);
        assertEquals(y, camera.wy(172), 1e-8);
        double before = camera.px(1200);
        camera.pan(101, -75);
        assertEquals(before + 101, camera.px(1200), 1e-8);
    }
}
