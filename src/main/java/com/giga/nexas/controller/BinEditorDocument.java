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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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
    private final byte[] revision;
    private String lossless;
    private String pseudo;
    private String assembly;

    private BinEditorDocument(Path path, Bin model, byte[] revision) {
        this.path = path;
        this.model = model;
        this.revision = revision;
    }

    static BinEditorDocument load(Path input, String charset, Mode mode) throws IOException {
        Path path = input.toAbsolutePath().normalize();
        var document = readRevision(path, path, charset);
        document.text(mode);
        return document;
    }

    private static BinEditorDocument readRevision(Path source, Path destination, String charset) throws IOException {
        // Keep the service's sibling __GLOBAL.bin symbol handling, including after a layer change.
        var parser = new RevisionParser();
        var scripts = new BsdxBinService(List.of(parser));
        Object data = scripts.parse(source.toString(), charset).getData();
        if (!(data instanceof Bin parsed)) throw new IOException("Expected a script BIN.");
        parsed.setExtensionName("bin");
        parsed.setCharset(charset);
        return new BinEditorDocument(destination, parsed, parser.revision);
    }

    /** Fingerprint exactly the bytes passed to the parser, without a second file read or a retained BIN copy. */
    private static final class RevisionParser extends BinParser {
        private byte[] revision;

        @Override
        public Bin parse(byte[] data, String filename, String charset) {
            revision = sha256().digest(data);
            return super.parse(data, filename, charset);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void checkRevision() throws IOException {
        if (Files.isRegularFile(path)) {
            var digest = sha256();
            try (var input = Files.newInputStream(path)) {
                byte[] chunk = new byte[8192];
                for (int n; (n = input.read(chunk)) >= 0; ) digest.update(chunk, 0, n);
            }
            if (MessageDigest.isEqual(revision, digest.digest())) return;
        }
        throw new IOException("The BIN changed on disk or was removed. Your draft is still open. "
                + "Copy your edits before reloading " + path.getFileName() + ".");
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

    BinEditorDocument save(Path output, Bin result, Mode mode) throws IOException {
        Path target = output.toAbsolutePath().normalize();
        if (Files.isDirectory(target)) throw new IOException("The BIN target is a directory.");
        if (!target.equals(path)) Files.createDirectories(target.getParent());
        Path staged = Files.createTempFile(target.getParent(), ".nexas-script-", ".bin");
        try {
            new BinGenerator().generate(staged.toString(), result, result.getCharset());
            var next = readRevision(staged, target, result.getCharset());
            verify(result, next.model);
            next.text(mode);
            publish(this, staged, target);
            return next;
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    /** Serialize the final comparison and replacement between editor instances. The initial source
     * can be ROOT or an explicitly chosen input. Subsequent revisions belong to the verified output. */
    private static synchronized void publish(BinEditorDocument previous, Path staged, Path target) throws IOException {
        previous.checkRevision();
        try {
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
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
