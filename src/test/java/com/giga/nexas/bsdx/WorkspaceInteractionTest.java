package com.giga.nexas.bsdx;

import com.giga.nexas.controller.ActionButtonController;
import com.giga.nexas.controller.BranchGridController;
import com.giga.nexas.controller.FilePickerController;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.WorkspaceCategory;
import com.giga.nexas.controller.model.WorkspaceNodeKind;
import com.giga.nexas.controller.model.WorkspaceState;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.service.engine.BinaryEngineAdapter;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Drive the installed FXML controllers without opening a desktop window. */
class WorkspaceInteractionTest {
    @TempDir Path temp;
    private MainViewController view;
    private WorkspaceState state;

    @BeforeAll static void start() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyRunning) {
            // Another JavaFX test suite already started the toolkit.
        }
    }

    private static <T> T fx(Callable<T> code) throws Exception {
        var task = new FutureTask<>(code);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    private static void waitFor(BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        while (!fx(done::getAsBoolean)) {
            if (System.nanoTime() >= end) fail("Timed out waiting for workspace state");
            Thread.sleep(10);
        }
    }

    @BeforeEach void window() throws Exception {
        fx(() -> {
            var loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
            Parent root = loader.load();
            view = loader.getController();
            state = view.getWorkspaceState();
            new Scene(root, 1500, 960);
            return null;
        });
    }

    @AfterEach void close() throws Exception {
        if (state != null) fx(() -> { state.close(); return null; });
    }

    private void scan(Path root, EngineType engine) throws Exception {
        fx(() -> {
            view.getEngineSelector().setValue(engine);
            view.getInputField().setText(root.toString());
            view.getInputField().fireEvent(new ActionEvent());
            return null;
        });
        waitFor(() -> !state.isScanning() && !state.getCategories().isEmpty());
    }

    private Button button(String text) {
        return view.getBranchGrid().lookupAll(".button").stream()
                .filter(n -> n instanceof Button b && text.equals(b.getText()))
                .map(Button.class::cast).findFirst().orElseThrow(() -> new AssertionError(text));
    }

    @SuppressWarnings("unchecked")
    private ListView<Path> list(String selector) {
        return (ListView<Path>) view.getBranchGrid().lookup(selector);
    }

    private static MouseEvent doubleClick() {
        return new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 2,
                false, false, false, false, false, false, false, false, false, true, null);
    }

    @Test void onlyNonemptyGroupsBuildControlsAndAllFilesStayReachableAfterReload() throws Exception {
        for (int i = 0; i < 102; i++) Files.createFile(temp.resolve("event-" + i + ".bin"));
        for (String name : List.of("HellConfig.dat", "MapGroup.grp", "MekaGroup.grp")) {
            Files.createFile(temp.resolve(name));
        }
        scan(temp, EngineType.BSDX);
        fx(() -> {
            view.getRoot().applyCss();
            view.getRoot().layout();
            var grid = view.getBranchGrid();
            assertEquals(3, grid.lookupAll(".branch-card").size());
            assertEquals(3, grid.lookupAll(".branch-files").size());
            assertEquals(6, grid.lookupAll(".branch-actions .button").size());
            assertTrue(grid.lookupAll(".branch-section-label").isEmpty());
            assertNull(list(".json-files"));
            assertEquals(105, grid.lookupAll(".binary-files").stream()
                    .mapToInt(node -> ((ListView<?>) node).getItems().size()).sum());
            assertTrue(view.getTreeSummaryLabel().getText().contains("105 files"));
            assertTrue(view.getStatusLabel().getText().contains(state.getCharset().get()));
            for (var item : view.getTree().getRoot().getChildren()) {
                assertEquals(1, item.getChildren().size());
                var binary = item.getChildren().get(0);
                assertEquals(WorkspaceNodeKind.GROUP_BINARY, binary.getValue().getKind());
                binary.setExpanded(true);
                assertEquals(item.getValue().getCategory().getBinaryFiles().size(), binary.getChildren().size());
                view.getTree().getSelectionModel().select(binary.getChildren().get(binary.getChildren().size() - 1));
                assertFalse(view.getActionButton().isDisabled());
            }
            return null;
        });
        Files.createFile(temp.resolve("HellConfig.dat.json"));
        Files.createFile(temp.resolve("new.spm.json"));
        fx(() -> { view.getReloadButton().fire(); return null; });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            var grid = view.getBranchGrid();
            assertEquals(4, grid.lookupAll(".branch-card").size());
            assertEquals(5, grid.lookupAll(".branch-files").size());
            assertEquals(2, grid.lookupAll(".branch-section-label").size());
            var items = view.getTree().getRoot().getChildren();
            assertEquals(2, items.get(1).getChildren().size());
            var jsonOnly = items.get(3);
            assertEquals(1, jsonOnly.getChildren().size());
            var json = jsonOnly.getChildren().get(0);
            assertEquals(WorkspaceNodeKind.GROUP_JSON, json.getValue().getKind());
            view.getTree().getSelectionModel().select(json);
            assertFalse(view.getActionButton().isDisabled());
            var active = javafx.css.PseudoClass.getPseudoClass("active");
            assertEquals(1, grid.lookupAll(".branch-card").stream()
                    .filter(card -> card.getPseudoClassStates().contains(active)).count());
            return null;
        });
    }

    @Test void disabledGenerationStaysOffAcrossTreeCardsContextAndDoubleClick() throws Exception {
        Files.writeString(temp.resolve("Font.TFN.json"), "{}");
        scan(temp, EngineType.KINGDOM);
        fx(() -> {
            var files = list(".json-files");
            files.getSelectionModel().selectFirst();
            assertTrue(button("Generate all").isDisabled());
            assertTrue(button("Generate selected").isDisabled());
            assertTrue(files.getContextMenu().getItems().get(0).isDisable());
            files.fireEvent(doubleClick());
            files.getContextMenu().getItems().get(0).fire();
            var category = view.getTree().getRoot().getChildren().get(0);
            var group = category.getChildren().stream()
                    .filter(child -> child.getValue().getKind() == WorkspaceNodeKind.GROUP_JSON)
                    .findFirst().orElseThrow();
            group.setExpanded(true);
            for (var item : List.of(category, group, group.getChildren().get(0))) {
                view.getTree().getSelectionModel().select(item);
                assertTrue(view.getActionButton().isDisabled());
                view.getTree().fireEvent(doubleClick());
            }
            assertTrue(view.getProcessAllButton().isDisabled());
            assertFalse(state.isBusy());
            return null;
        });
        assertFalse(Files.exists(temp.resolve("Font.TFN")));
    }

    @Test void latestDirectoryWinsOverALateScanAndErrorsLeaveNothingRunnable() throws Exception {
        var earlier = Files.createDirectory(temp.resolve("old"));
        Files.createFile(earlier.resolve("old.waz"));
        var latest = Files.createDirectory(temp.resolve("new"));
        Files.createFile(latest.resolve("new.spm"));
        var blocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var delayed = new DirectoryScanner() {
            @Override public List<WorkspaceCategory> scan(Path path, EngineType engine) throws IOException {
                if (path.equals(earlier)) {
                    blocked.countDown();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        // Model an operation that still returns a late result.
                    }
                }
                if (path.equals(temp)) throw new IOException("unreadable directory");
                return super.scan(path, engine);
            }
        };
        var picker = fx(() -> new FilePickerController(view, state, delayed));
        fx(() -> { picker.loadDirectory(earlier); return null; });
        assertTrue(blocked.await(5, TimeUnit.SECONDS));
        try {
            fx(() -> { picker.loadDirectory(latest); return null; });
        } finally { release.countDown(); }
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertEquals(latest, state.getInputDirectory().get());
            assertEquals("spm", state.getCategories().get(0).getId());
            picker.loadDirectory(temp);
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertTrue(state.getCategories().isEmpty());
            assertTrue(view.getProcessAllButton().isDisabled());
            assertTrue(view.getLogArea().getText().contains("unreadable directory"));
            assertTrue(view.getBranchGrid().getChildren().isEmpty());
            return null;
        });
    }

    @Test void lockManualReloadAndEngineChangesPreserveTheVisibleDestination() throws Exception {
        var dir = Files.createDirectory(temp.resolve("first"));
        Files.createFile(dir.resolve("first.waz"));
        var second = Files.createDirectory(temp.resolve("second"));
        Files.createFile(second.resolve("second.waz"));
        Files.createFile(second.resolve("second.bin"));
        var dest = Files.createDirectory(temp.resolve("output"));
        scan(dir, EngineType.BSDX);
        fx(() -> {
            if (view.getLockOutPutPath().isSelected()) view.getLockOutPutPath().fire();
            view.getOutputField().setText(dest.toString());
            view.getOutputField().fireEvent(new ActionEvent());
            view.getLockOutPutPath().fire();
            assertTrue(view.getOutputField().isDisabled());
            assertTrue(view.getOutputBrowse().isDisabled());
            return null;
        });
        scan(second, EngineType.BSDX);
        fx(() -> {
            assertEquals(dest, state.getOutputDirectory().get());
            assertEquals(dest.toString(), view.getOutputField().getText());
            assertEquals(2, state.getCategories().size());
            view.getEngineSelector().setValue(EngineType.BHE);
            return null;
        });
        waitFor(() -> !state.isScanning());
        Files.createFile(second.resolve("extra.spm"));
        fx(() -> {
            assertEquals(1, state.getCategories().size());
            view.getReloadButton().fire();
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertEquals(2, state.getCategories().size());
            assertEquals(dest, state.getOutputDirectory().get());
            view.getLockOutPutPath().fire();
            view.getOutputField().setText(temp.resolve("missing").toString());
            view.getOutputField().fireEvent(new ActionEvent());
            assertTrue(view.getProcessAllButton().isDisabled());
            view.getOutputField().setText(dir.toString());
            view.getOutputField().fireEvent(new ActionEvent());
            assertEquals(dir, state.getOutputDirectory().get());
            assertFalse(view.getProcessAllButton().isDisabled());
            return null;
        });
    }

    @Test void treeAndCardSingleSelectedAndAllActionsUseSameProtection() throws Exception {
        Path src = Files.copy(Path.of("src/main/resources/game/bsdx/dat/BQRare.dat"), temp.resolve("BQRare.dat"));
        byte[] binary = Files.readAllBytes(src);
        var adapter = BinaryEngineFactory.create(EngineType.BSDX);
        Path json = adapter.parse(src, temp, "windows-31j");
        String text = Files.readString(json);
        scan(temp, EngineType.BSDX);
        String[] cases = {"Parse selected", "Generate selected", "Parse all", "Generate all",
                "card context", "card double click", "tree double click", "tree file", "tree group", "tree category"};
        for (String action : cases) {
            fx(() -> {
                list(".binary-files").getSelectionModel().selectFirst();
                list(".json-files").getSelectionModel().selectFirst();
                var category = view.getTree().getRoot().getChildren().get(0);
                var group = category.getChildren().get(1);
                group.setExpanded(true);
                if (action.startsWith("tree")) {
                    var item = switch (action) {
                        case "tree category" -> category;
                        case "tree group" -> group;
                        default -> group.getChildren().get(0);
                    };
                    view.getTree().getSelectionModel().select(item);
                    if (action.equals("tree double click")) view.getTree().fireEvent(doubleClick());
                    else view.getActionButton().fire();
                } else if (action.equals("card context")) {
                    list(".json-files").getContextMenu().getItems().get(0).fire();
                } else if (action.equals("card double click")) {
                    list(".binary-files").fireEvent(doubleClick());
                } else button(action).fire();
                assertTrue(state.isBusy(), action);
                return null;
            });
            waitFor(() -> !state.isBusy());
            fx(() -> {
                assertEquals(1.0, view.getProgressBar().getProgress(), action);
                assertFalse(view.getProgressLabel().getText().toLowerCase().contains("failed"), action);
                return null;
            });
            assertArrayEquals(binary, Files.readAllBytes(src));
            assertEquals(text, Files.readString(json));
        }
        assertTrue(Files.isRegularFile(temp.resolve("parsed/BQRare.dat.json")));
        assertTrue(Files.isRegularFile(temp.resolve("generated/BQRare.dat")));
    }

    @Test void runAllCountsOnlySupportedFilesAndCannotQueueTwiceOrHideFailures() throws Exception {
        Files.writeString(temp.resolve("good.waz"), "ok");
        Files.writeString(temp.resolve("broken.waz"), "bad");
        Files.writeString(temp.resolve("blocked.waz.json"), "{}");
        scan(temp, EngineType.BHE);
        var calls = new AtomicInteger();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var fake = new BinaryEngineAdapter() {
            @Override public Set<String> supportedParseExtensions() { return Set.of("waz"); }
            @Override public Set<String> supportedGenerateExtensions() { return Set.of(); }
            @Override public Path parse(Path input, Path output, String charset) throws IOException {
                entered.countDown();
                try { release.await(5, TimeUnit.SECONDS); }
                catch (InterruptedException e) { throw new IOException(e); }
                calls.incrementAndGet();
                if (input.endsWith("broken.waz")) throw new IOException("controlled failure");
                return output.resolve("good.waz.json");
            }
            @Override public Path generate(Path input, Path output, String charset) {
                throw new AssertionError("A read-only JSON reached the generator");
            }
        };
        fx(() -> {
            new ActionButtonController(view, state, new BranchGridController(view, state), e -> fake) {
                @Override protected boolean confirmRunAll(int operations, int categories) {
                    assertEquals(2, operations);
                    assertEquals(1, categories);
                    return true;
                }
            }.bind();
            view.getProcessAllButton().fire();
            assertTrue(state.isBusy());
            assertTrue(button("Parse all").isDisabled());
            button("Parse all").fire();
            view.getProcessAllButton().fire();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        release.countDown();
        waitFor(() -> !state.isBusy());
        assertEquals(2, calls.get());
        fx(() -> {
            assertEquals(1.0, view.getProgressBar().getProgress());
            assertTrue(view.getProgressLabel().getText().contains("1 failed"));
            assertTrue(view.getLogArea().getText().contains("controlled failure"));
            assertFalse(view.getProcessAllButton().isDisabled());
            state.close();
            state.close();
            assertTrue(view.getProcessAllButton().isDisabled());
            return null;
        });
    }
    @Test void rapidRescansDropQueuedWorkAndKeepAnExplicitDestinationOnReload() throws Exception {
        var roots = List.of(Files.createDirectory(temp.resolve("a")), Files.createDirectory(temp.resolve("b")),
                Files.createDirectory(temp.resolve("c")));
        for (var dir : roots) Files.createFile(dir.resolve(dir.getFileName() + ".waz"));
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new java.util.concurrent.CopyOnWriteArrayList<Path>();
        var scanner = new DirectoryScanner() {
            @Override public List<WorkspaceCategory> scan(Path path, EngineType engine) throws IOException {
                calls.add(path);
                if (path.equals(roots.get(0))) {
                    started.countDown();
                    for (;;) {
                        try { release.await(5, TimeUnit.SECONDS); break; }
                        catch (InterruptedException ignored) {
                            // Simulate a filesystem read that does not return on cancellation.
                        }
                    }
                }
                return super.scan(path, engine);
            }
        };
        var picker = fx(() -> new FilePickerController(view, state, scanner));
        fx(() -> { picker.loadDirectory(roots.get(0)); return null; });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        try {
            fx(() -> {
                picker.loadDirectory(roots.get(1));
                picker.loadDirectory(roots.get(2));
                assertTrue(state.isScanning());
                assertTrue(view.getProcessAllButton().isDisabled());
                assertFalse(view.getInputBrowse().isDisabled());
                return null;
            });
        } finally { release.countDown(); }
        waitFor(() -> !state.isScanning());
        assertEquals(List.of(roots.get(0), roots.get(2)), calls);
        fx(() -> {
            assertEquals(roots.get(2).resolve("c.waz"), state.getCategories().get(0).getBinaryFiles().get(0));
            view.getOutputField().setText(temp.toString());
            view.getOutputField().fireEvent(new ActionEvent());
            view.getReloadButton().fire();
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertEquals(temp, state.getOutputDirectory().get());
            view.getOutputField().setText("");
            assertTrue(button("Parse all").isDisabled());
            view.getOutputField().fireEvent(new ActionEvent());
            assertTrue(view.getProcessAllButton().isDisabled());
            view.getOutputField().setText(temp.toString());
            view.getOutputField().fireEvent(new ActionEvent());
            view.getInputField().setText(temp.resolve("missing-input").toString());
            view.getInputField().fireEvent(new ActionEvent());
            assertTrue(view.getProcessAllButton().isDisabled());
            view.getInputField().setText(roots.get(2).toString());
            view.getInputField().fireEvent(new ActionEvent());
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertFalse(view.getProcessAllButton().isDisabled());
            return null;
        });
    }

    @Test void cancelledRunAndFactoryFailureAreRecoverable() throws Exception {
        Files.createFile(temp.resolve("a.waz"));
        scan(temp, EngineType.BSDX);
        var calls = new AtomicInteger();
        fx(() -> {
            new ActionButtonController(view, state, new BranchGridController(view, state), e -> {
                calls.incrementAndGet();
                throw new IllegalStateException("factory refused");
            }) {
                @Override protected boolean confirmRunAll(int operations, int categories) { return false; }
            }.bind();
            view.getProcessAllButton().fire();
            assertFalse(state.isBusy());
            assertEquals(0, calls.get());
            view.getTree().getSelectionModel().select(view.getTree().getRoot().getChildren().get(0));
            view.getActionButton().fire();
            assertTrue(state.isBusy());
            assertTrue(view.getReloadButton().isDisabled());
            assertTrue(view.getEngineSelector().isDisabled());
            assertTrue(view.getInputField().isDisabled());
            return null;
        });
        waitFor(() -> !state.isBusy());
        assertEquals(1, calls.get());
        fx(() -> {
            assertEquals(0, view.getProgressBar().getProgress());
            assertTrue(view.getStatusLabel().getText().contains("factory refused"));
            assertFalse(view.getProcessAllButton().isDisabled());
            assertFalse(view.getEngineSelector().isDisabled());
            return null;
        });
    }

    @Test void closingAnActiveWindowInterruptsWorkAndNeverExecutesTheNextFile() throws Exception {
        for (var file : List.of("a.waz", "b.waz")) Files.createFile(temp.resolve(file));
        scan(temp, EngineType.BSDX);
        var calls = new AtomicInteger();
        var entered = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var fake = new BinaryEngineAdapter() {
            @Override public Set<String> supportedParseExtensions() { return Set.of("waz"); }
            @Override public Set<String> supportedGenerateExtensions() { return Set.of(); }
            @Override public Path parse(Path input, Path output, String charset) throws IOException {
                calls.incrementAndGet();
                entered.countDown();
                try { Thread.sleep(5000); }
                catch (InterruptedException interrupted) { stopped.countDown(); throw new IOException(interrupted); }
                return input;
            }
            @Override public Path generate(Path input, Path output, String charset) {
                throw new AssertionError("Unexpected generation");
            }
        };
        fx(() -> {
            new ActionButtonController(view, state, new BranchGridController(view, state), e -> fake).bind();
            view.getTree().getSelectionModel().select(view.getTree().getRoot().getChildren().get(0));
            view.getActionButton().fire();
            return null;
        });
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        String oldLog = fx(() -> {
            state.close();
            assertFalse(state.isBusy());
            assertTrue(view.getInputBrowse().isDisabled());
            assertTrue(view.getActionButton().isDisabled());
            return view.getLogArea().getText();
        });
        assertTrue(stopped.await(5, TimeUnit.SECONDS));
        assertEquals(1, calls.get());
        assertEquals(oldLog, fx(() -> view.getLogArea().getText()));
    }

    @Test void largeTreeBuildsFileNodesOnlyOnFirstExpandAndHighlightsTheSelectedCard() throws Exception {
        var files = java.util.stream.IntStream.range(0, 10000).mapToObj(i -> temp.resolve(i + ".waz")).toList();
        var group = WorkspaceCategory.builder().title("WAZ files").id("waz").extension("waz")
                .canParse(true).canGenerate(true).binaryFiles(files).build();
        var scanner = new DirectoryScanner() {
            @Override public List<WorkspaceCategory> scan(Path path, EngineType engine) { return List.of(group); }
        };
        fx(() -> { new FilePickerController(view, state, scanner).loadDirectory(temp); return null; });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            var tree = view.getTree();
            var category = tree.getRoot().getChildren().get(0);
            var binary = category.getChildren().get(0);
            assertFalse(binary.isExpanded());
            assertTrue(binary.getChildren().size() <= 1, "Do not allocate 10,000 collapsed TreeItems");
            assertEquals(10000, list(".binary-files").getItems().size());
            binary.setExpanded(true);
            assertEquals(10000, binary.getChildren().size());
            binary.setExpanded(false);
            binary.setExpanded(true);
            assertEquals(10000, binary.getChildren().size());
            var active = javafx.css.PseudoClass.getPseudoClass("active");
            var card = view.getBranchGrid().lookup(".branch-card");
            tree.getSelectionModel().select(binary);
            assertTrue(card.getPseudoClassStates().contains(active));
            tree.getSelectionModel().select(tree.getRoot());
            assertFalse(card.getPseudoClassStates().contains(active));
            assertTrue(view.getActionButton().isDisabled());
            return null;
        });
    }
    @Test void browseDropAndEmptyScanReflectAcceptedDirectoriesOnly() throws Exception {
        var src = Files.createDirectory(temp.resolve("src"));
        var out = Files.createDirectory(temp.resolve("out"));
        var empty = Files.createDirectory(temp.resolve("empty"));
        var file = Files.createFile(src.resolve("one.spm"));
        var choices = new java.util.ArrayDeque<>(List.of(src, out));
        var picker = fx(() -> new FilePickerController(view, state, new DirectoryScanner()) {
            @Override protected Path chooseDirectory(String title, String previous) { return choices.poll(); }
        });
        var drag = fx(() -> new com.giga.nexas.controller.DragAndDropController(view, picker) {
            boolean drop(Path... inputs) {
                return acceptDrop(java.util.Arrays.stream(inputs).map(Path::toFile).toList());
            }
        });
        fx(() -> {
            picker.setup();
            view.getInputBrowse().fire();
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertEquals(src, state.getInputDirectory().get());
            view.getOutputBrowse().fire();
            assertEquals(out, state.getOutputDirectory().get());
            view.getInputBrowse().fire();
            assertEquals(src, state.getInputDirectory().get());
            assertFalse(drag.drop());
            assertFalse(drag.drop(file));
            assertFalse(drag.drop(src, out));
            assertTrue(drag.drop(empty));
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertTrue(view.getTreeSummaryLabel().getText().contains("No supported files"));
            assertTrue(view.getProcessAllButton().isDisabled());
            assertTrue(drag.drop(out));
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertEquals(out, view.getTree().getRoot().getValue().getFilePath());
            assertFalse(view.getStatusLabel().getText().contains("Scanning"));
            state.close();
            assertFalse(drag.drop(src));
            return null;
        });
    }

    @Test void logCopiesSelectionOrAllAndDisablesEmptyActions() throws Exception {
        fx(() -> {
            var copied = new java.util.ArrayList<String>();
            new com.giga.nexas.controller.LogContextMenuController(view) {
                @Override protected void copyText(String value) { copied.add(value); }
            }.setup();
            var log = view.getLogArea();
            var commands = log.getContextMenu().getItems();
            log.setText("first second");
            commands.get(0).fire();
            log.selectRange(6, 12);
            commands.get(0).fire();
            assertEquals(List.of("first second", "second"), copied);
            commands.get(1).fire();
            assertEquals("", log.getText());
            assertTrue(commands.get(0).isDisable());
            assertTrue(commands.get(1).isDisable());
            return null;
        });
    }

    @Test void treeContextOpensOnlyRealBsdxScriptsAndRejectsStaleEntries() throws Exception {
        Path script = Files.createFile(temp.resolve("event.BIN"));
        Files.createFile(temp.resolve("__GLOBAL.bin"));
        Files.createFile(temp.resolve("__GLOBAL.bin.json"));
        scan(temp, EngineType.BSDX);
        fx(() -> {
            var opened = new java.util.ArrayList<Path>();
            new com.giga.nexas.controller.TreeContextMenuController(view, state) {
                @Override protected void openPseudoEditor(Path file) { opened.add(file); }
            }.setup();
            var tree = view.getTree();
            var category = tree.getRoot().getChildren().get(0);
            var binary = category.getChildren().get(0);
            binary.setExpanded(true);
            var json = category.getChildren().get(1);
            json.setExpanded(true);
            tree.getSelectionModel().select(json.getChildren().get(0));
            assertTrue(view.getActionButton().isDisabled());
            assertTrue(button("Generate all").isDisabled());
            var cell = tree.getCellFactory().call(tree);
            cell.updateTreeView(tree);
            for (var item : binary.getChildren()) {
                cell.updateIndex(tree.getRow(item));
                if (!item.getValue().getFilePath().equals(script)) {
                    assertNull(cell.getContextMenu());
                } else {
                    var itemAction = cell.getContextMenu().getItems().get(0);
                    itemAction.fire();
                    state.getInputCommitted().set(false);
                    itemAction.fire();
                    state.getInputCommitted().set(true);
                }
            }
            assertEquals(List.of(script), opened);
            return null;
        });
    }
    @Test void confirmedRunAllPreservesEditedJsonAndSkipsUnsupportedFilesAcrossGroups() throws Exception {
        Path sample = Path.of("src/main/resources/game/bsdx/dat/BQRare.dat");
        Path input = Files.copy(sample, temp.resolve("BQRare.dat"));
        Path json = BinaryEngineFactory.create(EngineType.BSDX).parse(input, temp, "windows-31j");
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var edit = mapper.readTree(json.toFile());
        ((com.fasterxml.jackson.databind.node.ArrayNode) edit.get("data").get(0)).set(0, mapper.getNodeFactory().numberNode(111));
        String text = edit.toString();
        Files.writeString(json, text);
        Files.writeString(temp.resolve("__GLOBAL.bin.json"), "{}");
        Files.copy(Path.of("src/main/resources/game/bsdx/grp/MekaGroup.grp"), temp.resolve("MekaGroup.grp"));
        scan(temp, EngineType.BSDX);
        fx(() -> {
            new ActionButtonController(view, state, new BranchGridController(view, state), BinaryEngineFactory::create) {
                @Override protected boolean confirmRunAll(int operations, int categories) {
                    assertEquals(3, operations);
                    assertEquals(2, categories);
                    return true;
                }
            }.bind();
            view.getProcessAllButton().fire();
            return null;
        });
        waitFor(() -> !state.isBusy());
        assertEquals(-1L, Files.mismatch(sample, input));
        assertEquals(text, Files.readString(json));
        assertNotEquals(-1L, Files.mismatch(input, temp.resolve("generated/BQRare.dat")));
        assertTrue(Files.exists(temp.resolve("parsed/BQRare.dat.json")));
        assertTrue(Files.exists(temp.resolve("MekaGroup.grp.json")));
        assertFalse(Files.exists(temp.resolve("__GLOBAL.bin")));
        assertEquals("3 converted", fx(() -> view.getProgressLabel().getText()));
    }

    @Test void pressingEnterCanRetryAScanAndAVetoKeepsThePreviousPaths() throws Exception {
        var next = Files.createDirectory(temp.resolve("next"));
        Files.createFile(temp.resolve("ready.waz"));
        var scanner = new DirectoryScanner() {
            @Override public List<WorkspaceCategory> scan(Path path, EngineType engine) throws IOException {
                throw new IOException("transient read failure");
            }
        };
        fx(() -> { new FilePickerController(view, state, scanner).loadDirectory(temp); return null; });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertTrue(view.getStatusLabel().getText().contains("transient read failure"));
            assertTrue(view.getProcessAllButton().isDisabled());
            view.getInputField().fireEvent(new ActionEvent());
            assertTrue(state.isScanning());
            return null;
        });
        waitFor(() -> !state.isScanning());
        fx(() -> {
            assertFalse(view.getProcessAllButton().isDisabled());
            state.getInputDirectory().addListener((obs, previous, now) -> {
                if (next.equals(now)) state.getInputDirectory().set(previous);
            });
            view.getInputField().setText(next.toString());
            view.getInputField().fireEvent(new ActionEvent());
            assertFalse(state.isScanning());
            assertEquals(temp.toString(), view.getInputField().getText());
            assertEquals(temp.toString(), view.getOutputField().getText());
            assertFalse(view.getProcessAllButton().isDisabled());
            return null;
        });
    }
}
