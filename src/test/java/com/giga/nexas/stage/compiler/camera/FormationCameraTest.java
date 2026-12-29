package com.giga.nexas.stage.compiler.camera;

import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.studio.StageProject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FormationCameraTest {
    @Test
    void allOpeningUnitsHaveRoomAboveTheHeadAndBesideTheFeet() throws Exception {
        var stages = StageProject.nightmare().stages();
        assertEquals(156, stages.size());
        for (var stage : stages) {
            var shots = FormationCamera.plan(stage);
            assertTrue(shots.size() <= stage.opening().size());
            for (var shot : shots) {
                assertTrue(shot.endPercent() >= 75 && shot.endPercent() <= shot.percent());
                assertTrue(shot.percent() <= 165);
                assertTrue(stage.opening().stream().anyMatch(e -> visible(stage, e, shot)),
                        "Empty shot at " + stage.slot());
            }
            for (var enemy : stage.opening()) {
                assertTrue(shots.stream().anyMatch(s -> visible(stage, enemy, s)),
                        "Off camera at " + stage.slot() + ": " + enemy);
            }
        }
    }

    private boolean visible(HellStage stage, HellStage.Enemy unit, FormationCamera.Shot shot) {
        long x = stage.centerX() + (long) unit.x() - shot.centerX();
        long y = stage.centerY() + (long) unit.y() - shot.centerY();
        return (Math.abs(x) + 82) * shot.percent() <= 40000
                && (y - 104) * shot.percent() >= -30000 && (y + 40) * shot.percent() <= 30000;
    }

    @Test
    void sixUnitArcIsOneShotButTheLongRangeSiegeUsesCuts() throws Exception {
        var rows = StageProject.nightmare().stages();
        var arc = FormationCamera.plan(rows.get(67));
        assertEquals(List.of(new FormationCamera.Shot(1400, 3268, 101)), arc);
        var siege = FormationCamera.plan(rows.get(35));
        assertEquals(6, siege.size());
        assertTrue(siege.stream().allMatch(s -> s.percent() >= 100));
        assertEquals(100, FormationCamera.hold(1, false));
        assertEquals(35, FormationCamera.hold(siege.size(), true));
    }

    @Test
    void cutsKeepAtLeastSixtyFramesBetweenPlayerControlAndTheEarliestCpuAttack() {
        for (boolean ground : List.of(false, true)) {
            for (int count = 1; count <= 8; count++) {
                int hold = FormationCamera.hold(count, ground);
                assertTrue(hold > 0);
                assertEquals(0, hold % 5);
                int control = (ground ? 51 : 121) + count * hold * 3 / 5;
                assertTrue(241 - control >= 60, "shots " + count + ", ground " + ground);
            }
        }
    }

    @Test
    void aRebasedFormationAndReservesCannotMoveTheCameraAwayFromTheSameActors() {
        var a = new HellStage(1, "A", "", 101, 70, 1900, 1700, 20, 0,
                List.of(new HellStage.Enemy(18, -600, 500, 300, 0)), List.of());
        var b = new HellStage(2, "B", "", 101, 70, 1300, 2200, 20, 0,
                List.of(new HellStage.Enemy(18, 0, 0, 300, 0)),
                List.of(new HellStage.Wave(0, 0, List.of(new HellStage.Enemy(26, 0, 0, 300, 0)))));
        assertEquals(FormationCamera.plan(a), FormationCamera.plan(b));
    }
}
