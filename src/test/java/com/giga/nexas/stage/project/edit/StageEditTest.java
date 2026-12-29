package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StageEditTest {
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
}
