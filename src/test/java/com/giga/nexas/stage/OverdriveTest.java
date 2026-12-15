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
            assertTrue(stage.opening().size() >= 3);
            assertTrue(captains.add(stage.opening().get(0).mekaId()));
            assertTrue(stage.waves().size() >= 2);
            var positions = new HashSet<String>();
            var types = new HashSet<Integer>();
            for (var enemy : stage.opening()) {
                types.add(enemy.mekaId());
                assertTrue(positions.add(enemy.x() + "," + enemy.y()));
            }
            int prepared = 0;
            for (var wave : stage.waves()) {
                assertTrue(wave.delay() > 0);
                for (var enemy : wave.enemies()) {
                    types.add(enemy.mekaId());
                    assertEquals(0, enemy.x());
                    assertEquals(0, enemy.y());
                    prepared++;
                }
            }
            assertTrue(types.size() <= 8 && prepared <= 11, stage.title());
        }
        assertEquals(Set.of(10, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113,
                77, 76, 65, 56, 33, 39, 53, 35), captains);
    }
}
