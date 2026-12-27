package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.StageMaps;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FormationPlacementTest {
    private static GameLibrary.Terrain arena(int flags) {
        byte[] tiles = new byte[64 * 64];
        Arrays.fill(tiles, (byte) flags);
        return new GameLibrary.Terrain(64, 64, 16, 16, 1008, 1008, tiles, "", null, null);
    }

    @Test void offsetsAndPlayerAreCheckedEvenWhenTheEnemyCenterIsClear() {
        var terrain = arena(0);
        var stage = StageEdit.empty(1);
        var center = FormationPlacement.suggest(4, terrain, stage.opening());
        assertEquals(512, center.x());
        assertEquals(312, center.y());
        terrain.tiles()[44 * 64 + 32] = 48;
        var clear = FormationPlacement.suggest(4, terrain, stage.opening());
        assertNotEquals(center, clear);
        assertEquals(0, terrain.flag(clear.x(), clear.y() + 400));
        assertEquals(0, terrain.flag(clear.x(), clear.y()));
        assertTrue(Math.abs(512 - clear.x()) + Math.abs(312 - clear.y()) < 32);
    }

    @Test void flagsAreWarningsButInvalidBoundsStillFail() {
        var stage = new StageEdit(StageEdit.empty(1));
        var terrain = arena(48);
        var p = FormationPlacement.suggest(4, terrain, stage.opening);
        stage.centerX = p.x();
        stage.centerY = p.y();
        String note = FormationPlacement.warning(terrain, stage.freeze());
        assertTrue(note.contains("Player") && note.contains("Enemy 1") && note.contains("48"), note);
        assertTrue(terrain.contains(p.x(), p.y() + 400));
        stage.opening.add(new HellStage.Enemy(115, 1500, 0, 800, 0));
        assertThrows(IllegalArgumentException.class, () -> FormationPlacement.suggest(4, terrain, stage.opening));
    }

    @Test void campaignHintsAndAllBheMapsKeepTheBossFormationIntact() throws Exception {
        Path game = Path.of("target/bhe-user-playable/game");
        assumeTrue(Files.isRegularFile(game.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(game);
        var boss = StageProject.example().stages().get(49);
        var arena = library.terrain(library.map(422));
        assertEquals(48, arena.flag(1904, 4600));
        var preferred = FormationPlacement.suggest(422, arena, boss.opening());
        assertEquals(1640, preferred.x());
        assertEquals(5640, preferred.y());
        int count = 0, flagged = 0, geometric = 0;
        for (var map : library.maps()) {
            if (!StageMaps.isBhe(map.id())) continue;
            var terrain = library.terrain(map);
            var position = FormationPlacement.suggest(map.id(), terrain, boss.opening());
            var edit = new StageEdit(boss);
            edit.mapId = map.id();
            edit.centerX = (terrain.left() + terrain.right()) / 2;
            edit.centerY = (terrain.top() + terrain.bottom()) / 2 - 200;
            if (!FormationPlacement.warning(terrain, edit.freeze()).isEmpty()) geometric++;
            edit.centerX = position.x();
            edit.centerY = position.y();
            var row = edit.freeze();
            StageExporter.validateMapBounds(library, java.util.List.of(row));
            assertEquals(boss.opening(), row.opening());
            if (!FormationPlacement.warning(terrain, row).isEmpty()) flagged++;
            count++;
        }
        System.out.printf("Boss formation on %d BHE maps, flagged layouts %d -> %d%n", count, geometric, flagged);
        assertEquals(112, count);
        assertTrue(flagged <= 7 && geometric >= 62);
    }
}
