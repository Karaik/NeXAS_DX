package com.giga.nexas.stage.compiler.camera;

import com.giga.nexas.stage.compiler.HellStage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 追加地狱的敌阵介绍。工程中心是布阵原点，可能在六台敌机围成的空地上。
 * DX 的 Scroll 使用 800×600 画面的左上角，Zoom 围绕画面中心按百分比缩放。
 * 此处只计算已部署的敌机。后备尚未出现，玩家有自己独立的出场镜头。
 */
public final class FormationCamera {
    public static final int HALF_WIDTH = 400;
    public static final int HALF_HEIGHT = 300;
    private static final int MIN_PERCENT = 75;
    private static final int MAX_PERCENT = 165;
    private static final int SIDE = 96;
    private static final int ABOVE = 116;
    private static final int BELOW = 52;

    private FormationCamera() {}

    public record Shot(int left, int top, int percent) {
        public int endPercent() { return Math.max(MIN_PERCENT, percent - 5); }
        public int centerX() { return left + HALF_WIDTH; }
        public int centerY() { return top + HALF_HEIGHT; }
    }

    /** VM time is in hundredths of a second. Keep a single shot for a full second. */
    public static int hold(int count) {
        return Math.max(40, 100 / count);
    }

    private record Point(int x, int y) {}

    public static List<Shot> plan(HellStage stage) {
        var points = new ArrayList<Point>();
        for (var enemy : stage.opening()) {
            points.add(new Point(Math.addExact(stage.centerX(), enemy.x()),
                    Math.addExact(stage.centerY(), enemy.y())));
        }
        if (points.isEmpty()) throw new IllegalArgumentException("Expected a visible opening formation");
        var shots = new ArrayList<Shot>();
        frame(points, shots);
        return List.copyOf(shots);
    }

    private static void frame(List<Point> points, List<Shot> shots) {
        long left = points.stream().mapToInt(Point::x).min().orElseThrow() - (long) SIDE;
        long right = points.stream().mapToInt(Point::x).max().orElseThrow() + (long) SIDE;
        // 机体坐标在脚下。上方为头部、机翼和浮空留出更多空间。
        long top = points.stream().mapToInt(Point::y).min().orElseThrow() - (long) ABOVE;
        long bottom = points.stream().mapToInt(Point::y).max().orElseThrow() + (long) BELOW;
        long fitX = 200L * HALF_WIDTH / (right - left);
        long fitY = 200L * HALF_HEIGHT / (bottom - top);
        int percent = (int) Math.min(MAX_PERCENT, Math.min(fitX, fitY));
        if (percent >= MIN_PERCENT) {
            shots.add(new Shot((int) ((left + right) / 2) - HALF_WIDTH,
                    (int) ((top + bottom) / 2) - HALF_HEIGHT, percent));
            return;
        }

        // 例如第 136 关的六个起点跨越 2700×3100。硬塞进同一帧会只剩几个点。
        // 沿更拥挤的轴在最大空隙分镜，最多八台，且每次至少移出一台。
        boolean horizontal = fitX < fitY;
        var axis = horizontal ? Comparator.comparingInt(Point::x) : Comparator.comparingInt(Point::y);
        points.sort(axis);
        int cut = 1, widest = 0;
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            int gap = horizontal ? b.x() - a.x() : b.y() - a.y();
            if (gap > widest) {
                widest = gap;
                cut = i;
            }
        }
        frame(points.subList(0, cut), shots);
        frame(points.subList(cut, points.size()), shots);
    }
}
