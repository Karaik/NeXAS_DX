package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.MainViewMode;
import com.giga.nexas.controller.model.WorkspaceTreeNode;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Check the packaged converter in a real window. Only the fixture directory is supplied by the test. */
public final class ConverterWorkflow {
    private static MainViewController main;
    private static Stage window;
    private static Path directory;
    private static int checks;

    private static void verify(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
        checks++;
    }

    private static <T> T call(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (!call(condition::getAsBoolean)) {
            if (System.nanoTime() >= limit) throw new AssertionError("Window update timed out");
            Thread.sleep(35);
        }
    }

    private static void shot(Parent root, String file) throws Exception {
        SceneCapture.save(root, directory, file);
    }

    private static void key(Parent root, KeyCode code, boolean ctrl) {
        root.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, ctrl, false, false));
    }

    private static void show() throws Exception {
        var loader = new FXMLLoader(ConverterWorkflow.class.getResource("/fxml/MainView.fxml"));
        loader.setControllerFactory(type -> new MainViewController(new SfwMode(List.of())));
        var scene = new Scene(loader.load(), 1450, 906);
        main = loader.getController();
        window = new Stage();
        main.configureWindow(window);
        window.setScene(scene);
        window.show();
        main.getAlwaysOnTop().fire();
        verify(window.isAlwaysOnTop(), "Pin");
        main.getAlwaysOnTop().fire();
        verify(!window.isAlwaysOnTop(), "Unpin");
        shot(main.getRoot(), "converter-empty");
        for (var engine : EngineType.values()) {
            main.getEngineSelector().setValue(engine);
            verify(main.getWorkspaceState().getEngineType().get() == engine, "Engine " + engine);
        }
        main.getEngineSelector().setValue(EngineType.BSDX);
        main.getLockOutPutPath().fire();
        verify(main.getOutputField().isDisabled(), "Output lock");
        main.getLockOutPutPath().fire();
        verify(!main.getOutputField().isDisabled(), "Unlock");
    }

    private static void folders(Path input, Path output) {
        main.getInputField().setText(input.toString());
        main.getInputField().fireEvent(new ActionEvent());
        main.getOutputField().setText(output.toString());
        main.getOutputField().fireEvent(new ActionEvent());
    }

    private static void convert(Path input, Path output, boolean parse) throws Exception {
        call(() -> { folders(input, output); return null; });
        var state = main.getWorkspaceState();
        waitFor(() -> !state.isScanning() && state.getCategories().size() == 1);
        call(() -> {
            var root = main.getRoot();
            root.applyCss();
            root.layout();
            var list = (ListView<?>) root.lookup(parse ? ".binary-files" : ".json-files");
            var expected = parse ? "Kou.waz" : "Kou.waz.json";
            for (int i = 0; i < list.getItems().size(); i++) {
                if (((Path) list.getItems().get(i)).getFileName().toString().equals(expected)) {
                    list.getSelectionModel().select(i);
                }
            }
            var run = (Button) root.lookup(".branch-selected");
            verify(!run.isDisabled() && run.getText().equals(parse ? "Parse selected" : "Generate selected"), expected);
            run.fire();
            verify(state.isBusy(), "Missing conversion worker");
            return null;
        });
        waitFor(() -> !state.isBusy());
        call(() -> {
            verify(main.getProgressLabel().getText().equals("1 converted"), main.getLogArea().getText());
            shot(main.getRoot(), parse ? "workspace-parse" : "workspace-generate");
            return null;
        });
    }

    private static void showScript() throws Exception {
        var root = main.getRoot();
        root.applyCss();
        root.layout();
        var tree = main.getTree();
        var bin = tree.getRoot().getChildren().stream().filter(t -> t.getValue().getLabel().startsWith("BIN"))
                .findFirst().orElseThrow().getChildren().get(0);
        bin.setExpanded(true);
        var selected = bin.getChildren().stream().filter(child -> child.getValue().getLabel().startsWith("Hell100"))
                .findFirst().orElseThrow();
        tree.getSelectionModel().select(selected);
        root.applyCss();
        root.layout();
        verify(!main.getActionButton().isDisabled(), "Selected BIN action");
        shot(root, "workspace");
        var cell = tree.lookupAll(".tree-cell").stream().filter(n -> n instanceof TreeCell<?> item
                && item.getItem() instanceof WorkspaceTreeNode node && node == selected.getValue())
                .map(TreeCell.class::cast).findFirst().orElseThrow();
        var edit = cell.getContextMenu().getItems().get(0);
        verify(edit.getText().equals("Open as pseudo code"), "BIN context menu");
        edit.fire();
        edit.fire();
        verify(Window.getWindows().stream().filter(w -> w instanceof Stage s && s.getOwner() == window).count() == 1,
                "Duplicate script window");
    }

    private static void script() throws Exception {
        var child = Window.getWindows().stream().filter(w -> w instanceof Stage s && s.getOwner() == window)
                .map(Stage.class::cast).findFirst().orElseThrow();
        var root = child.getScene().getRoot();
        var field = (TextArea) root.lookup("#pseudoArea");
        var search = (TextField) root.lookup("#searchField");
        var before = field.getText();
        key(root, KeyCode.F, true);
        search.setText("LoadMek");
        key(root, KeyCode.F3, false);
        verify(field.getSelectedText().equals("LoadMek"), "Search");
        shot(root, "bin-editor");
        key(root, KeyCode.F7, false);
        verify(main.getThemeToggle().isSelected(), "Shared dark theme");
        ((RadioButton) root.lookup("#asmModeButton")).fire();
        shot(root, "bin-asm");
        ((RadioButton) root.lookup("#pseudoModeButton")).fire();
        verify(field.getText().equals(before), "Script changed");
        key(main.getRoot(), KeyCode.F8, false);
        verify(child.getIcons().isEmpty() && window.getIcons().isEmpty(), "Linked SFW removed child icon");
        key(main.getRoot(), KeyCode.F8, false);
        verify(!child.getIcons().isEmpty(), "Return to visual mode");
        key(root, KeyCode.F7, false);
        field.appendText("\n// unsaved");
        var cancelled = new AtomicBoolean();
        Platform.runLater(() -> Window.getWindows().stream().filter(w -> w instanceof Stage dialog
                && dialog.getOwner() == child && "Unsaved script".equals(dialog.getTitle())).findFirst().ifPresent(w -> {
                    var pane = (DialogPane) w.getScene().getRoot();
                    pane.getButtonTypes().stream().filter(type -> type.getText().equals("Cancel")).findFirst()
                            .ifPresent(type -> { cancelled.set(true); ((Button) pane.lookupButton(type)).fire(); });
                }));
        window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSE_REQUEST));
        verify(cancelled.get() && child.isShowing() && window.isShowing() && field.getText().endsWith("// unsaved"),
                "Owner close bypassed draft confirmation");
        field.setText(before);
        key(root, KeyCode.W, true);
        verify(!child.isShowing(), "Close script");
    }

    private static void hell() throws Exception {
        var root = main.getRoot();
        main.getHellEditorModeButton().fire();
        var tree = main.getHellStageTree();
        verify(tree.getRoot().getChildren().size() == 100, "Stage tree");
        tree.getSelectionModel().select(tree.getRoot().getChildren().get(14));
        verify(main.getHellStageMapField().getText().equals("45"), "Map");
        shot(root, "hell");
        main.getHellEnemiesTab().fire();
        main.getHellMekaLookupFilterField().setText("Chris");
        verify(!main.getHellMekaLookupTable().getItems().isEmpty(), "Unit lookup");
        shot(root, "hell-enemies");
        main.getHellDetailsTab().fire();
        key(root, KeyCode.F7, false);
        shot(root, "hell-dark");
        key(root, KeyCode.F8, false);
        verify(main.getHellMapPreviewImageView().getParent() == null
                && root.lookupAll("*").stream().noneMatch(ImageView.class::isInstance), "Image in SFW");
        shot(root, "hell-sfw");
        key(root, KeyCode.F8, false);
        key(root, KeyCode.F7, false);
        main.getWorkspaceModeButton().fire();
        verify(main.getWorkspaceState().getMainViewMode().get() == MainViewMode.WORKSPACE, "Workspace");
        ((Button) root.lookup("#openStudioButton")).fire();
    }

    private static void linkedStudio() {
        var second = Window.getWindows().stream().filter(w -> w.getScene().getRoot() instanceof StudioView)
                .map(Stage.class::cast).findFirst().orElseThrow();
        var studio = (StudioView) second.getScene().getRoot();
        key(main.getRoot(), KeyCode.F8, false);
        verify(studio.sfw(), "Linked studio");
        key(studio, KeyCode.F7, false);
        verify(main.getThemeToggle().isSelected(), "Linked theme");
        var text = (TextArea) studio.lookup("#script-source");
        var original = text.getText();
        text.appendText("\n// inline");
        key(main.getRoot(), KeyCode.F8, false);
        verify(studio.sfw() && main.getSfwToggle().isDisabled(), "Pending draft");
        text.setText(original);
        key(main.getRoot(), KeyCode.F8, false);
        verify(!studio.sfw(), "Discard guard never released");
        second.fireEvent(new WindowEvent(second, WindowEvent.WINDOW_CLOSE_REQUEST));
        verify(!second.isShowing(), "Studio close");
        window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSE_REQUEST));
        verify(!window.isShowing() && main.getWorkspaceState().isClosed(), "Workspace close");
    }

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("nexas.privateDesktop")) throw new IllegalStateException("Use private_run.py");
        Locale.setDefault(Locale.ENGLISH);
        javax.imageio.ImageIO.setUseCache(false);
        var base = Path.of("target").toRealPath();
        directory = Path.of(args[0]).toAbsolutePath().normalize();
        if (!directory.getParent().toRealPath().startsWith(base) || Files.exists(directory)) throw new IllegalArgumentException("Fresh target output required");
        Files.createDirectory(directory);
        var editor = Files.createDirectory(directory.resolve("Editor"));
        Path fixture = Path.of(args[1]).toRealPath();
        if (!fixture.startsWith(base)) throw new IllegalArgumentException("Use the local editor fixture");
        try (var files = Files.list(fixture)) {
            for (var file : files.filter(Files::isRegularFile).toList()) Files.copy(file, editor.resolve(file.getFileName()));
        }
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> { error.printStackTrace(); System.exit(3); });
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            call(() -> { show(); return null; });
            var waz = Files.createDirectory(editor.resolve("WAZ"));
            var json = Files.createDirectory(editor.resolve("JSON"));
            var rebuilt = Files.createDirectory(editor.resolve("Generated"));
            for (String file : List.of("Aki.waz", "Chris.waz", "Kou.waz", "Zako021a.waz")) {
                Files.copy(Path.of("src/main/resources/game/bsdx/waz").resolve(file), waz.resolve(file));
            }
            convert(waz, json, true);
            convert(json, rebuilt, false);
            verify(Files.mismatch(waz.resolve("Kou.waz"), rebuilt.resolve("Kou.waz")) == -1, "WAZ changed");
            call(() -> {
                main.getLogArea().clear();
                folders(editor, editor);
                return null;
            });
            waitFor(() -> !main.getWorkspaceState().isScanning() && main.getWorkspaceState().getCategories().size() == 3);
            call(() -> { showScript(); return null; });
            call(() -> { script(); return null; });
            call(() -> { hell(); return null; });
            waitFor(() -> Window.getWindows().stream().anyMatch(w -> w.getScene().getRoot() instanceof StudioView v && !v.busy()));
            call(() -> { linkedStudio(); return null; });
            System.out.println("CONVERTER_OK " + checks + " assertions");
        } finally {
            Platform.exit();
            try (var paths = Files.walk(editor)) {
                for (var file : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }
}
