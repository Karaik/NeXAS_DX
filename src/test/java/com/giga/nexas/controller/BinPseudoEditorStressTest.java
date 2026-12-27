package com.giga.nexas.controller;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Stress the JavaFX controls and lifecycle without displaying windows or generating game resources. */
class BinPseudoEditorStressTest {
    private static final String ENCODING = "windows-31j";
    @TempDir Path temp;

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException started) {
            // The test suite shares one JavaFX toolkit.
        }
    }

    private static void runFx(Runnable action) throws Exception {
        FutureTask<Void> task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(45, TimeUnit.SECONDS);
    }

    private Path script() throws Exception {
        // One START instruction, no strings, properties or constant tables.
        return Files.write(temp.resolve("stress.bin"), ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0).putInt(1).putInt(27).putInt(7).array());
    }

    private static final class Prompts extends BinEditorDialogs {
        Decision next = Decision.CANCEL;
        int requests;
        int errors;

        @Override
        Decision confirm(Window owner, String name, String action) {
            requests++;
            return next;
        }

        @Override
        void error(Window owner, String header, String message) {
            errors++;
        }
    }

    @Test
    void largeMixedCaseSearchWrapsAndInvalidatesOnlyAfterEdits() throws Exception {
        var path = script();
        String script = "entry 1\nMaRker 13\n".repeat(32_768);
        runFx(() -> {
            var view = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null).root();
            var text = (TextArea) view.lookup("#pseudoArea");
            var query = (TextField) view.lookup("#searchField");
            var status = (Label) view.lookup("#searchStatusLabel");
            var previous = (Button) view.lookup("#searchPreviousButton");
            var next = (Button) view.lookup("#searchNextButton");
            text.setText(script);
            query.setText("marker");
            assertEquals("32768 matches", status.getText());
            for (int i = 0; i < 500; i++) {
                previous.fire();
                assertEquals("32768 / 32768", status.getText());
                assertEquals("MaRker", text.getSelectedText());
                next.fire();
                assertEquals("1 / 32768", status.getText());
            }
            text.replaceSelection("updated");
            assertEquals("32767 matches", status.getText());
            query.setText("updated");
            next.fire();
            assertEquals("1 / 1", status.getText());
            assertEquals("updated", text.getSelectedText());
            text.clear();
            assertEquals("0 matches", status.getText());
            previous.fire();
            assertEquals("", text.getSelectedText());
        });
    }

    @Test
    void repeatedCanceledReloadCloseAndCompilationFailuresKeepDraftSelectionAndDisk() throws Exception {
        var path = script();
        byte[] before = Files.readAllBytes(path);
        var input = new AtomicReference<>(path);
        var writes = new AtomicInteger();
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("stress.bin", input::get, () -> {
                writes.incrementAndGet();
                throw new IllegalStateException("Output is unavailable");
            }, ENCODING, null, () -> fail("Unexpected successful compile"));
            var prompts = new Prompts();
            var controller = handle.controller();
            controller.setDialogs(prompts);
            var view = handle.root();
            var text = (TextArea) view.lookup("#pseudoArea");
            var reload = (Button) view.lookup("#reloadButton");
            var pseudo = (RadioButton) view.lookup("#pseudoModeButton");
            var asm = (RadioButton) view.lookup("#asmModeButton");
            for (int i = 1; i <= 50; i++) {
                String draft = "entry " + (i % 2 == 0 ? "?" : i + 100);
                text.setText(draft);
                text.selectRange(0, 5);
                prompts.next = BinEditorDialogs.Decision.CANCEL;
                reload.fire();
                assertFalse(controller.canClose());
                prompts.next = BinEditorDialogs.Decision.COMPILE;
                asm.fire();
                assertFalse(controller.canClose());
                prompts.next = BinEditorDialogs.Decision.DISCARD;
                input.set(temp.resolve("missing.bin"));
                reload.fire();
                assertTrue(pseudo.isSelected());
                assertFalse(asm.isSelected());
                assertTrue(controller.hasUnsavedChanges());
                assertEquals(draft, text.getText());
                assertEquals("entry", text.getSelectedText());
                assertEquals(path, controller.getLoadedPath());
            }
            assertEquals(50, writes.get());
            assertEquals(150, prompts.errors);
            assertEquals(250, prompts.requests);
            input.set(path);
            reload.fire();
            assertEquals("entry 7", text.getText().strip());
            assertFalse(controller.hasUnsavedChanges());
        });
        assertArrayEquals(before, Files.readAllBytes(path));
    }

    @Test
    void hiddenOwnedWindowsLeaveTheRegistryAndDetachedEditorsLeaveTheScene() throws Exception {
        var path = script();
        var references = new java.util.ArrayList<WeakReference<?>>();
        runFx(() -> {
            var owner = new Stage();
            var host = new StackPane();
            owner.setScene(new Scene(host, 820, 540));
            var prompts = new Prompts();
            for (int i = 0; i < 30; i++) {
                var handle = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null);
                handle.controller().setDialogs(prompts);
                var child = new Stage();
                child.initOwner(owner);
                references.add(new WeakReference<>(child));
                references.add(new WeakReference<>(handle.controller()));
                handle.controller().bindStage(child, path);
                child.setScene(new Scene(handle.root(), 800, 500));
                // Fire real lifecycle events on the FX thread. No show() and no focus stealing.
                child.fireEvent(new WindowEvent(child, WindowEvent.WINDOW_SHOWN));
                ((TextArea) handle.root().lookup("#pseudoArea")).setText("entry ?");
                assertFalse(BinPseudoEditorController.canCloseOwnedBy(owner));
                var close = new WindowEvent(child, WindowEvent.WINDOW_CLOSE_REQUEST);
                child.fireEvent(close);
                assertTrue(close.isConsumed());
                assertEquals(2 * (i + 1), prompts.requests);
                child.fireEvent(new WindowEvent(child, WindowEvent.WINDOW_HIDDEN));
                assertTrue(BinPseudoEditorController.canCloseOwnedBy(owner));

                var embedded = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null);
                references.add(new WeakReference<>(embedded.controller()));
                host.getChildren().setAll(embedded.root());
                assertSame(owner.getScene(), embedded.root().getScene());
                host.getChildren().clear();
                assertNull(embedded.root().getParent());
                assertNull(embedded.root().getScene());
            }
        });
        // GC timing is environment-dependent. Registry and scene detachment are the mandatory checks.
        if (!Boolean.getBoolean("nexas.bin.checkReferences")) return;
        for (int attempt = 0; attempt < 4; attempt++) {
            runFx(() -> { });
            System.gc();
        }
        var retained = references.stream().map(WeakReference::get).filter(java.util.Objects::nonNull)
                .map(item -> item.getClass().getName()).toList();
        System.out.println("BIN weak-reference diagnostic " + references.size() + " tracked, " + retained.size() + " retained " + retained);
    }

    @Test
    void overlayRefreshFailureStopsTheSwitchAndReportsThatTheFileWasWritten() throws Exception {
        var path = script();
        var output = temp.resolve("mod").resolve("edited.bin");
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("stress.bin", () -> path, () -> output,
                    ENCODING, null, () -> { throw new IllegalStateException("Refresh failed"); });
            var prompts = new Prompts();
            prompts.next = BinEditorDialogs.Decision.COMPILE;
            handle.controller().setDialogs(prompts);
            var view = handle.root();
            var text = (TextArea) view.lookup("#pseudoArea");
            text.setText("entry 98");
            ((RadioButton) view.lookup("#asmModeButton")).fire();
            assertTrue(((RadioButton) view.lookup("#pseudoModeButton")).isSelected());
            assertEquals(1, prompts.errors);
            assertTrue(((Label) view.lookup("#statusLabel")).getText().contains("Saved the BIN script"));
            assertEquals(output, handle.controller().getLoadedPath());
            assertEquals("entry 98", text.getText().strip());
            assertFalse(handle.controller().hasUnsavedChanges());
        });
        assertEquals(98, ByteBuffer.wrap(Files.readAllBytes(output)).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
        assertEquals(7, ByteBuffer.wrap(Files.readAllBytes(path)).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
    }
}
