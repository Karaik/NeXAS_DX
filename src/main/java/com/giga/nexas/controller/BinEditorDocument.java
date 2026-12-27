package com.giga.nexas.controller;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.dto.bsdx.bin.pseudo.recognizer.BsdxBinRecognizer;
import com.giga.nexas.dto.bsdx.bin.pseudo.renderer.BsdxBinRenderer;
import com.giga.nexas.service.BsdxBinService;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;

/**
 * One parsed revision. Render each representation on demand, at most once per revision.
 * A new revision becomes visible only after a successful reload or verified write.
 */
final class BinEditorDocument {
    enum Mode {
        ASM("ASM"), PSEUDO("Pseudo");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private final Path path;
    private final Bin model;
    private String lossless;
    private String pseudo;
    private String assembly;

    private BinEditorDocument(Path path, Bin model) {
        this.path = path;
        this.model = model;
    }

    static BinEditorDocument load(Path input, String charset, Mode mode) throws IOException {
        Path path = input.toAbsolutePath().normalize();
        BinEditorDocument document = new BinEditorDocument(path, parse(path, charset));
        document.text(mode);
        return document;
    }

    private static Bin parse(Path source, String charset) throws IOException {
        // Keep the service's sibling __GLOBAL.bin symbol handling, including after a layer change.
        var scripts = new BsdxBinService(List.of(new BinParser()));
        Object data = scripts.parse(source.toString(), charset).getData();
        if (!(data instanceof Bin parsed)) throw new IOException("Expected a script BIN.");
        parsed.setExtensionName("bin");
        parsed.setCharset(charset);
        return parsed;
    }

    Path path() {
        return path;
    }

    String text(Mode mode) {
        if (mode == Mode.ASM) {
            if (assembly == null) assembly = new BsdxBinRenderer().renderStrictPseudo(model).replace("\r", "");
            return assembly;
        }
        if (pseudo == null) {
            lossless = new BsdxBinRenderer().renderPseudo(model);
            // TextArea uses LF. Comparing that same representation also recognizes Undo to clean.
            pseudo = BinEditorSource.visible(lossless, "\n");
        }
        return pseudo;
    }

    Bin compile(Mode mode, String draft) {
        var recognizer = new BsdxBinRecognizer();
        Bin result;
        if (mode == Mode.ASM) {
            result = recognizer.compileStrict(model, draft);
        } else {
            String source = draft.equals(pseudo) ? lossless
                    : BinEditorSource.forCompile(draft, lossless);
            result = recognizer.compile(model, source);
        }
        result.setExtensionName("bin");
        result.setCharset(model.getCharset());
        return result;
    }

    static BinEditorDocument save(Path output, Bin result, Mode mode) throws IOException {
        Path path = output.toAbsolutePath().normalize();
        if (Files.isDirectory(path)) throw new IOException("The BIN target is a directory.");
        Files.createDirectories(path.getParent());
        Path staged = Files.createTempFile(path.getParent(), ".nexas-script-", ".bin");
        try {
            new BinGenerator().generate(staged.toString(), result, result.getCharset());
            Bin readBack = parse(staged, result.getCharset());
            verify(result, readBack);
            var document = new BinEditorDocument(path, readBack);
            document.text(mode);
            try {
                Files.move(staged, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(staged, path, StandardCopyOption.REPLACE_EXISTING);
            }
            return document;
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static void verify(Bin compiled, Bin readBack) throws IOException {
        List<Bin.Instruction> expected = compiled.getInstructions();
        List<Bin.Instruction> actual = readBack.getInstructions();
        if (expected.size() != actual.size()) throw new IOException("Instruction count changed during write.");
        for (int i = 0; i < expected.size(); i++) {
            var left = expected.get(i);
            var right = actual.get(i);
            if (left.getOpcodeNum() != right.getOpcodeNum() || left.getOperandNum() != right.getOperandNum()) {
                throw new IOException("Instruction " + i + " changed during write.");
            }
        }
        if (!Objects.equals(compiled.getStringTable(), readBack.getStringTable())
                || !Objects.equals(compiled.getProperties(), readBack.getProperties())
                || !Objects.equals(compiled.getProperties2(), readBack.getProperties2())) {
            throw new IOException("Script text cannot be preserved with " + compiled.getCharset() + ".");
        }
    }
}
