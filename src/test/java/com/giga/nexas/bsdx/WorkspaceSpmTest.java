package com.giga.nexas.bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.dto.bsdx.spm.generator.SpmGenerator;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.service.engine.BinaryEngineFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceSpmTest {
    private static final String JP = "windows-31j";
    private static final Path GAME = Path.of("src/main/resources/game");
    @TempDir Path temp;

    @Test void workspacePreservesTailsAndHitboxesOfRealSprites() throws Exception {
        for (String file : List.of("bsdx/spm/01kadokura_map.spm", "bsdx/spm/BQSelectStage.spm",
                "bhe/spm/01.spm", "bhe/spm/bomb.spm", "bhe/spm/fei_large.spm", "bhe/spm/zako_201a.spm")) {
            var adapter = BinaryEngineFactory.create(file.startsWith("bhe/") ? EngineType.BHE : EngineType.BSDX);
            var input = GAME.resolve(file);
            var json = adapter.parse(input, temp, JP);
            var output = adapter.generate(json, temp.resolve("binary"), JP);
            assertEquals(-1L, Files.mismatch(input, output), file);
        }
    }

    @Test void existingModPathKeepsItsOriginalCutoff() throws Exception {
        var input = GAME.resolve("bsdx/spm/01kadokura_map.spm");
        byte[] source = Files.readAllBytes(input);
        var spm = new SpmParser().parse(source, input.getFileName().toString(), JP);
        Path output = temp.resolve("converted.spm");
        new SpmGenerator().generate(output.toString(), spm, JP);
        // Resource composition emits only the common sprite body, as in the released MOD.
        assertArrayEquals(Arrays.copyOf(source, 882), Files.readAllBytes(output));
        var bhe = GAME.resolve("bhe/spm/01.spm");
        var donor = new com.giga.nexas.dto.bhe.spm.parser.SpmParser().parse(
                Files.readAllBytes(bhe), "01.spm", JP);
        new com.giga.nexas.dto.bhe.spm.generator.SpmGenerator().generate(output.toString(), donor, JP);
        assertArrayEquals(Arrays.copyOf(Files.readAllBytes(bhe), 528), Files.readAllBytes(output));
    }

    @Test void allBheShapeLayoutsAreEditableIncludingReservedBytes() throws Exception {
        // The game samples cover types 0, 1 and 10. Exercise the remaining
        // layouts with an explicit little-endian fixture independent of the codec.
        var raw = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        raw.put("SPM VER-2.00\0".getBytes(StandardCharsets.US_ASCII)).putInt(1);
        for (int i = 0; i < 10; i++) raw.putInt(0);
        raw.putInt(0xff);
        int[] types = {0, 1, 2, 7, 8, 9, 10, 11};
        int[] words = {6, 7, 5, 6, 6, 6, 9, 4};
        int edit = -1;
        for (int i = 0; i < types.length; i++) {
            raw.putShort((short) (42 + i)).putShort((short) types[i]);
            if (types[i] == 1) edit = raw.position();
            for (int j = 0; j < words[i]; j++) raw.putInt(0x1234abcd + i + j);
        }
        raw.putInt(0).putInt(1).putInt(0).putInt(0x398eeef1);
        byte[] data = Arrays.copyOf(raw.array(), raw.position());
        Path source = Files.write(temp.resolve("shapes.spm"), data);
        var adapter = BinaryEngineFactory.create(EngineType.BHE);
        Path json = adapter.parse(source, temp.resolve("json"), JP);
        assertArrayEquals(data, Files.readAllBytes(adapter.generate(json, temp.resolve("binary"), JP)));

        var mapper = new ObjectMapper();
        var tree = mapper.readTree(json.toFile());
        var hit = (ObjectNode) tree.path("pageData").get(0).path("hitRects").get(1);
        hit.put("centerX", -713);
        mapper.writeValue(json.toFile(), tree);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(edit, -713);
        assertArrayEquals(data, Files.readAllBytes(adapter.generate(json, temp.resolve("binary"), JP)));
    }

    @Test void concurrentVersionsCannotChangeOneAnothersPageOrChipStride() throws Exception {
        // The compatible 2.02 fixture exercises the extra page and chip bytes.
        // CLARIAS is only a source for this low-level codec test.
        List<Path> sources = List.of(GAME.resolve("bsdx/spm/Orb.spm"), GAME.resolve("clarias/spm/orb.spm"));
        var parser = new SpmParser();
        var generator = new SpmGenerator();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(4);
        var calls = new ArrayList<Future<?>>();
        try {
            for (int lane = 0; lane < 4; lane++) {
                int version = lane % 2;
                Path output = temp.resolve("sprite-" + lane + ".spm");
                calls.add(pool.submit(() -> {
                    byte[] data = Files.readAllBytes(sources.get(version));
                    start.await();
                    for (int i = 0; i < 12; i++) {
                        var parsed = parser.parse(data, "orb", JP);
                        assertEquals(version == 0 ? "SPM VER-2.00" : "SPM VER-2.02", parsed.getSpmVersion());
                        generator.generate(output.toString(), parsed, JP);
                        assertArrayEquals(data, Files.readAllBytes(output));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var call : calls) call.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }
}
