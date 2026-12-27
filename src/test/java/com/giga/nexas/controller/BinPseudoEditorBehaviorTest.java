package com.giga.nexas.controller;

import com.giga.nexas.UiTheme;
import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises actual FXML actions without opening a native window or writing to the game. */
class BinPseudoEditorBehaviorTest {
    private static final String ENCODING = "windows-31j";
    @TempDir Path temp;

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException started) {
            // The desktop test suite shares a single toolkit.
        }
    }

    private static void runFx(Runnable action) throws Exception {
        FutureTask<Void> task = new FutureTask<>(action, null);
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private Path script() throws Exception {
        Bin bin = new Bin();
        List<Bin.Instruction> code = new ArrayList<>();
        for (int entry : List.of(1, 2, 3)) {
            Bin.Instruction instruction = new Bin.Instruction();
            instruction.setOpcodeNum(27);
            instruction.setOperandNum(entry);
            code.add(instruction);
        }
        bin.setInstructions(code);
        Path path = temp.resolve("sample.bin");
        new BinGenerator().generate(path.toString(), bin, ENCODING);
        return path;
    }

    private static KeyEvent key(KeyCode key, boolean ctrl, boolean shift) {
        return new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, shift, ctrl, false, false);
    }

    @Test
    void keyboardFindWrapsPreservesQueriesAndReindexesAfterEditing() throws Exception {
        Path path = script();
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null);
            var view = handle.root();
            var scene = new Scene(view, 1000, 700);
            var text = (TextArea) view.lookup("#pseudoArea");
            var query = (TextField) view.lookup("#searchField");
            var matches = (Label) view.lookup("#searchStatusLabel");
            text.selectRange(0, 5);
            text.fireEvent(key(KeyCode.F, true, false));
            assertEquals(query, scene.getFocusOwner());
            assertEquals("entry", query.getText());
            query.setText("ENTRY");
            text.positionCaret(0);
            text.fireEvent(key(KeyCode.F3, false, false));
            assertEquals("1 / 3", matches.getText());
            text.fireEvent(key(KeyCode.F3, false, true));
            assertEquals("3 / 3", matches.getText());
            ((RadioButton) view.lookup("#asmModeButton")).fire();
            assertEquals("", query.getText());
            query.setText("start");
            ((RadioButton) view.lookup("#pseudoModeButton")).fire();
            assertEquals("ENTRY", query.getText());
            assertEquals("entry", text.getSelectedText());
            text.replaceSelection("test");
            assertEquals("2 matches", matches.getText());
            ((Button) view.lookup("#searchNextButton")).fire();
            assertEquals("1 / 2", matches.getText());
            assertEquals("entry", text.getSelectedText());
            query.setText("Nothing like this");
            assertEquals("0 matches", matches.getText());
            assertTrue(view.lookup("#searchNextButton").isDisabled());
            assertTrue(view.lookup("#searchPreviousButton").isDisabled());
            query.clear();
            assertEquals("", matches.getText());
        });
    }

    @Test
    void editingThenUndoRestoresCleanStatus() throws Exception {
        Path path = script();
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            text.appendText("marker 5\n");
            assertTrue(handle.controller().hasUnsavedChanges());
            text.undo();
            assertFalse(handle.controller().hasUnsavedChanges());
        });
    }

    private static final class Prompts extends BinEditorDialogs {
        Decision next = Decision.CANCEL;
        final List<String> shown = new ArrayList<>();
        final List<String> errors = new ArrayList<>();

        @Override
        Decision confirm(javafx.stage.Window owner, String name, String action) {
            shown.add(action);
            return next;
        }

        @Override
        void error(javafx.stage.Window owner, String header, String message) {
            errors.add(header + " " + message);
        }
    }

    @Test
    void bothDirectionsAndCloseRespectCancelDiscardAndFailedCompilation() throws Exception {
        Path path = script();
        byte[] source = Files.readAllBytes(path);
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null);
            var controller = handle.controller();
            var prompts = new Prompts();
            controller.setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            var asm = (RadioButton) handle.root().lookup("#asmModeButton");
            var pseudo = (RadioButton) handle.root().lookup("#pseudoModeButton");
            String original = text.getText();
            text.setText("entry ???");
            asm.fire();
            assertTrue(pseudo.isSelected());
            assertEquals("entry ???", text.getText());
            assertFalse(controller.canClose());
            prompts.next = BinEditorDialogs.Decision.COMPILE;
            asm.fire();
            assertTrue(pseudo.isSelected());
            assertTrue(controller.hasUnsavedChanges());
            assertEquals("entry ???", text.getText());
            assertFalse(controller.canClose());
            assertEquals(2, prompts.errors.size());
            prompts.next = BinEditorDialogs.Decision.DISCARD;
            asm.fire();
            assertTrue(asm.isSelected());
            assertFalse(controller.hasUnsavedChanges());
            assertFalse(text.getText().contains("???"));
            text.setText("broken");
            prompts.next = BinEditorDialogs.Decision.CANCEL;
            pseudo.fire();
            assertEquals("broken", text.getText());
            assertTrue(asm.isSelected());
            prompts.next = BinEditorDialogs.Decision.DISCARD;
            assertTrue(controller.canClose());
            pseudo.fire();
            assertTrue(pseudo.isSelected());
            assertEquals(original, text.getText());
            assertFalse(controller.hasUnsavedChanges());
            assertTrue(controller.canClose());
            assertEquals(8, prompts.shown.size());
        });
        assertArrayEquals(source, Files.readAllBytes(path));
    }

    @Test
    void reloadDoesNotDiscardDraftOnCancelOrMissingSource() throws Exception {
        Path path = script();
        AtomicReference<Path> read = new AtomicReference<>(path);
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("sample.bin", read::get, () -> path,
                    ENCODING, null, null);
            var prompts = new Prompts();
            var controller = handle.controller();
            controller.setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            var reload = (Button) handle.root().lookup("#reloadButton");
            String original = text.getText();
            text.setText("entry 20");
            reload.fire();
            assertEquals("entry 20", text.getText());
            prompts.next = BinEditorDialogs.Decision.DISCARD;
            read.set(temp.resolve("unavailable.bin"));
            reload.fire();
            assertEquals("entry 20", text.getText());
            assertTrue(controller.hasUnsavedChanges());
            assertEquals(1, prompts.errors.size());
            assertEquals(path, controller.getLoadedPath());
            read.set(path);
            reload.fire();
            assertEquals(original, text.getText());
            assertFalse(controller.hasUnsavedChanges());
            assertEquals(3, prompts.shown.size());
        });
    }

    @Test
    void compileValidatesBeforeCheckoutAndReadsBackTheWrittenOverlay() throws Exception {
        Path source = script();
        byte[] original = Files.readAllBytes(source);
        Path output = Files.createDirectory(temp.resolve("mod")).resolve("overlay.bin");
        AtomicInteger checkouts = new AtomicInteger();
        AtomicInteger callbacks = new AtomicInteger();
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("sample.bin", () -> source, () -> {
                checkouts.incrementAndGet();
                return output;
            }, ENCODING, null, callbacks::incrementAndGet);
            var controller = handle.controller();
            var prompts = new Prompts();
            controller.setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            text.setText("entry ?");
            assertFalse(controller.compileCurrentDocument());
            assertEquals(0, checkouts.get());
            assertEquals(0, callbacks.get());
            assertFalse(Files.exists(output));
            text.setText("entry 42");
            prompts.next = BinEditorDialogs.Decision.COMPILE;
            ((RadioButton) handle.root().lookup("#asmModeButton")).fire();
            assertEquals(output, controller.getLoadedPath());
            assertFalse(controller.hasUnsavedChanges());
            assertTrue(text.getText().contains("42"));
            text.setText("27 84");
            text.fireEvent(key(KeyCode.S, true, false));
            assertFalse(controller.hasUnsavedChanges());
            assertEquals(2, checkouts.get());
            assertEquals(2, callbacks.get());
            ((RadioButton) handle.root().lookup("#pseudoModeButton")).fire();
            assertEquals("entry 84", text.getText().strip());
            assertTrue(((Label) handle.root().lookup("#fileLabel")).getText().contains("[MOD]"));
        });
        assertArrayEquals(original, Files.readAllBytes(source));
        assertEquals(84, java.nio.ByteBuffer.wrap(Files.readAllBytes(output)).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(12));
        try (var files = Files.list(output.getParent())) {
            assertEquals(List.of(output), files.toList());
        }
    }

    @Test
    void outputFailureCannotClearTheDraftOrAdvanceTheMode() throws Exception {
        Path source = script();
        var output = Files.createDirectory(temp.resolve("write-error.bin"));
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("sample.bin", () -> source, () -> output,
                    ENCODING, null, () -> fail("A failed write may not refresh the workspace"));
            var prompts = new Prompts();
            prompts.next = BinEditorDialogs.Decision.COMPILE;
            handle.controller().setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            text.setText("entry 9");
            ((RadioButton) handle.root().lookup("#asmModeButton")).fire();
            assertEquals(1, prompts.errors.size());
            assertEquals("entry 9", text.getText());
            assertTrue(handle.controller().hasUnsavedChanges());
            assertTrue(((RadioButton) handle.root().lookup("#pseudoModeButton")).isSelected());
            assertEquals(source, handle.controller().getLoadedPath());
        });
        assertTrue(Files.isDirectory(output));
        try (var files = Files.list(temp)) {
            assertEquals(2, files.count());
        }
    }

    @Test
    void standaloneF7FollowsThePaletteWithoutReplacingTheTextControl() throws Exception {
        Path source = script();
        runFx(() -> {
            var view = BinPseudoEditorController.createEmbeddedEditor(source, ENCODING, null).root();
            new Scene(view, 1000, 700);
            var dark = PseudoClass.getPseudoClass("dark");
            var text = (TextArea) view.lookup("#pseudoArea");
            assertFalse(view.getPseudoClassStates().contains(dark));
            text.fireEvent(key(KeyCode.F7, false, false));
            assertTrue(view.getPseudoClassStates().contains(dark));
            text.fireEvent(key(KeyCode.F7, false, false));
            assertFalse(view.getPseudoClassStates().contains(dark));
            assertSame(text, view.lookup("#pseudoArea"));
        });
    }

    @Test
    void embeddedCompactLayoutInheritsHostPaletteAndReportsPosition() throws Exception {
        Path source = script();
        runFx(() -> {
            var editor = BinPseudoEditorController.createEmbeddedEditor(source, ENCODING, null).root();
            var host = new StackPane(editor);
            var scene = new Scene(host, 410, 360);
            scene.getStylesheets().add(getClass().getResource("/stage/base.css").toExternalForm());
            UiTheme.forOwner(null).follow(host);
            host.applyCss();
            host.layout();
            var text = (TextArea) editor.lookup("#pseudoArea");
            var position = (Label) editor.lookup("#positionLabel");
            var content = (Region) text.lookup(".content");
            var next = (Button) editor.lookup("#searchNextButton");
            assertEquals(Color.WHITE, content.getBackground().getFills().get(0).getFill());
            assertTrue(next.localToScene(next.getBoundsInLocal()).getMaxX() <= scene.getWidth());
            assertTrue(text.getHeight() >= 180);
            assertTrue(position.getText().contains("Ln 1"));
            text.positionCaret(text.getText().indexOf("entry 2") + 2);
            assertTrue(position.getText().contains("Ln 2   Col 3"));
            text.fireEvent(key(KeyCode.F7, false, false));
            host.applyCss();
            host.layout();
            assertTrue(host.getPseudoClassStates().contains(PseudoClass.getPseudoClass("dark")));
            assertNotEquals(Color.WHITE, content.getBackground().getFills().get(0).getFill());
            text.fireEvent(key(KeyCode.F7, false, false));
            host.applyCss();
            assertEquals(Color.WHITE, content.getBackground().getFills().get(0).getFill());
        });
    }

    @Test
    void readBackRejectsLossyStringsWithoutReplacingTheOriginal() throws Exception {
        var bin = new Bin();
        List<Bin.Instruction> code = new ArrayList<>();
        int[][] operations = {{27, 1}, {0, 0}, {5, 1}, {0, 13}, {5, 0}, {7, (2 << 16) | 375}};
        for (int[] pair : operations) {
            var instruction = new Bin.Instruction();
            instruction.setOpcodeNum(pair[0]);
            instruction.setOperandNum(pair[1]);
            code.add(instruction);
        }
        bin.setInstructions(code);
        bin.setStringTable(List.of("stage_start"));
        Path source = temp.resolve("sample.bin");
        new BinGenerator().generate(source.toString(), bin, ENCODING);
        byte[] before = Files.readAllBytes(source);
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor(source, ENCODING, null);
            var prompts = new Prompts();
            handle.controller().setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            String draft = text.getText().replace("stage_start", "test\uD83D\uDE00");
            text.setText(draft);
            assertTrue(draft.contains("test"));
            assertFalse(handle.controller().compileCurrentDocument());
            assertEquals(1, prompts.errors.size());
            assertTrue(handle.controller().hasUnsavedChanges());
            assertEquals(draft, text.getText());
        });
        assertArrayEquals(before, Files.readAllBytes(source));
        try (var files = Files.list(temp)) {
            assertEquals(List.of(source), files.toList());
        }
    }

    @Test
    void hell801ChangesOnlyTheLoadReleaseAndDeploymentIdThroughTheActualEditor() throws Exception {
        Path folder = Path.of("src/main/resources/game/bsdx/bin");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(folder));
        Path script;
        try (var files = Files.list(folder)) {
            script = files.filter(p -> p.getFileName().toString().startsWith("Hell801")
                    && p.getFileName().toString().endsWith(".bin")).findFirst().orElse(null);
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(script != null);
        Path output = temp.resolve("edited.bin");
        Path assembly = temp.resolve("assembly.bin");
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor("Hell801.bin", () -> script, () -> output,
                    ENCODING, null, null);
            var prompts = new Prompts();
            handle.controller().setDialogs(prompts);
            var text = (TextArea) handle.root().lookup("#pseudoArea");
            var asm = (RadioButton) handle.root().lookup("#asmModeButton");
            var pseudo = (RadioButton) handle.root().lookup("#pseudoModeButton");
            var strict = BinPseudoEditorController.createEmbeddedEditor("Hell801.bin", () -> script, () -> assembly,
                    ENCODING, null, null);
            strict.controller().setDialogs(prompts);
            ((RadioButton) strict.root().lookup("#asmModeButton")).fire();
            assertTrue(strict.controller().compileCurrentDocument(), prompts.errors::toString);

            String initial = text.getText();
            for (int i = 0; i < 10; i++) {
                asm.fire();
                assertNotEquals(initial, text.getText());
                pseudo.fire();
                assertEquals(initial, text.getText());
            }
            text.setText(initial.replaceFirst("LoadMek\\(0, 127", "LoadMek(25, 127")
                    .replaceFirst("EraseMek\\(0, 127", "EraseMek(25, 127")
                    .replaceFirst("InitDeployMek\\(1, 2, 0, 10", "InitDeployMek(1, 2, 25, 10"));
            ((Button) handle.root().lookup("#compileButton")).fire();
            assertTrue(prompts.errors.isEmpty(), prompts.errors::toString);
            assertEquals(output, handle.controller().getLoadedPath());
            assertFalse(handle.controller().hasUnsavedChanges());
            assertTrue(text.getText().contains("EraseMek(25, 127"));
        });
        byte[] expected = Files.readAllBytes(script);
        assertArrayEquals(expected, Files.readAllBytes(assembly));
        for (int offset : List.of(28, 540, 1428)) {
            assertEquals(0, expected[offset]);
            expected[offset] = 25;
        }
        assertArrayEquals(expected, Files.readAllBytes(output));
    }

    @Test
    void functionHelpUsesEnglishAndCanonicalCallIdsEvenForAliasedResearchRows() {
        int count = 0;
        for (var operand : Operand.values()) {
            var entry = BinEditorHelp.lookup(operand.name());
            if (entry == null) continue;
            count++;
            String help = BinEditorHelp.describe(entry);
            assertTrue(help.contains("CALL " + operand.code + " "), help);
            String args = help.substring(help.indexOf('(') + 1, help.indexOf(')'));
            int arity = args.isEmpty() ? 0 : args.split(", ").length;
            assertTrue(help.contains(arity + (arity == 1 ? " parameter\n" : " parameters\n")), help);
            assertFalse(help.codePoints().anyMatch(ch -> Character.UnicodeScript.of(ch)
                    == Character.UnicodeScript.HAN), help);
        }
        assertTrue(count >= 80, "Missing operand help records");
        assertNull(BinEditorHelp.lookup("entry 2\nentry 3"));
        assertNull(BinEditorHelp.lookup("unknown_doc_token"));
        assertTrue(BinEditorHelp.describe(BinEditorHelp.lookup("syscall EraseMek(3, 127, 0, -1)"))
                .contains("Release"));
        assertTrue(BinEditorHelp.describe(BinEditorHelp.lookup("call SetMekLockPriority"))
                .contains("3 parameters"));
    }

    @Test
    void commandHintsRemainAccessibleAndAppearOnFirstHover() throws Exception {
        Path path = script();
        runFx(() -> {
            var root = BinPseudoEditorController.createEmbeddedEditor(path, ENCODING, null).root();
            for (String id : List.of("#pseudoModeButton", "#asmModeButton", "#compileButton",
                    "#reloadButton", "#searchPreviousButton", "#searchNextButton")) {
                var control = (javafx.scene.control.Control) root.lookup(id);
                assertNotNull(control.getAccessibleHelp(), id);
                control.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_ENTERED,
                        0, 0, 0, 0, javafx.scene.input.MouseButton.NONE, 0,
                        false, false, false, false, false, false, false, false, false, false, null));
                assertNotNull(control.getTooltip(), id);
                assertEquals(control.getAccessibleHelp(), control.getTooltip().getText(), id);
            }
        });
    }

    @Test
    void laidOutModesKeepIndependentScrollSelectionsAndSearchAfterThemeChanges() throws Exception {
        Path script = Path.of("src/main/resources/game/bsdx/bin/Hell100：ノイ.bin");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(script));
        runFx(() -> {
            var handle = BinPseudoEditorController.createEmbeddedEditor(script, ENCODING, null);
            var view = handle.root();
            new Scene(view, 650, 400);
            view.applyCss();
            view.layout();
            var text = (TextArea) view.lookup("#pseudoArea");
            var query = (TextField) view.lookup("#searchField");
            var pseudo = (RadioButton) view.lookup("#pseudoModeButton");
            var asm = (RadioButton) view.lookup("#asmModeButton");
            query.setText("marker");
            int marker = text.getText().indexOf("marker", 500);
            text.selectRange(marker, marker + 6);
            text.setScrollTop(420);
            view.layout();
            double pseudoScroll = text.getScrollTop();
            assertTrue(pseudoScroll > 0);
            asm.fire();
            view.applyCss();
            view.layout();
            query.setText("CALL");
            int call = text.getText().indexOf("CALL", 2000);
            text.selectRange(call + 4, call);
            text.setScrollTop(1200);
            view.layout();
            double assemblyScroll = text.getScrollTop();
            assertTrue(assemblyScroll > pseudoScroll);

            for (int i = 0; i < 3; i++) {
                text.fireEvent(key(KeyCode.F7, false, false));
                pseudo.fire();
                view.applyCss();
                view.layout();
                assertEquals("marker", query.getText());
                assertEquals("marker", text.getSelectedText());
                assertEquals(marker, text.getAnchor());
                assertEquals(pseudoScroll, text.getScrollTop(), 1);
                asm.fire();
                view.applyCss();
                view.layout();
                assertEquals("CALL", query.getText());
                assertEquals("CALL", text.getSelectedText());
                assertEquals(call, text.getCaretPosition());
                assertEquals(assemblyScroll, text.getScrollTop(), 1);
                assertFalse(handle.controller().hasUnsavedChanges());
            }
        });
    }
}
