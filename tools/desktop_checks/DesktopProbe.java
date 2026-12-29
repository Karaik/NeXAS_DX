package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.stage.project.StageProject;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.PixelFormat;
import javafx.stage.Stage;

import javax.imageio.ImageIO;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

/** Black-box workload for the packaged app. Never store preferences in a developer's registry. */
public final class DesktopProbe {
    public static final class Ephemeral implements PreferencesFactory {
        private final Preferences node = new MemoryNode(null, "");
        @Override public Preferences systemRoot() { return node; }
        @Override public Preferences userRoot() { return node; }
    }

    private static final class MemoryNode extends AbstractPreferences {
        private final Map<String, String> values = new HashMap<>();
        MemoryNode(AbstractPreferences parent, String name) { super(parent, name); }
        protected void putSpi(String key, String value) { values.put(key, value); }
        protected String getSpi(String key) { return values.get(key); }
        protected void removeSpi(String key) { values.remove(key); }
        protected void removeNodeSpi() { values.clear(); }
        protected String[] keysSpi() { return values.keySet().toArray(String[]::new); }
        protected String[] childrenNamesSpi() { return new String[0]; }
        protected AbstractPreferences childSpi(String name) { return new MemoryNode(this, name); }
        protected void syncSpi() {}
        protected void flushSpi() {}
    }

    private static Path screenshots;
    private static long launch;
    private static void metric(String name, double value) {
        System.out.printf(Locale.ROOT, "METRIC %s %.3f%n", name, value);
    }
    private static void elapsed(String name, long from) {
        metric(name, (System.nanoTime() - from) / 1e6);
    }
    private static void liveHeap(String name) {
        System.gc();
        var rt = Runtime.getRuntime();
        metric(name, (rt.totalMemory() - rt.freeMemory()) / 1048576d);
    }
    private static void layout(Parent root) {
        root.applyCss();
        root.layout();
    }
    private static void capture(Parent root, String file) throws Exception {
        if (screenshots == null) return;
        layout(root);
        var shot = root.snapshot(null, null);
        int width = (int) shot.getWidth(), height = (int) shot.getHeight();
        var pixels = new int[width * height];
        shot.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        output.setRGB(0, 0, width, height, pixels, 0, width);
        if (!ImageIO.write(output, "png", screenshots.resolve(file + ".png").toFile())) throw new AssertionError(file);
    }

    private interface Step { void run() throws Exception; }
    private static void tryRun(Step action) {
        try {
            action.run();
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.exit(2);
        }
    }

    // One pulse is needed to submit the scene. The next starts after that layout.
    private static void firstFrame(Stage window, Step action) {
        window.show();
        new AnimationTimer() {
            int pulses;
            @Override public void handle(long now) {
                if (++pulses == 2) {
                    stop();
                    metric("process_to_second_pulse_ms", System.currentTimeMillis() - launch);
                    Platform.runLater(() -> tryRun(action));
                }
            }
        }.start();
    }

    private static void converter(Stage window, SfwMode mode, Path directory) throws Exception {
        var loader = new FXMLLoader(DesktopProbe.class.getResource("/fxml/MainView.fxml"));
        loader.setControllerFactory(type -> new MainViewController(mode));
        var scene = new Scene(loader.load(), 1000, 720);
        MainViewController controller = loader.getController();
        controller.configureWindow(window);
        window.setScene(scene);
        var root = scene.getRoot();
        firstFrame(window, () -> {
            capture(root, "workspace");
            liveHeap("ready_heap_mib");
            var scanner = new DirectoryScanner();
            long start = System.nanoTime();
            for (int i = 0; i < 80; i++) {
                if (scanner.scan(directory, EngineType.BSDX).isEmpty()) throw new AssertionError("Empty scan");
            }
            elapsed("scan_80_ms", start);
            start = System.nanoTime();
            for (int i = 0; i < 12; i++) {
                controller.getHellEditorModeButton().fire();
                layout(root);
                if (!controller.getHellScriptEditorPane().isVisible()) throw new AssertionError("Hell Script hidden");
                controller.getWorkspaceModeButton().fire();
                layout(root);
                if (!controller.getWorkspacePane().isVisible()) throw new AssertionError("Workspace hidden");
            }
            elapsed("switch_24_ms", start);
            controller.getHellEditorModeButton().fire();
            capture(root, "hell-script");
            controller.getThemeToggle().fire();
            capture(root, "hell-dark");
            controller.getSfwToggle().fire();
            capture(root, "hell-sfw");
            liveHeap("end_heap_mib");
            finish(window);
        });
    }

