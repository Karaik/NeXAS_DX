package com.giga.nexas.bfe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.support.DirectoryScanner;
import com.giga.nexas.service.engine.BinaryEngineAdapter;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BfeEngineTest {
    private static final Path ROOT = Path.of("src/main/resources/game/bfe");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String JP = "windows-31j";

    @Test
    void scanAndConvertAllPreparedSamplesThroughGuiAdapter(@TempDir Path temp) throws IOException {
        BinaryEngineAdapter adapter = BinaryEngineFactory.create(EngineType.BFE);
        Set<String> extensions = Set.of("waz", "cpu", "dat", "spr", "mzx", "grp");
        assertEquals(extensions, adapter.supportedParseExtensions());
        assertEquals(extensions, adapter.supportedGenerateExtensions());
        DirectoryScanner scanner = new DirectoryScanner();
        int seen = 0;
        for (String platform : new String[]{"ps2", "pc"}) {
            String encoding = platform.equals("pc") ? "GBK" : JP;
            for (String dir : new String[]{"waz", "cpu", "dat", "spr", "grp"}) {
                Path folder = ROOT.resolve(platform).resolve(dir);
                if (!Files.isDirectory(folder)) continue;
                Path jsonDir = temp.resolve(platform).resolve(dir);
                for (var category : scanner.scan(folder, EngineType.BFE)) {
                    assertTrue(category.isCanParse() && category.isCanGenerate());
                    for (Path original : category.getBinaryFiles()) {
                        Path json = adapter.parse(original, jsonDir, encoding);
                        Path rebuilt = adapter.generate(json, jsonDir.resolve("rebuilt"), encoding);
                        assertEquals(original.getFileName(), rebuilt.getFileName());
                        if ("mzx".equals(category.getExtension()) ||
                                ("grp".equals(category.getExtension()) && platform.equals("ps2"))) {
                            Path second = adapter.parse(rebuilt, jsonDir.resolve("reread"), encoding);
                            assertEquals(MAPPER.readTree(json.toFile()), MAPPER.readTree(second.toFile()));
                        } else {
                            assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(rebuilt));
                        }
                        seen++;
                    }
                }
                assertEquals(scanner.scan(folder, EngineType.BFE).size(), scanner.scan(jsonDir, EngineType.BFE).size());
            }
        }
        assertEquals(15, seen);
    }

    @Test
    void generatingNextToItsSourceKeepsTheOriginalAndReusesTheGeneratedDirectory(@TempDir Path temp)
            throws IOException {
        BinaryEngineAdapter adapter = BinaryEngineFactory.create(EngineType.BFE);
        Path original = Files.copy(ROOT.resolve("ps2/dat/TOORU.DAT"), temp.resolve("TOORU.DAT"));
        byte[] source = Files.readAllBytes(original);
        Path json = adapter.parse(original, temp, JP);
        Files.writeString(json, Files.readString(json).replace("Tooru0101.wav", "Test.wav"));
        Path generated = adapter.generate(json, temp, JP);
        assertEquals(temp.resolve("generated/TOORU.DAT"), generated);
        assertArrayEquals(source, Files.readAllBytes(original));
        assertNotEquals(-1L, Files.mismatch(original, generated));
        assertEquals(generated, adapter.generate(json, temp, JP));
    }

    @Test
    void unsupportedDatIsNotOfferedAndWrongPayloadCannotOverwriteFiles(@TempDir Path temp) throws IOException {
        BinaryEngineAdapter adapter = BinaryEngineFactory.create(EngineType.BFE);
        Files.write(temp.resolve("unknown.dat"), new byte[240]);
        Files.write(temp.resolve("unknown.dat.json"), new byte[0]);
        assertTrue(new DirectoryScanner().scan(temp, EngineType.BFE).isEmpty());
        Path file = temp.resolve("TOORU.DAT");
        Files.write(file, new byte[]{123});
        Path source = ROOT.resolve("ps2/dat/EquipmentInfo.DAT");
        Path json = adapter.parse(source, temp, JP);
        Path renamed = Files.move(json, temp.resolve("TOORU.DAT.json"));
        assertThrows(IOException.class, () -> adapter.generate(renamed, temp, JP));
        assertArrayEquals(new byte[]{123}, Files.readAllBytes(file));
    }
}
