package com.giga.nexas.bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceConversionTest {
    private static final Path GAME = Path.of("src/main/resources/game");
    private static final String JP = "windows-31j";
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path temp;

    @Test void allThreeKingdomFontsCanBeOpenedButNeverGenerated() throws IOException {
        var engine = EngineType.KINGDOM;
        var adapter = BinaryEngineFactory.create(engine);
        var categories = new DirectoryScanner().scan(GAME.resolve("kingdom/tfn"), engine);
        assertEquals(1, categories.size());
        var fonts = categories.get(0);
        assertEquals(3, fonts.getBinaryFiles().size());
        assertTrue(fonts.isCanParse());
        assertFalse(fonts.isCanGenerate());
        assertEquals(Set.of(), engine.getGenerateExtensions());
        assertEquals(Set.of(), adapter.supportedGenerateExtensions());
        for (var file : fonts.getBinaryFiles()) {
            var json = adapter.parse(file, temp, JP);
            var data = JSON.readTree(json.toFile());
            assertEquals("tfn", data.path("extensionName").asText());
            assertTrue(data.path("width").asInt() > 0);
            assertThrows(IOException.class, () -> adapter.generate(json, temp, JP));
        }
        assertEquals(3, new DirectoryScanner().scan(temp, engine).get(0).getJsonFiles().size());
    }

    @Test void scanFiltersNamedBfeAliasesAndNeverDescendsIntoGeneratedFolders() throws Exception {
        for (var name : List.of("TOORU.DAT.json", "TAMA.DAT", "unknown.dat", "a.waz", "a.waz.JSON",
                "z.CPU", "a.spr", "wrong.grp.bak", "photo.png")) Files.createFile(temp.resolve(name));
        Files.createDirectory(temp.resolve("directory.waz"));
        var nested = Files.createDirectory(temp.resolve("generated"));
        Files.createFile(nested.resolve("notVisible.waz"));
        var scanner = new DirectoryScanner();
        var rows = scanner.scan(temp, EngineType.BFE);
        assertEquals(List.of("cpu", "dat", "waz"), rows.stream().map(c -> c.getExtension()).toList());
        assertEquals(List.of(temp.resolve("TAMA.DAT")), rows.get(1).getBinaryFiles());
        assertEquals(List.of(temp.resolve("TOORU.DAT.json")), rows.get(1).getJsonFiles());
        assertEquals(List.of(temp.resolve("a.waz.JSON")), rows.get(2).getJsonFiles());
        assertThrows(IOException.class, () -> scanner.scan(temp.resolve("unknown.dat"), EngineType.BHE));
    }

    @Test void pairedFilesArePreservedInEitherDirection() throws Exception {
        var engine = BinaryEngineFactory.create(EngineType.BSDX);
        Path file = Files.copy(GAME.resolve("bsdx/dat/BQRare.dat"), temp.resolve("BQRare.dat"));
        byte[] source = Files.readAllBytes(file);
        Path json = engine.parse(file, temp, JP);
        var edited = JSON.readTree(json.toFile());
        ((com.fasterxml.jackson.databind.node.ArrayNode) edited.get("data").get(0)).set(0, JSON.getNodeFactory().numberNode(111));
        Files.writeString(json, edited.toString());
        String protectedJson = Files.readString(json);
        assertEquals(temp.resolve("parsed/BQRare.dat.json"), engine.parse(file, temp, JP));
        assertEquals(protectedJson, Files.readString(json));
        Path generated = engine.generate(json, temp, JP);
        assertEquals(temp.resolve("generated/BQRare.dat"), generated);
        assertArrayEquals(source, Files.readAllBytes(file));
        assertNotEquals(-1L, Files.mismatch(file, generated));
        assertEquals(generated, engine.generate(json, temp, JP));
        assertEquals(111, JSON.readTree(engine.parse(generated, temp.resolve("reread"), JP).toFile())
                .get("data").get(0).get(0).asInt());
    }

    @Test void metadataDriftAndBrokenInputCannotOverwriteAnExistingExport() throws Exception {
        var adapter = BinaryEngineFactory.create(EngineType.BSDX);
        var out = Files.createDirectory(temp.resolve("export"));
        var original = Files.writeString(out.resolve("x.mek"), "keep this file");
        var json = temp.resolve("x.mek.json");
        for (String invalid : List.of("{}", "{", "{\"extensionName\":\"dat\",\"columnCount\":0,\"columnTypes\":[],\"data\":[]}")) {
            Files.writeString(json, invalid);
            assertThrows(Exception.class, () -> adapter.generate(json, out, JP));
            assertEquals("keep this file", Files.readString(original));
        }
        var globals = Files.writeString(temp.resolve("__GLOBAL.bin.json"), "{\"extensionName\":\"bin\"}");
        assertThrows(IOException.class, () -> adapter.generate(globals, out, JP));
        assertFalse(Files.exists(out.resolve("__GLOBAL.bin")));
        try (var entries = Files.list(out)) {
            assertEquals(List.of(original), entries.toList());
        }
    }

    @Test void realSamplesRoundTripForEachWritableWorkspaceType() throws IOException {
        var samples = Map.of(
                EngineType.BSDX, List.of("dat/BQRare.dat", "mek/Zako023a.mek", "waz/Zako021a.waz",
                        "spm/QuickConfigBar.spm", "grp/MekaGroup.grp", "bin/Hell100：ノイ.bin"),
                EngineType.BHE, List.of("spm/m_sou.spm", "grp/mekagroup.grp"),
                EngineType.CLARIAS, List.of("dat/kingdomboss.dat", "grp/mekagroup.grp", "mek/zako802b.mek"));
        for (var entry : samples.entrySet()) {
            var engine = entry.getKey();
            var adapter = BinaryEngineFactory.create(engine);
            for (String sample : entry.getValue()) {
                var src = GAME.resolve(engine.name().toLowerCase(java.util.Locale.ROOT)).resolve(sample);
                var root = temp.resolve(engine.name());
                var json = adapter.parse(src, root, JP);
                var output = adapter.generate(json, root.resolve("bin"), JP);
                assertEquals(-1L, Files.mismatch(src, output), src.toString());
            }
        }
    }
    @Test void exportedJsonKeepsTheOriginalEngineFormattingAndLineEndings() throws IOException {
        var dat = GAME.resolve("bsdx/dat/BQRare.dat");
        var bsdx = new com.giga.nexas.service.BsdxBinService().parse(dat.toString(), JP).getData();
        var bsdxJson = BinaryEngineFactory.create(EngineType.BSDX).parse(dat, temp, JP);
        assertEquals(cn.hutool.json.JSONUtil.toJsonStr(bsdx), Files.readString(bsdxJson));

        var cpu = GAME.resolve("bfe/ps2/cpu/TOORU.CPU");
        var bfe = new com.giga.nexas.service.BfeBinService().parse(cpu.toString(), JP).getData();
        var bfeJson = BinaryEngineFactory.create(EngineType.BFE).parse(cpu, temp, JP);
        String previous = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(bfe)
                .replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n";
        assertEquals(previous, Files.readString(bfeJson));
    }
    @Test void cancellationDoesNotPublishPartialScanResults() throws IOException {
        var scanner = new DirectoryScanner();
        var area = GAME.resolve("bsdx/mek");
        Thread.currentThread().interrupt();
        try {
            assertThrows(java.io.InterruptedIOException.class, () -> scanner.scan(area, EngineType.BSDX));
        } finally {
            Thread.interrupted();
        }
        var files = scanner.scan(area, EngineType.BSDX).get(0).getBinaryFiles();
        assertFalse(files.isEmpty());
        assertEquals(files.stream().sorted().toList(), files);
    }

    @Test void writerFailureCleansStagingAndLeavesExistingFilesUntouched() throws IOException {
        var engine = BinaryEngineFactory.create(EngineType.BFE);
        Path json = engine.parse(GAME.resolve("bfe/ps2/cpu/TOORU.CPU"), temp, JP);
        Path out = Files.createDirectory(temp.resolve("output"));
        Path original = Files.writeString(out.resolve("TOORU.CPU"), "previous export");
        assertThrows(IOException.class, () -> engine.generate(json, out, "GBK"));
        assertEquals("previous export", Files.readString(original));
        try (var files = Files.list(out)) {
            assertEquals(List.of(original), files.toList());
        }
    }
}
