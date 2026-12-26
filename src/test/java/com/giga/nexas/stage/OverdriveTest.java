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
    void campaignIsPlayableAsFiftyDifferentEncounters() throws Exception {
        var stream = getClass().getResourceAsStream("/stage/overdrive.json");
        assertNotNull(stream, "示例工程必须随编辑器发布");
        var json = new ObjectMapper();
        var rows = json.readTree(stream).required("stages");
        assertEquals(50, rows.size());
        var levels = new HashSet<Integer>();
        var maps = new HashSet<Integer>();
        var captains = new HashSet<Integer>();
        var titles = new HashSet<String>();
        var charset = Charset.forName("windows-31j");
        for (int i = 0; i < rows.size(); i++) {
            var stage = json.treeToValue(rows.get(i), HellStage.class);
            assertEquals(i + 1, stage.slot());
            assertTrue(stage.level() > 0 && stage.level() <= 101);
            levels.add(stage.level());
            assertTrue(maps.add(stage.mapId()));
            assertTrue(titles.add(stage.title()));
            assertTrue(charset.newEncoder().canEncode(stage.title() + stage.description()));
            assertTrue(stage.title().getBytes(charset).length <= 30);
            assertTrue(stage.description().getBytes(charset).length <= 210);
            assertTrue(stage.mapId() >= 372 && stage.mapId() <= 507, stage.title());
            assertEquals(4, stage.opening().size(), stage.title());
            assertTrue(stage.waves().isEmpty(), "OVERDRIVE has no additional reinforcements.");
            if (i < 24) assertTrue(captains.add(stage.opening().get(0).mekaId()));
            assertEquals(70, stage.enemyAttackPercent());
            var types = new HashSet<Integer>();
            for (int first = 0; first < stage.opening().size(); first++) {
                var a = stage.opening().get(first);
                assertEquals(0, a.energy());
                assertTrue(types.add(a.mekaId()), "Repeated enemy in " + stage.title());
                assertTrue(stage.opening().stream().anyMatch(b -> b.x() == -a.x() && b.y() == a.y()),
                        "Missing mirrored position in " + stage.title());
                assertTrue(Math.abs(a.x()) <= 100, stage.title());
                for (int other = 0; other < first; other++) {
                    var b = stage.opening().get(other);
                    double separation = Math.hypot(a.x() - b.x(), a.y() - b.y());
                    assertTrue(separation >= 70 && separation <= 200, "Formation spacing in " + stage.title());
                }
            }
        }
        assertEquals(Set.of(103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113,
                114, 115, 116, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126), captains);
        assertTrue(levels.size() >= 20);
    }
}
