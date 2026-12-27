package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.BinPseudoEditorController;
import com.giga.nexas.controller.FilePickerController;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static com.giga.nexas.stage.studio.SceneCapture.save;

/** Active-session baseline: browse all stock Hell scripts, enter one, then switch and search in both BIN views. */
public final class EditorProbe {
    private static Path shots;
    private static Stage window;
    private static MainViewController controller;
    private static long start;
    private static Path fixture;

    private static void metric(String name, double value) {
        System.out.printf(Locale.ROOT, "METRIC %s %.3f%n", name, value);
    }

    private static void elapsed(String name) { metric(name, (System.nanoTime() - start) / 1e6); }

    private static void prepare(Path target, Path game) throws Exception {
        var src = Path.of("src/main/resources/game/bsdx");
        if (!target.toAbsolutePath().normalize().startsWith(Path.of("target").toRealPath()) || Files.exists(target)) {
            throw new IllegalArgumentException("Expected a fresh folder under target");
        }
        Files.createDirectory(target);
        for (String file : List.of("bin/__GLOBAL.bin", "dat/HellConfig.dat", "grp/MekaGroup.grp", "grp/MapGroup.grp")) {
            Files.copy(src.resolve(file), target.resolve(Path.of(file).getFileName()));
        }
        try (var bins = Files.newDirectoryStream(src.resolve("bin"), "Hell*.bin")) {
            for (var bin : bins) Files.copy(bin, target.resolve(bin.getFileName()));
        }
        var preview = "T_mapNPC_L03_01.bmp";
        for (String pac : List.of("05ModBfe.pac", "Update2.pac", "Update.pac", "System.pac", "Bmp.pac")) {
            var archive = PacIndex.open(game.resolve(pac));
            if (archive.contains(preview)) {
                Files.write(target.resolve(preview), archive.read(preview));
                break;
            }
        }
        if (!Files.isRegularFile(target.resolve(preview))) throw new AssertionError("Missing real preview");
    }

    private static void layout(Parent root) { root.applyCss(); root.layout(); }

    private static void waitFor(BooleanSupplier ready, Runnable then) {
        if (System.nanoTime() - start > TimeUnit.SECONDS.toNanos(45)) throw new AssertionError("FX operation timed out");
        if (ready.getAsBoolean()) Platform.runLater(then);
        else Platform.runLater(() -> waitFor(ready, then));
    }

    private static void workspace() {
        var root = controller.getRoot();
        layout(root);
        elapsed("workspace_index_ms");
        try {
            save(root, shots, "workspace-loaded");
        } catch (Exception ex) { throw new RuntimeException(ex); }
        start = System.nanoTime();
        controller.getHellEditorModeButton().fire();
        waitFor(() -> controller.getHellStageTree().getRoot() != null
                && controller.getHellStageTree().getRoot().getChildren().size() == 100, () -> {
            var tree = controller.getHellStageTree();
            tree.getSelectionModel().select(tree.getRoot().getChildren().get(14));
            waitFor(() -> root.lookup("#pseudoArea") instanceof TextArea a && !a.getText().isBlank()
                    && "45".equals(controller.getHellStageMapField().getText()), EditorProbe::editor);
        });
    }

    private static void editor() {
        try {
            var root = controller.getRoot();
            layout(root);
            elapsed("hell_and_script_ms");
            save(root, shots, "hell-loaded");
            controller.getSfwToggle().fire();
            layout(root);
            save(root, shots, "hell-loaded-sfw");
            controller.getSfwToggle().fire();
            var bin = fixture.resolve("Hell100：ノイ.bin");
            start = System.nanoTime();
            var view = BinPseudoEditorController.createEmbeddedEditor(bin, "windows-31j", System.out::println);
            var panel = view.root();
            new Scene(panel, 1080, 780);
            layout(panel);
            elapsed("bin_open_ms");
            var editor = (TextArea) panel.lookup("#pseudoArea");
            String pseudo = editor.getText();
            if (pseudo.isBlank()) throw new AssertionError("Missing source");
            metric("pseudo_chars", pseudo.length());
            save(panel, shots, "bin-pseudo");
            var asm = (ButtonBase) panel.lookup("#asmModeButton");
            var high = (ButtonBase) panel.lookup("#pseudoModeButton");
            start = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                asm.fire();
                layout(panel);
                if (editor.getText().equals(pseudo) || editor.getText().isBlank()) throw new AssertionError("ASM not loaded");
                high.fire();
                layout(panel);
                if (!editor.getText().equals(pseudo)) throw new AssertionError("Pseudo view changed");
            }
            elapsed("bin_switch_20_ms");
            asm.fire();
            layout(panel);
            metric("asm_chars", editor.getLength());
            save(panel, shots, "bin-asm");
            var search = (TextField) panel.lookup("#searchField");
            var next = (ButtonBase) panel.lookup("#searchNextButton");
            var prev = (ButtonBase) panel.lookup("#searchPreviousButton");
            search.setText("0");
            start = System.nanoTime();
            for (int i = 0; i < 50; i++) {
                next.fire();
                prev.fire();
            }
            if (!editor.getSelectedText().equals("0")) throw new AssertionError("Search missed");
            elapsed("bin_search_100_ms");
            window.hide();
            System.out.println("PROBE_OK");
            Platform.exit();
        } catch (Exception ex) { throw new RuntimeException(ex); }
    }

    public static void main(String[] args) throws Exception {
        ImageIO.setUseCache(false);
        Locale.setDefault(Locale.ENGLISH);
        fixture = Path.of(args[1]);
        if ("prepare".equals(args[0])) {
            prepare(fixture, Path.of(args[2]));
            return;
        }
        if (args.length > 3) shots = Path.of(args[3]);
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> { error.printStackTrace(); System.exit(3); });
        Platform.startup(() -> {
            try {
                var loader = new FXMLLoader(EditorProbe.class.getResource("/fxml/MainView.fxml"));
                loader.setControllerFactory(type -> new MainViewController(new SfwMode(List.of())));
                var scene = new Scene(loader.load(), 1600, 980);
                controller = loader.getController();
                window = new Stage();
                controller.configureWindow(window);
                window.setScene(scene);
                window.show();
                Platform.runLater(() -> {
                    var state = controller.getWorkspaceState();
                    state.getEngineType().set(EngineType.BSDX);
                    start = System.nanoTime();
                    new FilePickerController(controller, state, new DirectoryScanner()).loadDirectory(fixture);
                    waitFor(() -> !state.getCategories().isEmpty(), EditorProbe::workspace);
                });
            } catch (Exception ex) { throw new RuntimeException(ex); }
        });
    }
}
