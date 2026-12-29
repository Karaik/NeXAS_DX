package com.giga.nexas.stage;

import com.giga.nexas.stage.ai.NightmareRoster;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.campaign.bhe.BheMirrors;
import com.giga.nexas.stage.campaign.dx.DxNightmares;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NightmareCampaignTest {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx");

    @Test
    void allTemplatesAndTheCompleteNativeMenuRoundTrip(@TempDir Path temp) throws Exception {
        var project = StageProject.nightmare();
        var rows = project.stages();
        assertTrue(project.append());
        assertEquals(156, rows.size());
        assertEquals(17, BheMirrors.stages().size());
        for (var stage : BheMirrors.stages()) assertEquals(stage, rows.get(stage.slot() - 1));
        for (int slot : List.of(80, 94, 100)) assertTrue(DxNightmares.matches(rows.get(slot - 1)));
        assertEquals(List.of(121, 108, 113, 107, 19, 122), ids(rows.get(67)));
        assertEquals(110, rows.get(67).bgm());
        assertEquals(506, rows.get(67).mapId());
        assertEquals(101, rows.get(67).level());
        assertEquals(List.of(0, 26, 18, 19, 18), ids(rows.get(79)));
        assertEquals(List.of(8, 24, 18, 19), ids(rows.get(93)));
        assertEquals(List.of(25, 16, 8, 22), ids(rows.get(99)));
        var compiler = new HellStageCompiler();
        assertEquals(List.of(), compiler.validateAppended(rows));
        assertEquals(158, compiler.compileAppended(BASE, temp, rows).size());
        var menu = HellStageCompiler.parseMenu(temp.resolve("HellConfig.dat")).getData();
        assertEquals(256, menu.size());
        for (var entry : menu) {
            for (var id : entry.subList(3, 11)) {
                assertFalse(Set.of(10, 20, 23, 49).contains(Math.abs((Integer) id)), entry.toString());
            }
        }
        // Restore a save focused on #150. Both Soras share one visible name,
        // while the first reserve must still be the alternate combat unit.
        assertEquals(List.of(8, 9, 13, 112, 121, -999, -999, -999), menu.get(149).subList(3, 11));
        assertEquals(List.of(1, 2, 1, 1, 1, 0, 0, 0), menu.get(149).subList(11, 19));
        assertEquals(10, rows.get(49).waves().get(0).enemies().get(0).mekaId());
        var slots = rows.stream().map(HellStage::slot).toList();
        assertEquals(rows, compiler.readBackAppended(BASE, temp, slots));
        var last = temp.resolve("HellEX100.bin");
        byte[] before = Files.readAllBytes(last);
        before[8 + 177 * 8 + 4] ^= 1;
        Files.write(last, before);
        assertThrows(java.io.IOException.class, () -> compiler.readBackAppended(BASE, temp, slots));
    }

    @Test
    void storyVariantsKeepTheirActualSpawnsButUsePreloadedMenuNames(@TempDir Path temp) throws Exception {
        var units = List.of(10, 20, 23, 49, 9, 19, 22, 48).stream()
                .map(id -> new HellStage.Enemy(id, id * 3, 0, 100, 0)).toList();
        var rows = List.of(new HellStage(1, "Variants", "Test", 80, 68, 1280, 1024, 5, 0, units, List.of()));
        var compiler = new HellStageCompiler();
        compiler.compileAppended(BASE, temp, rows);
        var entry = HellStageCompiler.parseMenu(temp.resolve("HellConfig.dat")).getData().get(100);
        assertEquals(List.of(9, 19, 22, 48, -999, -999, -999, -999), entry.subList(3, 11));
        assertEquals(List.of(2, 2, 2, 2, 0, 0, 0, 0), entry.subList(11, 19));
        assertEquals(rows, compiler.readBackAppended(BASE, temp, List.of(1)));
    }

    private static List<Integer> ids(HellStage row) {
        return row.opening().stream().map(HellStage.Enemy::mekaId).toList();
    }

    @Test
    void challengesKeepEightDistinctPilotsAndAllFiveMirrorsKeepTheirOwnRosters() throws Exception {
        var maps = new HashSet<Integer>();
        var starts = new HashSet<Set<Integer>>();
        var roster = new HashSet<Integer>();
        for (var row : StageProject.nightmare().stages()) {
            assertTrue(NightmareStages.matches(row));
            boolean bfe = Set.of(113, 117, 129, 130, 135).contains(row.slot());
            assertEquals(bfe, Ps2Encounter.recognises(row));
            assertEquals(!bfe && row.slot() != 100, NightmareStages.usesSpecialAi(row));
            var enemies = new java.util.ArrayList<>(row.opening());
            row.waves().forEach(wave -> enemies.addAll(wave.enemies()));
            for (var enemy : enemies) {
                if (NightmareStages.usesSpecialAi(row))
                    assertTrue(NightmareRoster.profile(enemy.mekaId()) > 0, "Missing AI at " + row.slot());
            }
            if (row.slot() <= 100) continue;
            assertTrue(maps.add(row.mapId()));
            assertTrue(starts.add(Set.copyOf(ids(row))));
            assertEquals(101, row.level());
            if (bfe) {
                assertTrue(row.opening().size() <= 4);
                assertEquals(row.slot() == 113 ? 1 : 0, row.waves().size());
                continue;
            }
            assertEquals(4, row.opening().size());
            assertEquals(4, row.waves().size());
            assertTrue(row.enemyAttackPercent() >= 125);
            for (var wave : row.waves()) {
                assertEquals(3, wave.remaining());
                assertEquals(0, wave.delay());
                assertEquals(1, wave.enemies().size());
            }
            assertEquals(8, enemies.stream().map(HellStage.Enemy::mekaId).distinct().count());
            for (var enemy : enemies) {
                assertTrue(enemy.health() >= 900 && enemy.health() <= 999);
                assertEquals(0, enemy.energy());
                roster.add(enemy.mekaId());
            }
        }
        assertEquals(56, maps.size());
        assertEquals(56, starts.size());
        for (int id = 103; id <= 126; id++) assertTrue(roster.contains(id));
    }
}
