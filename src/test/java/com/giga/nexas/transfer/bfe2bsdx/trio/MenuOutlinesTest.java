package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MenuOutlinesTest {
    private static final String ENCODING = "windows-31j";
    private static final String SELECT = "SelectMekaMenu.dat", GRID = "SelectMekaMenuMeka.spm";
    private static final String PILOT = "MekaPilot.spm";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path MEDIA = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources")).resolve("leviathan/media");
    private final BsdxBinService codec = new BsdxBinService();
    @TempDir Path output;

    private static Path assets(String stage) throws IOException {
        return Path.of(JSON.readTree(Path.of("target/bfe-" + stage + "-builds/latest.json").toFile())
                .required("assetRoot").asText());
    }

    private static BufferedImage image(Path path) throws IOException {
        try (var stream = Files.newInputStream(path)) {
            return ImageIO.read(new MemoryCacheImageInputStream(stream));
        }
    }

    private static String filename(Spm grid, int animation, int state) {
        var pattern = grid.getAnimData().get(animation).getPatData().get(state);
        var chip = grid.getPageData().get(pattern.getPageNo().get(0)).getChipData().get(0);
        return grid.getImageData().get(chip.getImageNo()).getImageName();
    }

    /** Build the test grid without depending on an already outlined final package. */
    private Map<String, Path> stage(Path baseline) throws IOException {
        Path second = assets("second");
        var menu = (Dat) codec.parse(second.resolve(SELECT).toString(), ENCODING).getData();
        var grid = (Spm) codec.parse(second.resolve(GRID).toString(), ENCODING).getData();
        assertEquals(105, grid.getAnimData().size());
        var sources = new LinkedHashMap<String, Path>();
        for (int row = 24; row < 42; row++) {
            int animation = (Integer) menu.getData().get(row).get(1);
            for (int state = 0; state < 2; state++) {
                var name = filename(grid, animation, state);
                var path = (row < 36 ? baseline : second).resolve(name);
                sources.put(name, path);
                if (row >= 36) Files.copy(path, output.resolve(name));
            }
        }
        // The last two pairs have the same 72/80 by 96 rectangles as the first six.
        for (int index = 0; index < 2; index++) {
            String role = index == 0 ? "Leviathan" : "Leviathan2";
            int id = index == 0 ? 53 : 35;
            int row = 42 + index;
            // ID 53 had an opponent row, ID 35 was absent from the previous menu.
            if (index == 0) menu.getData().set(90, menu.getData().get(row));
            else menu.getData().add(menu.getData().get(row));
            menu.getData().set(row, List.of(id, grid.getAnimData().size(), -1));
            var animation = JSON.convertValue(grid.getAnimData().get(99), Spm.SPMAnimData.class);
            for (int state = 0; state < 2; state++) {
                String name = "s_" + role.toLowerCase(Locale.ROOT) + "_" + (state + 1) + ".png";
                var path = MEDIA.resolve(role).resolve(name);
                sources.put(name, path);
                Files.copy(path, output.resolve(name));
                var pattern = animation.getPatData().get(state);
                var page = JSON.convertValue(grid.getPageData().get(pattern.getPageNo().get(0)), Spm.SPMPageData.class);
                var entry = new Spm.SPMImageData();
                entry.setImageName(name);
                page.getChipData().get(0).setImageNo(grid.getImageData().size());
                grid.getImageData().add(entry);
                pattern.setPageNo(List.of(grid.getPageData().size()));
                grid.getPageData().add(page);
            }
            grid.getAnimData().add(animation);
        }
        grid.setNumAnimData(grid.getAnimData().size());
        grid.setNumPageData(grid.getPageData().size());
        grid.setNumImageData(grid.getImageData().size());
        codec.generate(output.resolve(GRID).toString(), grid, ENCODING);
        codec.generate(output.resolve(SELECT).toString(), menu, ENCODING);
        Files.copy(second.resolve(PILOT), output.resolve(PILOT));
        return sources;
    }

    @Test
    void preserveEveryExistingOutlineAndEveryOpaquePixel() throws IOException {
        Path baseline = assets("playable");
        var sources = stage(baseline);
        assertEquals(40, sources.size());
        Map<Path, byte[]> protectedFiles = new LinkedHashMap<>();
        for (Path path : sources.values()) protectedFiles.put(path, Files.readAllBytes(path));
        for (String file : List.of(GRID, SELECT, PILOT)) {
            Path path = output.resolve(file);
            protectedFiles.put(path, Files.readAllBytes(path));
        }
        MenuOutlines.install(baseline, output);
        int inherited = 0, outlined = 0;
        for (var entry : sources.entrySet()) {
            Path target = output.resolve(entry.getKey());
            var source = image(entry.getValue());
            if (entry.getKey().startsWith("MOD_")) {
                assertTrue(MenuOutlines.outlined(source));
                assertTrue(Files.notExists(target), "unnecessary overlay " + target);
                inherited++;
                continue;
            }
            assertFalse(MenuOutlines.outlined(source));
            var result = image(target);
            assertEquals(source.getWidth(), result.getWidth());
            assertEquals(source.getHeight(), result.getHeight());
            assertTrue(MenuOutlines.outlined(result));
            int white = 0;
            for (int y = 0; y < result.getHeight(); y++) {
                for (int x = 0; x < result.getWidth(); x++) {
                    int old = source.getRGB(x, y), now = result.getRGB(x, y);
                    assertTrue((now >>> 24) >= (old >>> 24));
                    if ((old >>> 24) == 255) assertEquals(old, now);
                    if ((old >>> 24) == 0 && (now >>> 24) >= 128 && (now & 0xFFFFFF) == 0xFFFFFF) white++;
                }
            }
            assertTrue(white > 10, entry.getKey());
            protectedFiles.put(target, Files.readAllBytes(target));
            outlined++;
        }
        assertEquals(22, inherited);
        assertEquals(18, outlined);
        MenuOutlines.install(baseline, output);
        for (var entry : protectedFiles.entrySet()) assertArrayEquals(entry.getValue(), Files.readAllBytes(entry.getKey()));
        try (var files = Files.list(output)) {
            assertEquals(21, files.count());
        }
    }

    @Test
    void rejectBadFinalImageBeforePublishingAnyOutline() throws IOException {
        Path baseline = assets("playable");
        var sources = stage(baseline);
        Files.writeString(output.resolve("s_leviathan2_2.png"), "invalid PNG");
        assertThrows(IOException.class, () -> MenuOutlines.install(baseline, output));
        assertTrue(Files.notExists(output.resolve("s_tooru_1.png")));
        assertEquals(-1L, Files.mismatch(sources.get("s_genha_1.png"), output.resolve("s_genha_1.png")));
        assertThrows(IOException.class, () -> MenuOutlines.install(baseline, baseline));
    }
}