    private static void studio(Stage window, SfwMode mode, Path game) throws Exception {
        var view = new StudioView(window, StageProject.example(), mode);
        var scene = new Scene(view, 1480, 920);
        scene.getStylesheets().add(StageStudioApplication.stylesheet());
        window.setScene(scene);
        firstFrame(window, () -> {
            capture(view, "studio-start");
            liveHeap("ready_heap_mib");
            long start = System.nanoTime();
            view.attach(game);
            var canvas = StudioView.class.getDeclaredField("canvas");
            var floor = DeploymentCanvas.class.getDeclaredField("floor");
            canvas.setAccessible(true);
            floor.setAccessible(true);
            new AnimationTimer() {
                boolean connected;
                @Override public void handle(long now) {
                    tryRun(() -> {
                        if (System.nanoTime() - start > 60_000_000_000L) throw new AssertionError("No map");
                        if (!connected && !view.busy()) {
                            if (view.library() == null) throw new AssertionError("Game not loaded");
                            elapsed("connect_ms", start);
                            connected = true;
                        }
                        if (connected && floor.get(canvas.get(view)) != null) {
                            stop();
                            layout(view);
                            elapsed("connect_with_floor_ms", start);
                            Platform.runLater(() -> tryRun(() -> exercise(window, view)));
                        }
                    });
                }
            }.start();
        });
    }

    private static void exercise(Stage window, StudioView view) throws Exception {
        capture(view, "studio");
        var data = view.library();
        long start = System.nanoTime();
        long count = 0;
        for (var stage : view.project().stages()) {
            var terrain = data.terrain(data.map(stage.mapId()));
            count += terrain.tiles().length;
            if (!terrain.contains(stage.centerX(), stage.centerY())) throw new AssertionError(stage.slot());
        }
        elapsed("terrain_50_ms", start);
        metric("tiles", count);
        liveHeap("terrain_heap_mib");
        view.pickUnit(0);
        layout(view);
        start = System.nanoTime();
        for (int i = 0; i < 40; i++) {
            int next = 30 + i;
            view.field(edit -> edit.level = next);
            layout(view);
            if (view.stage().level() != next) throw new AssertionError("Edit lost");
        }
        elapsed("edit_40_ms", start);
        var script = new ScriptEditor(view);
        var scene = new Scene(script, 1140, 805);
        scene.getStylesheets().add(StageStudioApplication.stylesheet());
        layout(script);
        capture(script, "high-level");
        var low = button(script, "Low-level");
        var high = button(script, "High-level");
        start = System.nanoTime();
        for (int i = 0; i < 12; i++) {
            low.fire();
            layout(script);
            high.fire();
            layout(script);
        }
        elapsed("dialect_24_ms", start);
        low.fire();
        capture(script, "low-level");
        ((ToggleButton) view.lookup("#theme-toggle")).fire();
        capture(view, "studio-dark");
        ((ToggleButton) view.lookup("#sfw-toggle")).fire();
        layout(view);
        if (!view.sfw()) throw new AssertionError("SFW disabled");
        capture(view, "studio-sfw");
        liveHeap("end_heap_mib");
        view.close();
        finish(window);
    }

    private static Button button(Parent root, String name) {
        return root.lookupAll(".button").stream().filter(n -> n instanceof Button b && name.equals(b.getText()))
                .map(Button.class::cast).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    private static void finish(Stage window) {
        window.hide();
        System.out.println("PROBE_OK");
        Platform.exit();
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.ENGLISH);
        ImageIO.setUseCache(false);
        launch = Long.parseLong(args[2]);
        if (args.length > 3) screenshots = Path.of(args[3]);
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> { error.printStackTrace(); System.exit(3); });
        Platform.startup(() -> tryRun(() -> {
            var stage = new Stage();
            var mode = new SfwMode(List.of());
            if ("studio".equals(args[0])) studio(stage, mode, Path.of(args[1]));
            else converter(stage, mode, Path.of(args[1]));
        }));
    }
}
