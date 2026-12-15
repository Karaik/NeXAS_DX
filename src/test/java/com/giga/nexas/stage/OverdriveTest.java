package com.giga.nexas.stage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.compiler.HellStage;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OverdriveTest {
    @Test
    void campaignIsPlayableAsTwentyDifferentEncounters() throws Exception {
        var stream = getClass().getResourceAsStream("/stage/overdrive.json");
        assertNotNull(stream, "示例工程必须随编辑器发布");
        var json = new ObjectMapper();
        var rows = json.readTree(stream).required("stages");
        assertEquals(20, rows.size());
        var maps = new HashSet<Integer>();
        var captains = new HashSet<Integer>();
        var titles = new HashSet<String>();
        var charset = Charset.forName("windows-31j");
        for (int i = 0; i < rows.size(); i++) {
            var stage = json.treeToValue(rows.get(i), HellStage.class);
            assertEquals(i + 1, stage.slot());
            assertEquals(101, stage.level());
            assertTrue(maps.add(stage.mapId()));
            assertTrue(titles.add(stage.title()));
            assertTrue(charset.newEncoder().canEncode(stage.title() + stage.description()));
            assertTrue(stage.title().getBytes(charset).length <= 30);
            assertTrue(stage.description().getBytes(charset).length <= 210);
            assertTrue(stage.mapId() >= 372 && stage.mapId() <= 507, stage.title());
            assertEquals(2, stage.opening().size(), stage.title());
            assertTrue(captains.add(stage.opening().get(0).mekaId()));
            var a = stage.opening().get(0);
            var b = stage.opening().get(1);
            double separation = Math.hypot(a.x() - b.x(), a.y() - b.y());
            assertTrue(separation >= 100 && separation <= 165, stage.title());
            assertFalse(stage.waves().isEmpty());
            var positions = new HashSet<String>();
            var types = new HashSet<Integer>();
            for (var enemy : stage.opening()) {
                assertTrue(types.add(enemy.mekaId()), stage.title());
                assertTrue(positions.add(enemy.x() + "," + enemy.y()));
            }
            int prepared = 0;
            for (var wave : stage.waves()) {
                assertTrue(wave.delay() > 0);
                assertTrue(wave.remaining() <= 1, "The player must defeat an enemy before reinforcements.");
                assertTrue(wave.remaining() + wave.enemies().size() <= 2, stage.title());
                for (var enemy : wave.enemies()) {
                    assertTrue(types.add(enemy.mekaId()), stage.title());
                    assertEquals(0, enemy.x());
                    assertEquals(0, enemy.y());
                    prepared++;
                }
            }
            assertEquals(4, types.size(), stage.title());
            assertEquals(2, prepared, stage.title());
        }
        assertEquals(Set.of(10, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113,
                77, 76, 65, 56, 33, 39, 53, 35), captains);
    }
}
