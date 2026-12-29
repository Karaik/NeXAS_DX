package com.giga.nexas.stage.studio.map;

import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.HellStage;

import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.function.IntFunction;

/** 始终使用开场的真实世界坐标。援军走引擎分配，不在图中虚构坐标。 */
public final class DeploymentCanvas extends Region {
    public interface Actions {
        String unitName(int id);
        void select(int index);
        void move(int index, int x, int y);
        void addAt(int x, int y);
        void status(String message);
    }
    private static final Color PLAYER = Color.web("#63e5d3");
    private static final Color ENEMY = Color.web("#ff8969");
    private static final Color SELECTED = Color.web("#ffd177");
    private static final Color INK = Color.web("#101923");
    private static final Font MONO = Font.font("Consolas", FontWeight.BOLD, 13);
    private final Canvas surface = new Canvas();
    private final ViewTransform view = new ViewTransform();
    private final Actions actions;
    private final IntFunction<Image> portrait;
    private GameLibrary library;
    private HellStage stage;
    private GameLibrary.Terrain terrain;
    private Image floor;
    private boolean dark;
    private boolean grid = true, flags, needsFit = true, didDrag;
    private int selected = -1;
    private static final int EMPTY = -2, SELF = -1;
    private int drag = EMPTY;
    private double mouseX, mouseY, shiftX, shiftY;
    private int targetX, targetY;

