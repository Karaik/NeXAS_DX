package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.stage.project.StageProject;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Exercise the minimum content size; do not resize any foreground window. */
public final class CompactLayout {
    private static Path out;
    private static int overflow;

    private static void check(Parent parent, String name) throws Exception {
        parent.applyCss();
        parent.layout();
        SceneCapture.save(parent, out, name);
        for (var n : parent.lookupAll("*")) {
            if (!(n instanceof ButtonBase button) || !n.isVisible() || n.getScene() == null) continue;
            var bounds = n.localToScene(n.getBoundsInLocal());
            if (bounds.getMinX() < -1 || bounds.getMaxX() > parent.getScene().getWidth() + 1) {
                System.out.println("Overflow " + name + " " + button.getText() + " " + bounds);
                overflow++;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var base = Path.of("target").toRealPath();
        out = Path.of(args[0]).toAbsolutePath().normalize();
        if (!out.getParent().toRealPath().startsWith(base) || Files.exists(out)) throw new IllegalArgumentException("Fresh target output required");
        Files.createDirectory(out);
        Locale.setDefault(Locale.ENGLISH);
        javax.imageio.ImageIO.setUseCache(false);
        var task = new java.util.concurrent.FutureTask<Void>(() -> {
            var studio = new StudioView(new Stage(), StageProject.example(), new SfwMode(List.of()));
            try {
                var scene = new Scene(studio, 1000, 620);
                scene.getStylesheets().add(StageStudioApplication.stylesheet());
                check(studio, "studio");
                ((ToggleButton) studio.lookup("#sfw-toggle")).fire();
                check(studio, "studio-sfw");
                var loader = new FXMLLoader(CompactLayout.class.getResource("/fxml/MainView.fxml"));
                Parent converter = loader.load();
                MainViewController main = loader.getController();
                new Scene(converter, 1000, 620);
                check(converter, "workspace");
                var fixture = Path.of(args[1]).toRealPath();
                if (!fixture.startsWith(base)) throw new IllegalArgumentException("Expected a target fixture");
                main.getWorkspaceState().getInputDirectory().set(fixture);
                main.getHellEditorModeButton().fire();
                var tree = main.getHellStageTree();
                tree.getSelectionModel().select(tree.getRoot().getChildren().get(14));
                check(converter, "hell");
                main.getHellEnemiesTab().fire();
                check(converter, "hell-enemies");
                main.getWorkspaceState().close();
                if (overflow != 0) throw new AssertionError(overflow + " controls extend outside the window");
            } finally {
                studio.close();
            }
            return null;
        });
        Platform.startup(task);
        try {
            task.get(40, java.util.concurrent.TimeUnit.SECONDS);
            System.out.println("LAYOUT_OK");
        } finally {
            Platform.exit();
        }
    }
}
