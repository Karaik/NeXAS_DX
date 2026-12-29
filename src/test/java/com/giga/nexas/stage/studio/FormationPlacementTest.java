package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.stage.archive.StageExporter;
import com.giga.nexas.stage.game.FormationPlacement;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.project.edit.StageEdit;

import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.stage.Stage;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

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

    private static GameLibrary.Terrain fromOrigin(int rows) {
        return new GameLibrary.Terrain(64, rows, 0, 0, 1024, 16 * rows, new byte[64 * rows], "", null, null);
    }

    @Test void firstTileStillRequiresPositiveEnemyCoordinates() {
        var terrain = fromOrigin(64);
        var edit = new StageEdit(StageEdit.empty(1));
        edit.enemy(0, 0, new HellStage.Enemy(114, -900, -450, 600, 0));
        var point = FormationPlacement.suggest(4, terrain, edit.freeze().opening());
        assertEquals(new FormationPlacement.Point(901, 451), point);
        edit.setCenterX(point.x());
        edit.setCenterY(point.y());
        assertDoesNotThrow(() -> new StageProject("Edge", List.of(edit.freeze())).checked());
        edit.setCenterX(900);
        assertTrue(FormationPlacement.warning(terrain, edit.freeze()).contains("Enemy 1 outside map"));
    }

    @Test void exactCenterAndHintCannotPlaceAnEnemyAtZero() throws Exception {
        var centered = List.of(new HellStage.Enemy(114, -512, -312, 600, 0));
        assertEquals(new FormationPlacement.Point(513, 313), FormationPlacement.suggest(4, fromOrigin(64), centered));
        var sample = StageProject.example().stages().get(0);
        var terrain = new GameLibrary.Terrain(256, 256, 0, 0, 4096, 4096, new byte[256 * 256], "", null, null);
        var edge = List.of(new HellStage.Enemy(114, -sample.centerX(), 0, 600, 0));
        var position = FormationPlacement.suggest(sample.mapId(), terrain, edge);
        assertTrue(position.x() - sample.centerX() > 0);
    }

    @Test void centerItselfMustBePositiveEvenWhenAllEnemiesAreBelowIt() {
        var shifted = List.of(new HellStage.Enemy(114, 0, 150, 600, 0));
        assertEquals(8, FormationPlacement.suggest(4, fromOrigin(26), shifted).y());
        assertThrows(IllegalArgumentException.class, () -> FormationPlacement.suggest(4, fromOrigin(25), shifted));
    }

    @Test void extremeOffsetsFailAsAnImpossibleLayoutBeforeCandidateAllocation() {
        for (int delta : new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE + 2, Integer.MAX_VALUE}) {
            var enemy = new HellStage.Enemy(114, delta, 0, 600, 0);
            assertThrows(IllegalArgumentException.class, () -> FormationPlacement.suggest(4, arena(0), List.of(enemy)));
        }
    }

    @Test void rejectedMapChangeKeepsTheOriginalAndTheValidationMessage() throws Exception {
        var test = new FutureTask<Void>(() -> {
            var original = new StageProject("Edge", List.of(StageEdit.empty(1))).checked();
            var view = new StudioView(new Stage(), original, new SfwMode(List.of("--sfw")));
            try {
                view.applyFormation(4, new FormationPlacement.Point(0, 120));
                assertSame(original, view.project());
                assertFalse(view.dirty());
                var status = (Label) view.lookup(".status");
                assertTrue(status.getStyleClass().contains("error"));
                assertFalse(status.getText().contains("Formation moved"));
                view.applyFormation(4, new FormationPlacement.Point(1, 120));
                assertEquals(1, view.stage().centerX());
                assertFalse(status.getStyleClass().contains("error"));
            } finally {
                view.close();
            }
            return null;
        });
        try {
            Platform.runLater(test);
        } catch (IllegalStateException notStarted) {
            Platform.startup(test);
        }
        test.get(30, TimeUnit.SECONDS);
    }

    @Test void flagsAreWarningsButInvalidBoundsStillFail() {
        var stage = new StageEdit(StageEdit.empty(1));
        var terrain = arena(48);
        var p = FormationPlacement.suggest(4, terrain, stage.freeze().opening());
        stage.setCenterX(p.x());
        stage.setCenterY(p.y());
        String note = FormationPlacement.warning(terrain, stage.freeze());
        assertTrue(note.contains("Player") && note.contains("Enemy 1") && note.contains("48"), note);
        assertTrue(terrain.contains(p.x(), p.y() + 400));
        stage.addEnemy(0, new HellStage.Enemy(115, 1500, 0, 800, 0));
        assertThrows(IllegalArgumentException.class, () -> FormationPlacement.suggest(4, terrain, stage.freeze().opening()));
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
            edit.setMapId(map.id());
            edit.setCenterX((terrain.left() + terrain.right()) / 2);
            edit.setCenterY((terrain.top() + terrain.bottom()) / 2 - 200);
            if (!FormationPlacement.warning(terrain, edit.freeze()).isEmpty()) geometric++;
            edit.setCenterX(position.x());
            edit.setCenterY(position.y());
            var row = edit.freeze();
            StageExporter.validateMapBounds(library, java.util.List.of(row));
            assertEquals(boss.opening(), row.opening());
            if (!FormationPlacement.warning(terrain, row).isEmpty()) flagged++;
            count++;
        }
        System.out.printf("Boss formation on %d BHE maps, flagged layouts %d -> %d%n", count, geometric, flagged);
        assertEquals(library.mod().contains("bhe_mapB06_HellGate02.map") ? 114 : 112, count);
        assertTrue(flagged <= 7 && geometric >= 62);
    }
}