    public DeploymentCanvas(Actions actions, IntFunction<Image> portrait) {
        this.actions = actions;
        this.portrait = portrait;
        setMinSize(245, 180);
        setPrefSize(810, 550);
        getChildren().add(surface);
        surface.setFocusTraversable(true);
        surface.setOnMousePressed(e -> {
            surface.requestFocus();
            mouseX = e.getX();
            mouseY = e.getY();
            didDrag = false;
            drag = e.getButton() == MouseButton.PRIMARY ? hit(mouseX, mouseY) : EMPTY;
            if (drag != EMPTY) {
                targetX = x(drag);
                targetY = y(drag);
                shiftX = targetX - view.wx(mouseX);
                shiftY = targetY - view.wy(mouseY);
                actions.select(drag);
            }
            surface.setCursor(Cursor.CLOSED_HAND);
        });
        surface.setOnMouseDragged(e -> {
            double x = e.getX(), y = e.getY();
            if (!didDrag && Math.hypot(x - mouseX, y - mouseY) < 3) return;
            didDrag = true;
            if (drag == EMPTY) view.pan(x - mouseX, y - mouseY);
            else {
                int step = e.isShiftDown() ? 16 : 1;
                targetX = step * (int) Math.round((view.wx(x) + shiftX) / step);
                targetY = step * (int) Math.round((view.wy(y) + shiftY) / step);
                coordinates(targetX, targetY);
            }
            mouseX = x;
            mouseY = y;
            paint();
        });
        surface.setOnMouseReleased(e -> {
            int index = drag;
            drag = EMPTY;
            if (index != EMPTY && didDrag) actions.move(index, targetX, targetY);
            surface.setCursor(Cursor.OPEN_HAND);
            paint();
        });
        surface.setOnMouseMoved(e -> {
            surface.setCursor(hit(e.getX(), e.getY()) == EMPTY ? Cursor.OPEN_HAND : Cursor.HAND);
            coordinates((int) Math.round(view.wx(e.getX())), (int) Math.round(view.wy(e.getY())));
        });
        surface.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && e.getButton() == MouseButton.PRIMARY && hit(e.getX(), e.getY()) == EMPTY) {
                actions.addAt((int) Math.round(view.wx(e.getX())), (int) Math.round(view.wy(e.getY())));
            }
        });
        surface.setOnScroll(e -> {
            view.zoomAt(e.getX(), e.getY(), Math.exp(Math.max(-.35, Math.min(.35, e.getDeltaY() * .004))));
            paint();
            e.consume();
        });
    }

    private void coordinates(int x, int y) {
        String flag = terrain == null ? "" : terrain.contains(x, y)
                ? "    /    Tile flag " + terrain.flag(x, y) : "    /    Out of bounds";
        actions.status("X  " + x + "     Y  " + y + flag);
    }

    public void show(HellStage row, GameLibrary game, int focus, boolean refit) {
        boolean reset = stage == null || row.mapId() != stage.mapId() || library != game;
        // Level, music, wave timing and script text have no effect on a formation's pixels.
        boolean changed = reset || selected != focus || row.centerX() != stage.centerX()
                || row.centerY() != stage.centerY() || !row.opening().equals(stage.opening());
        if (reset) {
            floor = null;
            terrain = null;
        }
        library = game;
        stage = row;
        selected = focus;
        if (refit) fit(false);
        else if (changed) paint();
    }

    public boolean hasArtwork() { return floor != null; }
    public double zoomLevel() { return view.scale; }
    public double centerX() { return view.x; }
    public double pixelX(double worldX) { return view.px(worldX); }
    public double pixelY(double worldY) { return view.py(worldY); }

    public void refreshNames() { paint(); }

    public void artwork(GameLibrary.Terrain map, Image image) {
        terrain = map;
        floor = image;
        paint();
    }

    public void toggleGrid() { grid = !grid; paint(); }
    public void toggleFlags() { flags = !flags; paint(); }
    public void zoom(double factor) { view.zoomAt(view.width / 2, view.height / 2, factor); paint(); }

    public void fit(boolean full) {
        if (view.width <= 1 || view.height <= 1 || stage == null) {
            needsFit = true;
            return;
        }
        needsFit = false;
        if (full && terrain != null) {
            view.fit(terrain.width() / 2.0, terrain.height() / 2.0, terrain.width() * 1.04, terrain.height() * 1.04);
        } else {
            int left = 0, right = 0, top = 0, bottom = 400;
            for (var unit : stage.opening()) {
                left = Math.min(left, unit.x());
                right = Math.max(right, unit.x());
                top = Math.min(top, unit.y());
                bottom = Math.max(bottom, unit.y());
            }
            view.fit(stage.centerX() + (left + right) * .5, stage.centerY() + (top + bottom) * .5,
                    Math.max(760, right - left + 350), Math.max(770, bottom - top + 350));
        }
        paint();
    }

    @Override protected void layoutChildren() {
        if (!needsFit && view.width == getWidth() && view.height == getHeight()) return;
        view.width = getWidth();
        view.height = getHeight();
        surface.setWidth(getWidth());
        surface.setHeight(getHeight());
        if (needsFit) fit(false);
        else paint();
    }

    private int x(int i) { return stage.centerX() + (i == SELF ? 0 : stage.opening().get(i).x()); }
    private int y(int i) { return stage.centerY() + (i == SELF ? 400 : stage.opening().get(i).y()); }

    private int hit(double x, double y) {
        if (stage == null) return EMPTY;
        double nearest = 31;
        int found = EMPTY;
        for (int i = SELF; i < stage.opening().size(); i++) {
            double distance = Math.hypot(x - view.px(x(i)), y - view.py(y(i)));
            if (distance < nearest) {
                nearest = distance;
                found = i;
            }
        }
        return found;
    }

    public void setDark(boolean dark) {
        this.dark = dark;
        paint();
    }

    private void paint() {
        if (stage == null || view.width <= 0 || view.height <= 0) return;
        var g = surface.getGraphicsContext2D();
        g.setFill(Color.web(dark ? "#101c29" : "#f2f6fa"));
        g.fillRect(0, 0, view.width, view.height);
        if (terrain != null) terrain(g);
        if (grid) grid(g);
        double cx = view.px(stage.centerX()), cy = view.py(stage.centerY());
        g.setLineWidth(1);
        g.setStroke(Color.web(dark || floor != null ? "#f5fbff" : "#375776", .72));
        g.strokeLine(cx - 10, cy, cx + 10, cy);
        g.strokeLine(cx, cy - 10, cx, cy + 10);
        for (int i = SELF; i < stage.opening().size(); i++) {
            if (i != selected && i != drag) marker(g, i);
        }
        if (selected >= SELF && selected != drag) marker(g, selected);
        if (drag != EMPTY) marker(g, drag);
        scaleRuler(g);
    }

    private void terrain(GraphicsContext g) {
        if (floor != null) {
            g.setImageSmoothing(true);
            g.drawImage(floor, view.px(0), view.py(0), terrain.width() * view.scale, terrain.height() * view.scale);
            g.setFill(Color.web("#081321", dark ? .28 : .09));
            g.fillRect(0, 0, view.width, view.height);
        }
        if (flags) {
            double cell = 16 * view.scale;
            g.setFill(Color.web("#f59b53", .34));
            int left = Math.max(0, (int) Math.floor(view.wx(0) / 16));
            int top = Math.max(0, (int) Math.floor(view.wy(0) / 16));
            int right = Math.min(terrain.cols(), (int) Math.ceil(view.wx(view.width) / 16));
            int bottom = Math.min(terrain.rows(), (int) Math.ceil(view.wy(view.height) / 16));
            for (int y = top; y < bottom; y++) {
                for (int x = left; x < right; x++) {
                    if (terrain.tiles()[y * terrain.cols() + x] != 0) {
                        g.fillRect(view.px(16 * x), view.py(16 * y), cell, cell);
                    }
                }
            }
        }
        g.setStroke(Color.web("#e1be86", .8));
        g.setLineWidth(1.7);
        g.strokeRect(view.px(terrain.left()), view.py(terrain.top()),
                view.scale * (terrain.right() - terrain.left()), view.scale * (terrain.bottom() - terrain.top()));
    }

    private void grid(GraphicsContext g) {
        int step = view.scale < .19 ? 400 : view.scale < .45 ? 200 : 100;
        g.setStroke(dark || floor != null ? Color.web("#b6dafe", .16) : Color.web("#4c718d", .18));
        g.setLineWidth(1);
        for (int x = (int) Math.floor(view.wx(0) / step); x * (double) step < view.wx(view.width); x++) {
            double a = Math.rint(view.px((double) x * step)) + .5;
            g.strokeLine(a, 0, a, view.height);
        }
        for (int y = (int) Math.floor(view.wy(0) / step); y * (double) step < view.wy(view.height); y++) {
            double a = Math.rint(view.py((double) y * step)) + .5;
            g.strokeLine(0, a, view.width, a);
        }
    }

    private void marker(GraphicsContext g, int index) {
        int wx = index == drag ? targetX : x(index), wy = index == drag ? targetY : y(index);
        double x = view.px(wx), y = view.py(wy);
        boolean self = index == SELF;
        boolean focus = index == selected || index == drag;
        // At low zoom, use the same numbers as the roster rather than overlapping names.
        boolean compact = view.scale < .48;
        boolean small = view.scale < .26;
        double r = small ? 10 : compact ? (focus ? 21 : 18) : (focus ? 28 : 23);
        int verticalNeighbor = 0;
        if (!self) {
            for (int j = 0; j < stage.opening().size(); j++) {
                if (j == index) continue;
                double dx = view.px(j == drag ? targetX : x(j)) - x;
                double dy = view.py(j == drag ? targetY : y(j)) - y;
                r = Math.min(r, Math.max(9, Math.hypot(dx, dy) * .38));
                if (Math.abs(dx) < 30 && Math.abs(dy) < 130) verticalNeighbor += dy > 0 ? 1 : -1;
            }
        }
        Color accent = self ? PLAYER : focus ? SELECTED : ENEMY;
        if (terrain != null && !terrain.contains(wx, wy)) accent = Color.RED;
        g.setFill(Color.web("#000000", .38));
        g.fillOval(x - r - 3, y - r, r * 2 + 6, r * 2 + 6);
        g.setFill(INK);
        g.fillOval(x - r, y - r, r * 2, r * 2);
        int id = self ? -1 : stage.opening().get(index).mekaId();
        Image avatar = self ? null : portrait.apply(id);
        if (!small && avatar != null) {
            g.save();
            g.beginPath();
            g.arc(x, y, r - 1, r - 1, 0, 360);
            g.closePath();
            g.clip();
            double q = r * 1.65 / Math.max(avatar.getWidth(), avatar.getHeight());
            g.drawImage(avatar, x - q * avatar.getWidth() / 2, y - q * avatar.getHeight() / 2,
                    q * avatar.getWidth(), q * avatar.getHeight());
            g.restore();
        }
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.setFill(accent);
        g.setFont(Font.font("Consolas", FontWeight.BOLD, small ? 12 : 17));
        if (small || avatar == null) g.fillText(self ? "P" : "" + (index + 1), x, y);
        g.setStroke(accent);
        g.setLineWidth(focus ? 3 : 2);
        g.strokeOval(x - r, y - r, r * 2, r * 2);
        if (focus) {
            g.setLineWidth(1);
            g.strokeOval(x - r - 5, y - r - 5, r * 2 + 10, r * 2 + 10);
        }
        if (small && !focus) return;
        double side = self ? -1 : 1;
        g.fillPolygon(new double[]{x - 5, x + 5, x},
                new double[]{y + side * (r + 4), y + side * (r + 4), y + side * (r + 12)}, 3);
        String label = self ? "Player spawn" : "%02d   %s".formatted(index + 1, actions.unitName(id));
        double w = self ? 104 : Math.min(146, 44 + actions.unitName(id).length() * 7.3);
        if (compact) {
            label = self ? "Player" : "%02d".formatted(index + 1);
            w = self ? 62 : 34;
        }
        // Keep names outside tight pairs. Centerline units in diamond formations
        // use opposite edges, leaving both silhouettes and their exact centers visible.
        double labelX = x;
        double top;
        if (self) {
            top = y + r + 8;
        } else if (wx == stage.centerX()) {
            top = verticalNeighbor < 0 ? y + r + 16 : y - r - 34;
        } else {
            double sign = Math.signum(wx - stage.centerX());
            labelX += sign * (r + 10 + w / 2);
            top = y - 12;
            g.setLineWidth(1);
            g.setStroke(accent);
            g.strokeLine(x + sign * (r + 3), y, x + sign * (r + 10), y);
        }
        top = Math.max(2, Math.min(view.height - 26, top));
        if (x + r < 0 || x - r > view.width || y + r < 0 || y - r > view.height) return;
        labelX = Math.max(w / 2 + 2, Math.min(view.width - w / 2 - 2, labelX));
        g.setFill(Color.web("#0d1620", .94));
        g.fillRoundRect(labelX - w / 2, top, w, 24, 7, 7);
        g.setFill(accent);
        g.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        g.fillText(label, labelX, top + 12, w - 9);
    }

    private void scaleRuler(GraphicsContext g) {
        int units = view.scale > .85 ? 50 : view.scale > .38 ? 100 : view.scale > .13 ? 250 : 500;
        double width = units * view.scale;
        g.setTextAlign(TextAlignment.LEFT);
        g.setFont(MONO);
        g.setTextBaseline(VPos.CENTER);
        g.setFill(Color.web("#101923", .92));
        g.fillRoundRect(14, view.height - 41, width + 60, 28, 8, 8);
        g.setFill(Color.web("#cfdee8"));
        g.fillText(String.valueOf(units), 24, view.height - 27);
        g.fillRect(53, view.height - 28, width, 2);
        g.fillRect(53, view.height - 32, 1, 9);
        g.fillRect(52 + width, view.height - 32, 1, 9);
    }
}
