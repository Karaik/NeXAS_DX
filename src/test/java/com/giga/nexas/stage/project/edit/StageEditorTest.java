package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 完全不启动 JavaFX，覆盖图形、表单及脚本共用的选中位置和撤销行为。 */
class StageEditorTest {
    private static StageEditor single() {
        return new StageEditor(new StageProject("Test", List.of(StageEdit.empty(1))));
    }

    private static HellStage external(List<Enemy> opening, List<Wave> waves) {
        return new HellStage(1, "External", "Test", 70, 4, 1500, 1300, 48, 0, opening, waves);
    }

    @Test
    void mutableCallerListsCannotChangeTheSavedProjectOrUndoRecords() {
        var input = new ArrayList<>(StageEdit.empty(1).opening());
        var editor = new StageEditor(new StageProject("Test", List.of(external(input, List.of()))));
        input.clear();
        assertEquals(1, editor.members().size());
        assertFalse(editor.dirty());

        var units = new ArrayList<>(editor.members());
        var waves = new ArrayList<>(List.of(new Wave(0, 10, units)));
        editor.applyScript(external(editor.members(), waves));
        units.clear();
        waves.clear();
        assertEquals(1, editor.stage().waves().get(0).enemies().size());
        editor.undo();
        assertTrue(editor.stage().waves().isEmpty());
        assertFalse(editor.dirty());
        editor.redo();
        assertEquals(1, editor.stage().waves().get(0).enemies().size());
    }

    @Test
    void failedChangesPreserveSelectionProjectAndRedoBranch() {
        var editor = single();
        editor.addWave();
        editor.addUnit();
        editor.undo();
        var before = editor.project();
        assertThrows(IllegalArgumentException.class, () -> editor.change(draft -> draft.setLevel(102)));
        assertThrows(IllegalArgumentException.class, () -> editor.moveWave(-1));
        assertThrows(IllegalArgumentException.class, editor::removeUnit);
        assertThrows(IllegalArgumentException.class, editor::delete);
        assertThrows(IllegalArgumentException.class, () -> editor.addAt(-1, -1));
        assertSame(before, editor.project());
        assertTrue(editor.canRedo());
        assertEquals(1, editor.wave());
        assertEquals(0, editor.unit());
        editor.redo();
        assertEquals(2, editor.members().size());
    }

    @Test
    void waveReorderRemovalAndUndoKeepTheSelectionUsable() {
        var editor = single();
        editor.addWave();
        editor.change(draft -> draft.setDelay(1, 0));
        editor.change(draft -> draft.setRemaining(1, 99));
        assertEquals(1, editor.stage().waves().get(0).delay());
        editor.addWave();
        editor.moveWave(-1);
        assertEquals(1, editor.wave());
        assertEquals(99, editor.stage().waves().get(1).remaining());
        editor.addUnit();
        assertEquals(1, editor.unit());
        editor.removeUnit();
        assertEquals(0, editor.unit());
        editor.removeWave();
        assertEquals(1, editor.wave());
        editor.removeWave();
        assertEquals(0, editor.wave());
        editor.undo();
        assertEquals(1, editor.stage().waves().size());
        editor.selectWave(1);
        editor.redo();
        assertEquals(0, editor.wave());
    }

    @Test
    void mapDragAndAutoPlacementKeepThePlayerClearAndEnforceEightStarters() {
        var editor = single();
        editor.selectOnMap(-1);
        editor.moveOnMap(-1, 1200, 1900);
        assertEquals(1200, editor.stage().centerX());
        assertEquals(1500, editor.stage().centerY());
        editor.addUnit();
        editor.moveOnMap(1, 1100, 1540);
        var moved = editor.members().get(1);
        assertEquals(-100, moved.x());
        assertEquals(40, moved.y());
        while (editor.members().size() < 8) {
            var previous = editor.members();
            editor.addUnit();
            var added = editor.members().get(editor.unit());
            assertTrue(Math.hypot(added.x(), added.y() - 400) >= 120);
            for (var other : previous) {
                assertTrue(Math.hypot(added.x() - other.x(), added.y() - other.y()) >= 120);
            }
        }
        assertThrows(IllegalArgumentException.class, editor::addUnit);
        assertEquals(8, editor.members().size());
        assertEquals(7, editor.unit());
    }

    @Test
    void navigationInsertionAndSavingUseListIndicesInsteadOfGameSlots() {
        var editor = single();
        editor.change(draft -> draft.setSlot(90));
        editor.insert(true);
        assertEquals(1, editor.row());
        assertEquals(1, editor.stage().slot());
        editor.addWave();
        editor.navigate(0);
        assertEquals(0, editor.wave());
        assertEquals(90, editor.stage().slot());
        editor.delete();
        assertEquals(0, editor.row());
        assertEquals(1, editor.stage().slot());
        editor.markSaved();
        editor.rename("New name");
        assertTrue(editor.dirty());
        editor.undo();
        assertFalse(editor.dirty());
        editor.append(false);
        assertFalse(editor.canRedo());
        assertFalse(editor.project().append());
    }
}
