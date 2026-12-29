package com.giga.nexas.stage.studio;

import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.CampaignProfiles;
import com.giga.nexas.stage.archive.StageExporter;
import com.giga.nexas.stage.archive.StageImporter;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.project.edit.StageEdit;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class StudioTest {
    @TempDir Path temp;

    @Test
    void invalidInputNeverOverwritesAnExistingProject() throws Exception {
        var s = StageProject.example().stages().get(0);
        Path file = temp.resolve("old.json");
        Files.writeString(file, "previous");
        var bad = new StageProject("Duplicate", List.of(s, s));
        assertThrows(IllegalArgumentException.class, () -> bad.save(file));
        assertEquals("previous", Files.readString(file));
        assertThrows(IOException.class, () -> StageProject.read(file));
    }

    @Test
    void replacementIdsAreMigratedOnceInOldJsonIncludingReinforcements() throws Exception {
        var before = new StageEdit(StageEdit.empty(1));
        before.enemy(0, 0, new HellStage.Enemy(10, 0, 0, 500, 0));
        before.addWave();
        before.enemy(1, 0, new HellStage.Enemy(35, 0, 0, 500, 0));
        var project = new StageProject("Legacy", List.of(before.freeze()));
        var path = temp.resolve("sample.json");
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        json.writeValue(path.toFile(), project);
        var upgraded = StageProject.read(path).stages().get(0);
        assertEquals(114, upgraded.opening().get(0).mekaId());
        assertEquals(122, upgraded.waves().get(0).enemies().get(0).mekaId());
        project.save(path);
        assertEquals(project, StageProject.read(path), "new 10 and 35 remain original DX units");
    }

    private static void verifyTooruProfile(byte[] installed, byte[] exported) throws IOException {
        var parser = new MekParser();
        var original = parser.parse(installed, "Tooru.mek", "windows-31j");
        var result = parser.parse(exported, "Tooru.mek", "windows-31j");
        var sourceTables = original.getMekAiInfoList();
        var tables = result.getMekAiInfoList();
        assertEquals("HELL_EX", tables.get(tables.size() - 1).getAiTypeEnglish());

        if (!"BFE_HELL".equals(sourceTables.get(sourceTables.size() - 1).getAiTypeEnglish())) {
            // Previous installations only add or refresh the ordinary Hell profile.
            assertTrue(exported.length >= installed.length);
            return;
        }

        // OVERDRIVE does not use Tooru's optional PS2 profile. Only this trailing
        // table, its count and the two following section offsets may change.
        assertEquals(sourceTables.size() - 1, tables.size());
        var before = original.getMekHead();
        var after = result.getMekHead();
        int removed = installed.length - exported.length;
        assertTrue(removed > 0);
        assertEquals(before.getSequence4(), after.getSequence4());
        assertEquals(before.getSequence5() - removed, after.getSequence5());
        assertEquals(before.getSequence6() - removed, after.getSequence6());
        var expected = java.util.Arrays.copyOf(installed, exported.length);
        System.arraycopy(installed, before.getSequence5(), expected, after.getSequence5(),
                installed.length - before.getSequence5());
        var header = ByteBuffer.wrap(expected).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(16, after.getSequence5());
        header.putInt(20, after.getSequence6());
        header.putInt(before.getSequence4(), tables.size());
        assertArrayEquals(expected, exported);
        assertArrayEquals(installed, CampaignProfiles.patch(BfeRoster.TOORU, exported, true));
    }

    @Test
    void connectedGameSuppliesRealTerrainAndAnIndependentPlayableOverlay() throws Exception {
        // A staged game may be exercised before refreshing the user's
        // installed 05. Only the JUnit temporary directory receives exports.
        Path game = Path.of(System.getProperty("stage.gameDir", "target/bhe-user-playable/game"));
        assumeTrue(Files.isRegularFile(game.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(game);
        var example = StageProject.example();
        if (!library.mod().contains("bhe_mapB06_HellGate01.map")) {
            // Previous character releases allow stock projects but lack the fixed BHE media.
            assertEquals(70, library.maps().size());
            assertThrows(IllegalArgumentException.class, () -> library.map(373));
            return;
        }
        int arenas = library.mod().contains("bhe_mapB06_HellGate02.map") ? 114 : 112;
        int forceMaps = library.mod().contains("bfe_09_01_00.map") ? 5 : 0;
        assertEquals(70 + arenas + forceMaps, library.maps().size());
        if (forceMaps == 5) {
            for (int id = 0; id < 127; ++id) {
                var frame = library.portraitFrame(id);
                assertNotNull(frame, "No first pose at " + id);
                var icon = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(frame.png()));
                assertNotNull(icon);
                assertTrue(frame.width() > 0 && frame.height() > 0 && frame.left() >= 0 && frame.top() >= 0);
                assertTrue(frame.width() + frame.left() <= icon.getWidth());
                assertTrue(frame.height() + frame.top() <= icon.getHeight());
            }
            // Neunzehn and the vertically packed Mirage are both used by NIGHTMARE.
            assertEquals(28, library.portraitFrame(19).width());
            assertEquals(34, library.portraitFrame(50).width());
        }
        assertEquals(arenas, library.maps().stream().filter(a -> a.id() >= 372 && a.id() < 509).count());
        for (int id = 509; id < 509 + forceMaps; id++) {
            var map = library.map(id);
            assertNotNull(library.preview(map));
            assertNotNull(library.background(library.terrain(map)));
        }
        for (int id : java.util.List.of(506, 507)) {
            if (arenas == 112) assertThrows(IllegalArgumentException.class, () -> library.map(id));
            else assertNotNull(library.terrain(library.map(id)));
        }
        for (var stage : example.stages()) {
            var map = library.map(stage.mapId());
            assertTrue(map.key().toLowerCase(java.util.Locale.ROOT).startsWith("bhe_"));
            assertNotNull(library.preview(map));
            assertNotNull(library.background(library.terrain(map)));
            var terrain = library.terrain(map);
            assertTrue(terrain.contains(stage.centerX(), stage.centerY() + 400));
            // Overdrive starts in clear terrain. A flagged formation can
            // walk but never acquire a shot (observed on the upper deck).
            assertEquals(0, terrain.flag(stage.centerX(), stage.centerY() + 400), stage.title());
            for (var unit : stage.opening()) {
                assertTrue(terrain.contains(stage.centerX() + unit.x(), stage.centerY() + unit.y()));
                assertEquals(0, terrain.flag(stage.centerX() + unit.x(), stage.centerY() + unit.y()), stage.title());
            }
        }
        var bio = library.terrain(library.map(452));
        assertEquals(bio.width(), bio.right());
        assertEquals(bio.height(), bio.bottom());
        Path out = temp.resolve("test");
        Path pac = StageExporter.export(library, example, out, false);
        try (var files = Files.list(out)) {
            assertEquals(List.of(pac), files.toList());
        }
        var imported = StageImporter.read(library, pac, temp);
        assertEquals(example.stages(), imported.project().stages());
        assertFalse(imported.append());
        assertNotEquals(game.resolve("05ModBfe.pac").toAbsolutePath(), pac.toAbsolutePath());
        var result = PacIndex.open(pac);
        assertTrue(result.contains("HellEX050.bin"));
        assertFalse(result.contains("HellEX051.bin"));
        // Overwriting the stage dispatch must leave both the optional HUD
        // radar and the independently saved quick-exit option intact.
        for (String common : List.of("PlugIn.dat", "PlugInList.dat", "【自機の早期退場】.png")) {
            assertArrayEquals(library.mod().read(common), result.read(common), common);
        }
        for (var map : library.maps()) {
            if (!map.key().startsWith("bhe_")) continue;
            for (String pattern : List.of("R_%s.spm", "R_%s.png", "S_%s.png")) {
                String name = pattern.formatted(map.key());
                assertArrayEquals(library.mod().read(name), result.read(name), name);
            }
        }
        assertTrue(result.contains("BatVoice.grp"));
        assertArrayEquals(library.mod().read("BatVoice.grp"), result.read("batvoice.grp"));
        verifyTooruProfile(library.mod().read("Tooru.mek"), result.read("tooru.mek"));
        assertThrows(IOException.class, () -> StageExporter.export(library, example, out, false));
        assertThrows(IOException.class, () -> StageExporter.export(library, example, game, false));
        var appended = StageExporter.export(library, example, temp.resolve("追加"), true);
        var reloaded = StageImporter.read(library, appended, temp);
        assertTrue(reloaded.append());
        assertEquals(example.stages(), reloaded.project().stages());
        assertThrows(IOException.class, () -> StageImporter.read(library, game.resolve("Update.pac"), temp));
        try (var remaining = Files.list(temp)) { assertEquals(2, remaining.count()); }
    }
}
