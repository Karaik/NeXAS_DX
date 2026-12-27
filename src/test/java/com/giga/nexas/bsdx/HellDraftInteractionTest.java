package com.giga.nexas.bsdx;

import com.giga.nexas.controller.HellEmbeddedScriptController;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.HellScriptEditorModeController.MetadataDecision;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.MainViewMode;
import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.model.HellStageDescriptor;
import com.giga.nexas.controller.support.HellModPackService;
import com.giga.nexas.controller.support.HellScriptDataLoader;
import com.giga.nexas.dto.bsdx.dat.generator.DatGenerator;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.scene.control.TreeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static com.giga.nexas.controller.HellEmbeddedScriptController.LeaveScriptDecision.*;
import static org.junit.jupiter.api.Assertions.*;

/** Drive the actual FXML and embedded BIN editor without showing a game or touching a live overlay. */
class HellDraftInteractionTest {
    private static final String ENCODING = "windows-31j";
    private static final Path RESOURCES = Path.of("src/main/resources/game/bsdx");

    private MainViewController openedView;

    @BeforeAll
    static void startFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyRunning) {
            // The test suite shares one toolkit.
        }
        // Surefire reuses the toolkit across classes. Restoring implicit exit after the final
        // dialog would stop it permanently, leaving the next suite unable to dispatch events.
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void releaseWorkspace() throws Exception {
        if (openedView != null) onFx(() -> {
            openedView.getWorkspaceState().close();
            return null;
        });
    }

    @Test
    void cancellingAppendPreservesBothEditorsAndTheSelection(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            var selected = selected(view);
            var editor = embedded(view);
            var handle = editor.getEmbeddedEditorHandle();
            pseudo(view).appendText("\nmarker 987");
            view.getHellStageTitleField().setText("Current draft");
            view.getHellAppendTitleField().setText("Copy draft");
            editor.setLeaveScriptConfirmationHandlerForTest((file, action) -> CANCEL);
            view.getAppendHellStageButton().fire();
            assertEquals(100, view.getHellStageTree().getRoot().getChildren().size());
            assertSame(selected, selected(view));
            assertSame(handle, editor.getEmbeddedEditorHandle());
            assertTrue(handle.controller().hasUnsavedChanges());
            assertEquals("Current draft", view.getHellStageTitleField().getText());
            assertEquals("Copy draft", view.getHellAppendTitleField().getText());
            try (var files = Files.list(root.resolve("mod"))) {
                assertEquals(0, files.count());
            }
            return null;
        });
    }

    @Test
    void savingFieldsKeepsTheScriptAndReloadingScriptKeepsTheFields(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        var original = onFx(() -> {
            var handle = embedded(view).getEmbeddedEditorHandle();
            pseudo(view).appendText("\nmarker 987");
            view.getHellStageTitleField().setText("Metadata only");
            view.getHellAppendTitleField().setText("Pending duplicate");
            view.getSaveHellMetadataButton().fire();
            return handle;
        });
        onFx(() -> {
            assertSame(original, embedded(view).getEmbeddedEditorHandle());
            assertTrue(original.controller().hasUnsavedChanges());
            assertTrue(pseudo(view).getText().endsWith("marker 987"));
            assertEquals("Pending duplicate", view.getHellAppendTitleField().getText());
            assertEquals("Metadata only", selected(view).getValue().getTitle());
            assertFalse(Files.exists(root.resolve("mod").resolve(original.controller().getDocumentLogicalName())));

            view.getHellStageMapField().setText("invalid draft");
            embedded(view).setLeaveScriptConfirmationHandlerForTest((file, action) -> DISCARD);
            view.getOpenSelectedHellScriptButton().fire();
            assertFalse(original.controller().hasUnsavedChanges());
            assertEquals("invalid draft", view.getHellStageMapField().getText());
            assertEquals("Pending duplicate", view.getHellAppendTitleField().getText());
            return null;
        });
    }

    @Test
    void compileRefreshesTheLayerWithoutRebuildingTheForm(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        var item = onFx(() -> {
            view.getHellStageDescriptionArea().setText("Unsaved description");
            view.getHellAppendTitleField().setText("Not yet appended");
            var editor = embedded(view).getEmbeddedEditorHandle().controller();
            assertTrue(editor.compileCurrentDocument());
            assertTrue(Files.isRegularFile(root.resolve("mod").resolve(editor.getDocumentLogicalName())));
            return selected(view);
        });
        onFx(() -> {
            assertSame(item, selected(view));
            assertEquals("Unsaved description", view.getHellStageDescriptionArea().getText());
            assertEquals("Not yet appended", view.getHellAppendTitleField().getText());
            assertTrue(view.getHellStageLayerLabel().getText().contains("script=MOD"));
            assertFalse(Files.exists(root.resolve("mod/HellConfig.dat")));
            return null;
        });
    }

    @Test
    void cancellingEitherPromptLeavesBothDraftsUncommitted(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            var stage = selected(view);
            var controller = view.getHellScriptEditorModeController();
            var state = view.getWorkspaceState();
            var handle = embedded(view).getEmbeddedEditorHandle();
            pseudo(view).appendText("\nmarker 986");
            view.getHellEnemyCount7Field().setText("unfinished");
            view.getHellAppendTitleField().setText("Pending");
            embedded(view).setLeaveScriptConfirmationHandlerForTest((file, action) -> COMPILE);
            controller.setMetadataConfirmationForTest(action -> MetadataDecision.CANCEL);

            assertFalse(controller.canLeave("close the editor"));
            view.getHellStageTree().getSelectionModel().select(15);
            assertSame(stage, selected(view));
            assertEquals(14, view.getHellStageTree().getSelectionModel().getSelectedIndex());
            view.getWorkspaceModeButton().fire();
            assertEquals(MainViewMode.HELL_SCRIPT_EDITOR, state.getMainViewMode().get());
            state.getMainViewMode().set(MainViewMode.WORKSPACE);
            assertEquals(MainViewMode.HELL_SCRIPT_EDITOR, state.getMainViewMode().get());
            state.getInputDirectory().set(root.resolve("missing"));
            state.getCharset().set("UTF-8");
            state.getEngineType().set(EngineType.BFE);
            assertEquals(root, state.getInputDirectory().get());
            assertEquals(ENCODING, state.getCharset().get());
            assertEquals(EngineType.BSDX, state.getEngineType().get());
            assertEquals(root, state.getBsdxOverlaySession().get().getRootDirectory());
            assertSame(handle, embedded(view).getEmbeddedEditorHandle());
            assertTrue(handle.controller().hasUnsavedChanges());
            assertEquals("unfinished", view.getHellEnemyCount7Field().getText());
            assertEquals("Pending", view.getHellAppendTitleField().getText());
            assertTrue(pseudo(view).getText().endsWith("marker 986"));

            embedded(view).setLeaveScriptConfirmationHandlerForTest((file, action) -> CANCEL);
            controller.setMetadataConfirmationForTest(action -> MetadataDecision.SAVE);
            view.getHellStageTree().getSelectionModel().select(15);
            assertSame(stage, selected(view));
            try (var files = Files.list(root.resolve("mod"))) {
                assertEquals(0, files.count());
            }
            return null;
        });
    }

    @Test
    void saveOnSelectionWritesTheLastConfirmedStageAndInvalidNumbersBlockLeaving(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            var stage = selected(view);
            var next = view.getHellStageTree().getRoot().getChildren().get(15);
            String nextTitle = next.getValue().getTitle();
            var controller = view.getHellScriptEditorModeController();
            controller.setMetadataConfirmationForTest(action -> MetadataDecision.SAVE);
            view.getHellStageMapField().setText("unfinished");
            view.getHellStageTitleField().setText("Belongs to row 14");
            view.getHellStageTree().getSelectionModel().select(next);
            assertSame(stage, selected(view));
            assertEquals("unfinished", view.getHellStageMapField().getText());
            assertFalse(Files.exists(root.resolve("mod/HellConfig.dat")));
            assertTrue(view.getHellEditorStatusLabel().getText().contains("integer"));
            view.getHellStageMapField().setText("46");
            view.getHellStageTree().getSelectionModel().select(next);
            assertSame(next, selected(view));
            var stages = new HellScriptDataLoader().loadStages(BsdxOverlayResourceSession.open(root), ENCODING);
            assertEquals("Belongs to row 14", stages.get(14).getTitle());
            assertEquals(46, stages.get(14).getMapId());
            assertEquals(nextTitle, stages.get(15).getTitle());
            assertEquals(nextTitle, view.getHellStageTitleField().getText());
            return null;
        });
    }

    @Test
    void appendingUsesEditedFieldsOnlyForTheNewStage(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            var stage = selected(view).getValue();
            pseudo(view).appendText("\n");
            assertTrue(embedded(view).getEmbeddedEditorHandle().controller().hasUnsavedChanges());
            embedded(view).setLeaveScriptConfirmationHandlerForTest((file, action) -> COMPILE);
            view.getHellEnemyType7Field().setText("39");
            view.getHellEnemyCount7Field().setText("4");
            view.getHellStageDescriptionArea().setText("Copied draft");
            view.getHellAppendTitleField().setText("New stage");
            view.getAppendHellStageButton().fire();
            var stages = new HellScriptDataLoader().loadStages(BsdxOverlayResourceSession.open(root), ENCODING);
            assertEquals(101, stages.size());
            assertEquals(100, selected(view).getValue().getIndex());
            assertEquals(stage.getEnemyTypes(), stages.get(14).getEnemyTypes());
            assertEquals(stage.getDescription(), stages.get(14).getDescription());
            assertEquals("New stage", stages.get(100).getTitle());
            assertEquals("Copied draft", stages.get(100).getDescription());
            assertEquals(-1, Files.mismatch(root.resolve("mod").resolve(stage.getScriptFileName()),
                    stages.get(100).getActiveScriptPath()));
            assertEquals(39, stages.get(100).getEnemyTypes().get(7));
            assertEquals(4, stages.get(100).getEnemyCounts().get(7));
            assertTrue(view.getHellScriptEditorModeController().canLeave("close the editor"));
            return null;
        });
    }

    @Test
    void embeddedReloadFollowsNewAndRemovedOverridesWithoutReplacingAMetadataDraft(@TempDir Path root)
            throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            var editor = embedded(view).getEmbeddedEditorHandle().controller();
            var original = editor.getLoadedPath();
            var overlay = Files.copy(original, root.resolve("mod").resolve(original.getFileName()));
            view.getHellStageTitleField().setText("Keep this title");
            assertTrue(editor.reloadAfterConfirmation());
            assertEquals(overlay, editor.getLoadedPath());
            assertTrue(view.getHellStageLayerLabel().getText().contains("script=MOD"));
            Files.delete(overlay);
            assertTrue(editor.reloadAfterConfirmation());
            assertEquals(original, editor.getLoadedPath());
            assertTrue(view.getHellStageLayerLabel().getText().contains("script=ROOT"));
            assertEquals("Keep this title", view.getHellStageTitleField().getText());
            return null;
        });
    }

    @Test
    void compilingAStaleRootEditorCannotOverwriteANewOverlay(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            Stage owner = new Stage();
            owner.setScene(view.getRoot().getScene());
            owner.getScene().getRoot().applyCss();
            owner.getScene().getRoot().layout();
            var handle = embedded(view).getEmbeddedEditorHandle();
            assertSame(owner.getScene(), handle.root().getScene());
            var editor = handle.controller();
            pseudo(view).appendText("\n");
            Path overlay = Files.copy(view.getHellStageTree().getRoot().getChildren().get(15).getValue()
                    .getActiveScriptPath(), root.resolve("mod").resolve(editor.getDocumentLogicalName()));
            byte[] previous = Files.readAllBytes(overlay);
            dialog(owner, "BIN script editor", () -> assertFalse(editor.compileCurrentDocument()), pane -> {
                assertTrue(pane.getContentText().contains("layer changed"));
                ((Button) pane.lookupButton(pane.getButtonTypes().get(0))).fire();
            });
            assertTrue(editor.hasUnsavedChanges());
            assertArrayEquals(previous, Files.readAllBytes(overlay));
            owner.close();
            return null;
        });
    }

    @Test
    void identicalScriptNamesAcrossFoldersNeverReuseAnEditorOrAnOldWriteTarget(@TempDir Path root) throws Exception {
        Path first = root.resolve("first");
        Path second = root.resolve("second");
        prepare(second);
        MainViewController view = open(first);
        onFx(() -> {
            view.getHellStageTree().getSelectionModel().select(0);
            var old = embedded(view).getEmbeddedEditorHandle();
            var state = view.getWorkspaceState();
            view.getHellStageTitleField().setText("Saved only in first");
            view.getHellScriptEditorModeController().setMetadataConfirmationForTest(action -> MetadataDecision.SAVE);
            state.getInputDirectory().set(second);
            var changed = embedded(view).getEmbeddedEditorHandle();
            assertNotNull(changed);
            assertNotSame(old, changed);
            assertEquals(second, changed.controller().getLoadedPath().getParent());
            assertTrue(Files.exists(first.resolve("mod/HellConfig.dat")));
            assertFalse(Files.exists(second.resolve("mod/HellConfig.dat")));
            assertTrue(changed.controller().compileCurrentDocument());
            var name = changed.controller().getDocumentLogicalName();
            assertTrue(Files.exists(second.resolve("mod").resolve(name)));
            assertFalse(Files.exists(first.resolve("mod").resolve(name)));

            state.getInputDirectory().set(root.resolve("missing"));
            assertNull(state.getBsdxOverlaySession().get());
            assertNull(embedded(view).getEmbeddedEditorHandle());
            assertTrue(view.getPackageHellModButton().isDisabled());
            assertTrue(view.getAppendHellStageButton().isDisabled());
            assertTrue(view.getSaveHellMetadataButton().isDisabled());
            return null;
        });
    }

    @Test
    void closingCancelsAnUncommittedCopyTitleAndKeepsTheEditorActive(@TempDir Path root) throws Exception {
        MainViewController view = open(root);
        onFx(() -> {
            Stage owner = new Stage();
            owner.setScene(view.getRoot().getScene());
            view.configureWindow(owner);
            view.getHellAppendTitleField().setText("Unfinished copy");
            dialog(owner, "Unsaved stage changes",
                    () -> owner.fireEvent(new WindowEvent(owner, WindowEvent.WINDOW_CLOSE_REQUEST)), pane -> {
                        assertEquals(2, pane.getButtonTypes().size());
                        var cancel = pane.getButtonTypes().stream().filter(t -> t.getButtonData().isCancelButton())
                                .findFirst().orElseThrow();
                        ((Button) pane.lookupButton(cancel)).fire();
                    });
            assertEquals("Unfinished copy", view.getHellAppendTitleField().getText());
            assertFalse(view.getWorkspaceState().isClosed());
            assertEquals(MainViewMode.HELL_SCRIPT_EDITOR, view.getWorkspaceState().getMainViewMode().get());
            view.getHellScriptEditorModeController().setMetadataConfirmationForTest(action -> MetadataDecision.DISCARD);
            view.getWorkspaceModeButton().fire();
            assertEquals(MainViewMode.WORKSPACE, view.getWorkspaceState().getMainViewMode().get());
            assertNull(embedded(view).getEmbeddedEditorHandle());
            owner.close();
            return null;
        });
    }

    @Test
    void theLastAvailableStageDisablesTheAppendControls(@TempDir Path root) throws Exception {
        Path full = root.resolve("full");
        prepare(full);
        Path table = full.resolve("HellConfig.dat");
        var data = HellStageCompiler.parseMenu(table);
        while (data.getData().size() < 256) data.addRow(new java.util.ArrayList<>(data.getData().get(14)));
        new DatGenerator().generate(table.toString(), data, ENCODING);
        MainViewController view = open(root.resolve("normal"));
        onFx(() -> {
            assertFalse(view.getAppendHellStageButton().isDisabled());
            view.getWorkspaceState().getInputDirectory().set(full);
            assertEquals(256, view.getHellStageTree().getRoot().getChildren().size());
            assertTrue(view.getAppendHellStageButton().isDisabled());
            assertTrue(view.getHellAppendTitleField().isDisabled());
            assertTrue(view.getHellAppendScriptHintLabel().getText().contains("256"));
            assertFalse(view.getSaveHellMetadataButton().isDisabled());
            return null;
        });
    }

    @Test
    void keyboardUnitLookupFillsOnlyTheChosenSlotAndHighlightsItsFields(@TempDir Path root) throws Exception {
        Files.copy(RESOURCES.resolve("grp/MekaGroup.grp"), root.resolve("MekaGroup.grp"));
        MainViewController view = open(root);
        onFx(() -> {
            var entry = view.getHellEnemyType7Field();
            String untouched = view.getHellEnemyType0Field().getText();
            entry.fireEvent(new ActionEvent());
            assertTrue(entry.getStyleClass().contains("hell-active-slot"));
            assertTrue(view.getHellEnemyCount7Field().getStyleClass().contains("hell-active-slot"));
            view.getHellMekaLookupFilterField().setText("Chris");
            var list = view.getHellMekaLookupTable();
            assertFalse(list.getItems().isEmpty());
            list.getSelectionModel().selectFirst();
            int id = list.getSelectionModel().getSelectedItem().getMekaIndex();
            list.fireEvent(enter());
            assertEquals(Integer.toString(id), entry.getText());
            assertTrue(view.getHellEnemyType7NameLabel().getText().contains("Chris"));
            assertEquals(untouched, view.getHellEnemyType0Field().getText());
            view.getHellScriptEditorModeController().setMetadataConfirmationForTest(action -> MetadataDecision.DISCARD);
            view.getHellStageTree().getSelectionModel().select(15);
            assertFalse(entry.getStyleClass().contains("hell-active-slot"));
            return null;
        });
    }

    @Test
    void packagingDoesNotBlockFxOrAllowAFolderChangeAndFailureKeepsThePreviousPac(@TempDir Path root)
            throws Exception {
        MainViewController view = open(root);
        var mode = view.getHellScriptEditorModeController();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var packer = new HellModPackService();
        packer.setPackRunnerForTest((folder, compression) -> {
            assertFalse(Platform.isFxApplicationThread());
            calls.incrementAndGet();
            started.countDown();
            try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new java.io.IOException(ex);
            }
            Files.writeString(Path.of(folder + ".pacNew"), "partial");
            throw new java.io.IOException("Test failure");
        });
        Path archive = Files.createDirectory(root.resolve("mod/pac")).resolve("Update4.pac");
        Files.writeString(archive, "Previous package");
        Files.writeString(root.resolve("mod/asset.bin"), "Pending input");
        Stage owner = onFx(() -> {
            var window = new Stage();
            window.setScene(view.getRoot().getScene());
            mode.setModPackServiceForTest(packer);
            view.getHellScriptEditorPane().disabledProperty().addListener((o, before, disabled) -> {
                if (!disabled) finished.countDown();
            });
            view.getHellStageTitleField().setText("Remain open");
            mode.setMetadataConfirmationForTest(action -> MetadataDecision.SAVE);
            dialog(window, "Package Update4.pac", view.getPackageHellModButton()::fire,
                    pane -> ((Button) pane.lookupButton(ButtonType.CANCEL)).fire());
            assertFalse(Files.exists(root.resolve("mod/HellConfig.dat")));
            assertEquals(0, calls.get());
            mode.setMetadataConfirmationForTest(action -> MetadataDecision.DISCARD);
            dialog(window, "Package Update4.pac", view.getPackageHellModButton()::fire,
                    pane -> ((Button) pane.lookupButton(ButtonType.OK)).fire());
            return window;
        });
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            onFx(() -> {
                assertTrue(mode.isPackaging());
                assertTrue(view.getPackageHellModButton().isDisabled());
                assertFalse(mode.canLeave("close the editor"));
                view.getPackageHellModButton().fire();
                view.getWorkspaceState().getInputDirectory().set(root.resolve("different"));
                assertEquals(root, view.getWorkspaceState().getInputDirectory().get());
                assertEquals(1, calls.get());
                return null;
            });
        } finally {
            release.countDown();
        }
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        onFx(() -> {
            assertFalse(mode.isPackaging());
            assertFalse(view.getPackageHellModButton().isDisabled());
            assertEquals("Remain open", view.getHellStageTitleField().getText());
            assertTrue(view.getHellEditorStatusLabel().getStyleClass().contains("hell-error"));
            assertEquals("Previous package", Files.readString(archive));
            owner.close();
            return null;
        });
    }

    @Test
    void keyboardChoosesMapsInBothModesAndTextOnlyDoesNotStartPreviewWorkers(@TempDir Path root) throws Exception {
        Files.copy(RESOURCES.resolve("grp/MapGroup.grp"), root.resolve("MapGroup.grp"));
        MainViewController view = open(root);
        var workers = new java.util.ArrayList<Thread>();
        onFx(() -> {
            var owner = new Stage();
            owner.setScene(view.getRoot().getScene());
            // ScrollPane content joins the scene only once its skin has been installed.
            owner.getScene().getRoot().applyCss();
            owner.getScene().getRoot().layout();
            assertSame(owner.getScene(), view.getHellMapPreviewStatusLabel().getScene());
            var previous = previewThreads();
            if (!view.getSfwToggle().isSelected()) view.getSfwToggle().fire();
            dialog(owner, "Choose Map", view.getChooseHellMapButton()::fire, pane -> {
                var layout = (VBox) pane.getContent();
                var search = (TextField) layout.getChildren().get(0);
                var list = (ListView<?>) layout.getChildren().get(1);
                search.setText("unmatched map");
                assertTrue(list.getItems().isEmpty());
                assertTrue(pane.lookupButton(ButtonType.OK).isDisabled());
                search.setText("mapARENA_L02_01");
                list.getSelectionModel().selectFirst();
                assertFalse(pane.lookupButton(ButtonType.OK).isDisabled());
                assertTrue(previous.containsAll(previewThreads()));
                list.fireEvent(enter());
            });
            assertEquals("5", view.getHellStageMapField().getText());
            view.getHellStageMapField().setText("45");
            view.getHellStageMapField().fireEvent(new ActionEvent());
            assertEquals("mapNPC_L03_01", view.getHellMapResourceLabel().getText());
            assertNull(view.getHellMapPreviewImageView().getParent());
            view.getSfwToggle().fire();
            String[] caption = new String[1];
            dialog(owner, "Choose Map Preview", view.getChooseHellMapButton()::fire, pane -> {
                var grid = (TilePane) ((ScrollPane) pane.getContent()).getContent();
                var tile = grid.getChildren().get(0);
                assertTrue(tile.getStyleClass().contains("hell-map-tile"));
                assertTrue(tile.isFocusTraversable());
                caption[0] = tile.getAccessibleText();
                for (Thread thread : previewThreads()) {
                    if (!previous.contains(thread)) workers.add(thread);
                }
                tile.fireEvent(enter());
            });
            assertEquals(Integer.parseInt(caption[0].substring(0, 3)),
                    Integer.parseInt(view.getHellStageMapField().getText()));
            assertFalse(Files.exists(root.resolve("mod/HellConfig.dat")));
            owner.close();
            return null;
        });
        assertFalse(workers.isEmpty());
        for (Thread worker : workers) {
            worker.join(3000);
            assertFalse(worker.isAlive());
        }
    }

    private static java.util.List<Thread> previewThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().equals("hell-map-preview-loader")).toList();
    }

    private static KeyEvent enter() {
        return new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false);
    }

    /** Only drive a modal owned by this test fixture. Never send system input. */
    private static void dialog(Stage owner, String title, Runnable open, Consumer<DialogPane> action) {
        var result = new AtomicReference<Throwable>(new AssertionError("Missing dialog: " + title));
        Platform.runLater(() -> {
            var window = Window.getWindows().stream()
                    .filter(w -> w instanceof Stage s && s.getOwner() == owner && title.equals(s.getTitle()))
                    .findFirst().orElse(null);
            if (window == null) return;
            try {
                action.accept((DialogPane) window.getScene().getRoot());
                assertFalse(window.isShowing(), "Dialog did not accept the requested action.");
                result.set(null);
            } catch (Throwable failure) {
                result.set(failure);
                window.hide();
            }
        });
        open.run();
        if (result.get() != null) throw new AssertionError(result.get());
    }

    private MainViewController open(Path root) throws Exception {
        prepare(root);
        MainViewController view = onFx(() -> {
            var loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
            Parent page = loader.load();
            new Scene(page, 1500, 900);
            MainViewController controller = loader.getController();
            controller.getWorkspaceState().getInputDirectory().set(root);
            controller.getHellEditorModeButton().fire();
            return controller;
        });
        openedView = view;
        return onFx(() -> {
            view.getHellStageTree().getSelectionModel().select(view.getHellStageTree().getRoot().getChildren().get(14));
            assertNotNull(embedded(view).getEmbeddedEditorHandle());
            return view;
        });
    }

    private void prepare(Path root) throws Exception {
        Files.createDirectories(root);
        Files.copy(RESOURCES.resolve("dat/HellConfig.dat"), root.resolve("HellConfig.dat"));
        Path bin = RESOURCES.resolve("bin");
        Files.copy(bin.resolve("Hell.bin"), root.resolve("Hell.bin"));
        Files.copy(bin.resolve("__GLOBAL.bin"), root.resolve("__GLOBAL.bin"));
        var stages = new HellScriptDataLoader().loadStages(BsdxOverlayResourceSession.open(root), ENCODING);
        for (int index : new int[]{0, 14, 15}) {
            String name = stages.get(index).getScriptFileName();
            if (!Files.exists(root.resolve(name))) Files.copy(bin.resolve(name), root.resolve(name));
        }
    }

    private TreeItem<HellStageDescriptor> selected(MainViewController view) {
        return view.getHellStageTree().getSelectionModel().getSelectedItem();
    }

    private HellEmbeddedScriptController embedded(MainViewController view) {
        return view.getHellScriptEditorModeController().getEmbeddedScriptController();
    }

    private TextArea pseudo(MainViewController view) {
        return (TextArea) embedded(view).getEmbeddedEditorHandle().root().lookup("#pseudoArea");
    }

    private static <T> T onFx(Callable<T> work) throws Exception {
        var task = new FutureTask<>(work);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }
}
