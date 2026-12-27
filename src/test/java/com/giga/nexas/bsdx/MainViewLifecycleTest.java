package com.giga.nexas.bsdx;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.MainViewMode;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class MainViewLifecycleTest {
    @BeforeAll
    static void start() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException running) {
            // The desktop test JVM shares its toolkit.
        }
        Platform.setImplicitExit(false);
    }

    @Test
    void emptyModeDoesNotBuildDisabledEditorsAndActivatesOnDirectoryChange(@TempDir Path temp) throws Exception {
        Path input = Path.of("src/main/resources/game/bsdx");
        for (String file : List.of("dat/HellConfig.dat", "bin/Hell.bin", "bin/__GLOBAL.bin", "grp/MapGroup.grp",
                "grp/MekaGroup.grp", "bin/Hell100：ノイ.bin")) {
            Files.copy(input.resolve(file), temp.resolve(Path.of(file).getFileName()));
        }
        inWindow(main -> {
            var state = main.getWorkspaceState();
            state.getInputDirectory().set(null);
            state.getEngineType().set(EngineType.BHE);
            main.getHellEditorModeButton().fire();
            assertTrue(main.getHellScriptEditorPane().isVisible());
            assertNull(main.getRoot().lookup("#hellStageTree"));
            assertNotNull(main.getRoot().lookup("#chooseHellFolder"));
            state.getEngineType().set(EngineType.BSDX);
            state.getInputDirectory().set(temp);
            assertEquals(100, main.getHellStageTree().getRoot().getChildren().size());
            var tree = main.getHellStageTree();
            tree.getSelectionModel().select(tree.getRoot().getChildren().get(14));
            assertEquals("45", main.getHellStageMapField().getText());
            assertFalse(main.getOpenSelectedHellScriptButton().getParent().isManaged());
            main.getRoot().applyCss();
            main.getRoot().layout();
            var lookup = (ToggleButton) main.getRoot().lookup("#hellEnemiesTab");
            lookup.fire();
            main.getRoot().applyCss();
            main.getRoot().layout();
            assertNotNull(main.getRoot().lookup("#hellEnemyType0Field"));
            assertNotNull(main.getRoot().lookup("#hellMekaLookupTable"));
            ((ToggleButton) main.getRoot().lookup("#hellDetailsTab")).fire();
            assertEquals("45", main.getHellStageMapField().getText());
            state.getMainViewMode().set(MainViewMode.WORKSPACE);
            main.getHellEditorModeButton().fire();
            assertSame(tree, main.getHellStageTree());
            assertEquals(100, tree.getRoot().getChildren().size());
        });
    }

    @Test
    void encodingControlsTheCurrentConversionSessionAndDefaultsToJapanese() throws Exception {
        inWindow(main -> {
            var state = main.getWorkspaceState();
            var charset = (javafx.scene.control.ComboBox<?>) main.getRoot().lookup("#charsetSelector");
            assertNotNull(charset);
            assertEquals("windows-31j", charset.getValue());
            assertEquals(List.of("windows-31j", "GBK", "UTF-8"), charset.getItems());
            main.getEngineSelector().setValue(EngineType.BFE);
            charset.getSelectionModel().select(1);
            assertEquals("GBK", state.getCharset().get());
            state.getCharset().set("UTF-8");
            assertEquals("UTF-8", charset.getValue());
            state.close();
            assertTrue(charset.isDisabled());
        });
    }

    @Test
    void windowTitleIconPinAndCloseArePerSession() throws Exception {
        inWindow(main -> {
            var window = (Stage) main.getRoot().getScene().getWindow();
            var icon = window.getIcons().get(0);
            assertTrue(icon.getWidth() <= 128);
            main.getAlwaysOnTop().fire();
            assertTrue(window.isAlwaysOnTop());
            main.getAlwaysOnTop().fire();
            assertFalse(window.isAlwaysOnTop());
            main.getSfwToggle().fire();
            assertTrue(window.getIcons().isEmpty());
            assertTrue(window.getTitle().contains("SFW"));
            main.getSfwToggle().fire();
            assertSame(icon, window.getIcons().get(0));
            main.getLogArea().setText("Done");
            ((Button) main.getRoot().lookup("#clearLogButton")).fire();
            assertTrue(main.getLogArea().getText().isEmpty());
            window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_HIDDEN));
            assertTrue(main.getWorkspaceState().isClosed());
        });
    }

    private static void inWindow(Consumer<MainViewController> run) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var loader = new FXMLLoader(MainViewLifecycleTest.class.getResource("/fxml/MainView.fxml"));
            var mode = new SfwMode(List.of());
            loader.setControllerFactory(type -> new MainViewController(mode));
            Parent root = loader.load();
            MainViewController main = loader.getController();
            var stage = new Stage();
            main.configureWindow(stage);
            main.configureWindow(stage);
            stage.setScene(new Scene(root, 1000, 620));
            root.applyCss();
            root.layout();
            try {
                run.accept(main);
            } finally {
                main.getWorkspaceState().close();
            }
            return null;
        });
        Platform.runLater(task);
        task.get(25, TimeUnit.SECONDS);
    }
}
