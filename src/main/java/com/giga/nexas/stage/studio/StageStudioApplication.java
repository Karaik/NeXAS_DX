package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.stage.project.StageProject;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 独立的原生关卡编辑器，也可以从转换器启动。 */
public final class StageStudioApplication extends Application {
    public static String stylesheet() {
        return StageStudioApplication.class.getResource("/stage/studio.css").toExternalForm();
    }

    @Override public void init() {
        // Standalone JavaFX controls (including the standard edit menu) use the JVM locale.
        Locale.setDefault(Locale.ENGLISH);
    }

    @Override public void start(Stage window) throws Exception {
        var args = getParameters().getNamed();
        open(window, args.get("game") == null ? null : Path.of(args.get("game")), new SfwMode(getParameters().getRaw()));
    }

    public static void open(Stage window, Path game) throws IOException {
        open(window, game, new SfwMode(List.of()));
    }

    public static void open(Stage window, Path game, SfwMode mode) throws IOException {
        var view = new StudioView(window, StageProject.example(), mode);
        var screen = Screen.getPrimary().getVisualBounds();
        var scene = new Scene(view, Math.min(1480, screen.getWidth() * .94), Math.min(920, screen.getHeight() * .92));
        scene.getStylesheets().add(stylesheet());
        window.setMinHeight(620);
        window.setMinWidth(1000);
        window.setOnCloseRequest(event -> { if (!view.requestClose()) event.consume(); });
        window.setOnHidden(event -> view.close());
        window.setScene(scene);
        window.show();
        if (game != null) view.attach(game);
        else {
            var locations = new ArrayList<Path>();
            String launcher = System.getProperty("jpackage.app-path");
            if (launcher != null) {
                var folder = Path.of(launcher).toAbsolutePath().getParent();
                locations.add(folder.resolveSibling("bhe-user-playable/game"));
                locations.add(folder.resolveSibling("game"));
            }
            locations.add(Path.of("target/bhe-user-playable/game"));
            locations.add(Path.of("game"));
            locations.stream().filter(p -> Files.isRegularFile(p.resolve("05ModBfe.pac")))
                    .findFirst().ifPresent(view::attach);
        }
    }

    public static void main(String[] args) { launch(args); }
}
