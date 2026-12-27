package com.giga.nexas.controller;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.dto.bsdx.bin.pseudo.recognizer.BsdxBinRecognizer;
import com.giga.nexas.dto.bsdx.bin.pseudo.renderer.BsdxBinRenderer;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class BinPseudoEditorSafetyTest {
    private static final String ENCODING = "windows-31j";
    @TempDir Path temp;

    @BeforeAll
    static void startFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException running) {
            // Shared test toolkit.
        }
    }

    @Test
    void twoEditorsCannotLoseAChangeEvenIfSizeAndTimestampAreRestored() throws Exception {
        Path source;
        try (var files = Files.list(Path.of("src/main/resources/game/bsdx/bin"))) {
            source = files.filter(p -> p.getFileName().toString().startsWith("Hell801") && p.toString().endsWith(".bin"))
                    .findFirst().orElseThrow();
        }
        Path working = Files.copy(source, temp.resolve("Hell801.bin"));
        var originalTime = Files.getLastModifiedTime(working);
        byte[] before = Files.readAllBytes(working);
        onFx(() -> {
            var first = new Editor(working, working);
            var second = new Editor(working, working);
            first.changeUnit(0, 25);
            second.changeUnit(0, 26);
            String draft = second.text.getText();
            second.text.selectRange(0, 5);
            String selection = second.text.getSelectedText();
            assertTrue(first.controller.compileCurrentDocument(), first.errors::toString);
            byte[] updated = Files.readAllBytes(working);
            assertEquals(before.length, updated.length);
            assertEquals(25, updated[28]);
            Files.setLastModifiedTime(working, originalTime);
            assertFalse(second.controller.compileCurrentDocument());
            assertEquals(0, second.writes.get());
            assertTrue(second.controller.hasUnsavedChanges());
            assertEquals(draft, second.text.getText());
            assertEquals(selection, second.text.getSelectedText());
            assertTrue(second.errors.get(0).contains("changed on disk"), second.errors::toString);
            assertArrayEquals(updated, Files.readAllBytes(working));

            assertTrue(second.controller.reloadAfterConfirmation());
            second.changeUnit(25, 26);
            assertTrue(second.controller.compileCurrentDocument(), second.errors::toString);
            assertEquals(26, Files.readAllBytes(working)[28]);
            return null;
        });
        assertArrayEquals(before, Files.readAllBytes(source));
        try (var files = Files.list(temp)) {
            assertEquals(List.of(working), files.toList());
        }
    }

    @Test
    void aDifferentExplicitDestinationBecomesTheNextRevisionAndTimestampOnlyChangesAreSafe() throws Exception {
        Path root = script("original");
        var before = Files.readAllBytes(root);
        Path output = Files.writeString(temp.resolve("output.bin"), "earlier export");
        onFx(() -> {
            var editor = new Editor(root, output);
            editor.text.setText("entry 31");
            assertTrue(editor.controller.compileCurrentDocument(), editor.errors::toString);
            assertEquals(output, editor.controller.getLoadedPath());
            Files.setLastModifiedTime(output, FileTime.fromMillis(1_600_000_000_000L));
            editor.text.setText("entry 32");
            assertTrue(editor.controller.compileCurrentDocument(), editor.errors::toString);
            assertEquals(2, editor.writes.get());
            assertTrue(editor.errors.isEmpty());
            assertEquals(32, parse(output).getInstructions().get(0).getOperandNum());
            return null;
        });
        assertArrayEquals(before, Files.readAllBytes(root));
    }

    @Test
    void deletingTheActiveFileDoesNotSilentlyRecreateIt() throws Exception {
        Path input = script("original");
        onFx(() -> {
            var editor = new Editor(input, input);
            editor.text.setText("entry 57");
            Files.delete(input);
            assertFalse(editor.controller.compileCurrentDocument());
            assertFalse(Files.exists(input));
            assertTrue(editor.controller.hasUnsavedChanges());
            assertEquals("entry 57", editor.text.getText());
            return null;
        });
    }

    @Test
    void quotedMarkersAndEscapedQuotesRoundTripAsStrings() throws Exception {
        var compiler = new BsdxBinRecognizer();
        for (String value : List.of("https://example.test/a//b", "文字 // IRHASH=face IR=11@27,999", "a \"//b\" c",
                "quoted \\\"// text", "trailing // slash\\", "two backslashes\\\\", "//")) {
            Path input = script(value);
            Bin original = parse(input);
            String lossless = new BsdxBinRenderer().renderPseudo(original);
            String visible = BinEditorSource.visible(lossless, "\n");
            assertTrue(visible.contains(quote(value)), visible);
            assertEquals(lossless, BinEditorSource.forCompile(visible, lossless));
            var rebuilt = compiler.compile(original, lossless);
            var output = temp.resolve("roundtrip.bin");
            new BinGenerator().generate(output.toString(), rebuilt, ENCODING);
            assertEquals(-1, Files.mismatch(input, output), value);

            String changed = value + " // changed";
            String edited = visible.replace(quote(value), quote(changed));
            var result = compiler.compile(original, BinEditorSource.forCompile(edited, lossless));
            assertTrue(result.getStringTable().contains(changed), value);
            String literal = quote(value);
            assertEquals(literal + "\n", BinEditorSource.visible(literal, "\n"));
            var standalone = compiler.compile(original, literal + " // user note");
            assertEquals(0, standalone.getInstructions().get(0).getOperandNum(), value);
        }
    }

    @Test
    void editedUrlInTheActualTextAreaIsSavedWithoutLeakingTheAnnotation() throws Exception {
        Path path = script("original");
        String next = "テスト // IRHASH=1 IR=0@27,123 and \"//\"";
        onFx(() -> {
            var editor = new Editor(path, path);
            editor.text.setText(editor.text.getText().replace(quote("original"), quote(next)));
            assertTrue(editor.controller.compileCurrentDocument(), editor.errors::toString);
            assertTrue(editor.text.getText().contains(quote(next)), editor.text::getText);
            assertEquals(editor.text.getText().indexOf("// IRHASH="), editor.text.getText().lastIndexOf("// IRHASH="));
            assertTrue(parse(path).getStringTable().contains(next));
            assertTrue(editor.controller.compileCurrentDocument(), editor.errors::toString);
            return null;
        });
    }

    private Path script(String value) throws Exception {
        var bin = new Bin();
        var code = new ArrayList<Bin.Instruction>();
        for (int[] pair : new int[][]{{27, 1}, {0, 0}, {5, 1}, {0, 13}, {5, 0}, {7, (2 << 16) | 375}}) {
            var instruction = new Bin.Instruction();
            instruction.setOpcodeNum(pair[0]);
            instruction.setOperandNum(pair[1]);
            code.add(instruction);
        }
        bin.setInstructions(code);
        bin.setStringTable(List.of(value));
        Path path = temp.resolve("source.bin");
        new BinGenerator().generate(path.toString(), bin, ENCODING);
        return path;
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static Bin parse(Path file) throws Exception {
        return new BinParser().parse(Files.readAllBytes(file), "sample", ENCODING);
    }

    private static void onFx(java.util.concurrent.Callable<Void> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private static final class Editor extends BinEditorDialogs {
        private final AtomicInteger writes = new AtomicInteger();
        private final List<String> errors = new ArrayList<>();
        private final TextArea text;
        private final BinPseudoEditorController controller;

        Editor(Path input, Path output) {
            var handle = BinPseudoEditorController.createEmbeddedEditor(input.getFileName().toString(), () -> input,
                    () -> output, ENCODING, null, writes::incrementAndGet);
            controller = handle.controller();
            controller.setDialogs(this);
            text = (TextArea) handle.root().lookup("#pseudoArea");
        }

        void changeUnit(int oldId, int newId) {
            String prefix = "LoadMek(" + oldId + ", 127";
            assertTrue(text.getText().contains(prefix));
            text.setText(text.getText().replace(prefix, "LoadMek(" + newId + ", 127"));
        }

        @Override
        void error(Window owner, String header, String message) {
            errors.add(header + " " + message);
        }
    }
}
