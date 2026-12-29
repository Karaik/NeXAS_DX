package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class StudioTest {
    @TempDir Path temp;

    @Test
    void editUndoBranchAndSaveWithoutMutatingSource() throws Exception {
        var original = StageProject.example();
        var history = new ProjectHistory(original);
        var edit = new StageEdit(original.stages().get(0));
        edit.enemy(0, 0, new HellStage.Enemy(115, 80, 46, 633, 145));
        edit.addWave();
        history.replace(0, edit.freeze());
        assertEquals(115, history.current().stages().get(0).opening().get(0).mekaId());
        assertEquals(114, original.stages().get(0).opening().get(0).mekaId());
        assertEquals(original.stages().get(0).waves().size() + 1, history.current().stages().get(0).waves().size());
        history.undo();
        assertEquals(original, history.current());
        history.redo();
        assertTrue(history.dirty());
        Path file = temp.resolve("stage.json");
        history.current().save(file);
        assertEquals(history.current(), StageProject.read(file));
        history.markSaved();
        assertFalse(history.dirty());
        history.undo();
        history.add(0, true);
        assertFalse(history.canRedo());
        assertEquals(original.stages().size() + 1, history.current().stages().get(1).slot());
        history.remove(1);
        assertEquals(original, history.current());
    }

    @Test
    void originalFourUnitPresetsRestoreTheCampaignWithoutChangingTheLineup() throws Exception {
        var levels = StageProject.example().stages();
        var used = java.util.EnumSet.noneOf(Formation.class);
        for (var stage : levels) {
            var draft = new StageEdit(stage);
            draft.addWave();
            var wave = draft.freeze().waves();
            var preset = java.util.Arrays.stream(Formation.values())
                    .filter(f -> {
                        var arranged = new StageEdit(stage);
                        f.arrange(arranged);
                        return arranged.opening.equals(stage.opening());
                    }).findFirst().orElseThrow(() -> new AssertionError(stage.title()));
            used.add(preset);
            for (Formation f : Formation.values()) {
                f.arrange(draft);
                for (int i = 0; i < stage.opening().size(); i++) {
                    var before = stage.opening().get(i);
                    var after = draft.opening.get(i);
                    assertEquals(before.mekaId(), after.mekaId());
                    assertEquals(before.energy(), after.energy());
                    assertEquals(before.health(), after.health());
                }
            }
            preset.arrange(draft);
            assertEquals(stage.opening(), draft.opening);
            assertEquals(wave, draft.freeze().waves());
        }
        assertEquals(java.util.EnumSet.allOf(Formation.class), used);
        var one = new StageEdit(StageEdit.empty(1));
        assertThrows(IllegalArgumentException.class, () -> Formation.BOX.arrange(one));
    }

    @Test
    void waveEditingChangesOnlyTheRequestedWave() throws Exception {
        var source = new StageEdit(StageProject.example().stages().get(2));
        source.addWave();
        source.addWave();
        var prototype = source.freeze();
        var edit = new StageEdit(prototype);
        var added = new HellStage.Enemy(106, 0, 0, 580, 188);
        edit.addEnemy(1, added);
        edit.condition(1, 2, 133);
        edit.moveWave(1, 2);
        var result = edit.freeze();
        assertEquals(prototype.opening(), result.opening());
        assertEquals(prototype.waves().get(1), result.waves().get(0));
        assertEquals(added, result.waves().get(1).enemies().get(prototype.waves().get(0).enemies().size()));
        assertEquals(133, result.waves().get(1).delay());
        assertEquals(2, result.waves().get(1).remaining());
        assertTrue(new HellStageCompiler().validate(List.of(result)).isEmpty());
    }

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
        before.opening.set(0, new HellStage.Enemy(10, 0, 0, 500, 0));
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

    @Test
    void zoomKeepsThePointerAnchoredAndPanUsesPixels() {
        var camera = new ViewTransform();
        camera.width = 745;
        camera.height = 504;
        camera.fit(1744, 1900, 900, 785);
        double x = camera.wx(355), y = camera.wy(172);
        camera.zoomAt(355, 172, 2.45);
        assertEquals(x, camera.wx(355), 1e-8);
        assertEquals(y, camera.wy(172), 1e-8);
        double before = camera.px(1200);
        camera.pan(101, -75);
        assertEquals(before + 101, camera.px(1200), 1e-8);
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
        assertTrue(result.read("tooru.mek").length >= library.mod().read("Tooru.mek").length);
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
