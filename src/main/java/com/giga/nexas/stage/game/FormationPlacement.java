package com.giga.nexas.stage.game;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Move the whole opening together. A nonzero terrain flag is a hint, not a collision verdict. */
public final class FormationPlacement {
    private FormationPlacement() {}
    public record Point(int x, int y) {}

    private static final class Recommended {
        private static final Map<Integer, Point> POINTS = load();

        private static Map<Integer, Point> load() {
            var result = new HashMap<Integer, Point>();
            try {
                for (var stage : StageProject.example().stages()) {
                    result.putIfAbsent(stage.mapId(), new Point(stage.centerX(), stage.centerY()));
                }
            } catch (IOException | IllegalArgumentException ignored) {
                // A custom installation without the example can still use the tile search.
            }
            return Map.copyOf(result);
        }
    }

    public static String warning(GameLibrary.Terrain t, HellStage stage) {
        var warnings = new ArrayList<String>();
        if (stage.centerX() <= 0 || stage.centerY() <= 0) warnings.add("Formation center must be positive");
        check(warnings, t, "Player", stage.centerX(), (long) stage.centerY() + 400);
        for (int i = 0; i < stage.opening().size(); i++) {
            var unit = stage.opening().get(i);
            check(warnings, t, "Enemy " + (i + 1), (long) stage.centerX() + unit.x(), (long) stage.centerY() + unit.y());
        }
        return warnings.isEmpty() ? "" : "Check tile flags · " + String.join(", ", warnings);
    }

    // Tile zero exists, but HellStageRules requires strictly positive world
    // coordinates. Validate before narrowing offsets from arbitrary projects.
    private static int flagAt(GameLibrary.Terrain t, long x, long y) {
        if (x <= 0 || y <= 0 || x >= t.width() || y >= t.height()) return -1;
        return t.contains((int) x, (int) y) ? t.flag((int) x, (int) y) : -1;
    }

    private static void check(List<String> warnings, GameLibrary.Terrain t, String label, long x, long y) {
        int flag = flagAt(t, x, y);
        if (flag < 0) warnings.add(label + " outside map");
        else if (flag != 0) warnings.add(label + " (" + flag + ")");
    }

    public static Point suggest(int map, GameLibrary.Terrain t, List<HellStage.Enemy> units) {
        int[] dx = new int[units.size() + 1], dy = new int[dx.length];
        dy[0] = 400;
        for (int i = 1; i < dx.length; i++) {
            dx[i] = units.get(i - 1).x();
            dy[i] = units.get(i - 1).y();
        }
        var hint = Recommended.POINTS.get(map);
        if (hint != null && cost(t, dx, dy, hint.x(), hint.y()) == 0) return hint;
        int left = Math.max(0, t.left()), right = Math.min(t.width(), t.right());
        int top = Math.max(0, t.top()), bottom = Math.min(t.height(), t.bottom());
        if (left >= right || top >= bottom) throw new IllegalArgumentException("The map has no usable area.");
        int cx = left + (right - left) / 2, cy = top + (bottom - top) / 2 - 200;
        if (cost(t, dx, dy, cx, cy) == 0) return new Point(cx, cy);
        int[] xs = candidates(Math.max(1, left), right, dx, cx);
        int[] ys = candidates(Math.max(1, top), bottom, dy, cy);
        Point best = null;
        int flags = Integer.MAX_VALUE;
        long distance = Long.MAX_VALUE;
        for (int y : ys) {
            for (int x : xs) {
                long vx = x - cx, vy = y - cy;
                long squared = vx * vx + vy * vy;
                if (flags == 0 && squared >= distance) continue;
                int value = cost(t, dx, dy, x, y);
                if (value == Integer.MAX_VALUE || value > flags || value == flags && squared >= distance) continue;
                best = new Point(x, y);
                flags = value;
                distance = squared;
            }
        }
        if (best == null) throw new IllegalArgumentException("The formation is too wide or tall for this map. Reduce the offsets.");
        return best;
    }

    private static int cost(GameLibrary.Terrain t, int[] dx, int[] dy, int x, int y) {
        if (x <= 0 || y <= 0) return Integer.MAX_VALUE;
        int cost = 0;
        for (int i = 0; i < dx.length; i++) {
            int flag = flagAt(t, (long) x + dx[i], (long) y + dy[i]);
            if (flag < 0) return Integer.MAX_VALUE;
            // Minimize flagged spawns first, then prefer keeping the player clear.
            if (flag != 0) cost += i == 0 ? 3 : 2;
        }
        return cost;
    }

    // A tile changes only at 16n - offset. Project the requested center into each
    // constant interval so even a narrow opening between offset enemies is found.
    private static int[] candidates(int low, int high, int[] offsets, int target) {
        // Intersect in 64 bits before allocating. A valid offset on the old
        // map may not fit at any center on a smaller map.
        long lower = Math.max(1L, (long) low - Arrays.stream(offsets).min().orElseThrow());
        long upper = (long) high - Arrays.stream(offsets).max().orElseThrow();
        if (lower >= upper) return new int[0];
        // The player offset is 0 for X and 400 for Y, so upper never exceeds high.
        int min = (int) lower, max = (int) upper;
        boolean[] edges = new boolean[16];
        for (int offset : offsets) edges[Math.floorMod(-(long) offset, 16)] = true;
        var positions = new int[max - min];
        int start = min, count = 0;
        for (int i = min + 1; i <= max; i++) {
            if (i != max && !edges[i & 15]) continue;
            positions[count++] = Math.max(start, Math.min(target, i - 1));
            start = i;
        }
        return Arrays.copyOf(positions, count);
    }
}
