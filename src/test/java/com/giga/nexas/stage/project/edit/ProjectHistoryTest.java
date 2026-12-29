package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectHistoryTest {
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
    void frozenExampleDoesNotLeakAnEditOrAcceptListMutation() throws Exception {
        var example = StageProject.example();
        var original = example.stages().get(0);
        assertThrows(UnsupportedOperationException.class, () -> original.opening().clear());
        assertThrows(UnsupportedOperationException.class, () -> original.waves().clear());
        var history = new ProjectHistory(example);
        var edit = new StageEdit(original);
        edit.addWave();
        history.replace(0, edit.freeze());
        var wave = history.current().stages().get(0).waves().get(0);
        assertThrows(UnsupportedOperationException.class, () -> wave.enemies().clear());
        assertEquals(original, StageProject.example().stages().get(0));
    }

    @Test
    void fieldAndBatchValidationAgreeAndHistoryRemainsBounded() throws Exception {
        var sample = StageProject.example();
        var history = new ProjectHistory(sample);
        for (int i = 0; i < 500; i++) {
            var edit = new StageEdit(history.current().stages().get(0));
            edit.level = i % 102;
            history.replace(0, edit.freeze());
        }
        for (int i = 0; i < 120; i++) {
            assertTrue(history.canUndo());
            history.undo();
        }
        assertFalse(history.canUndo());
        var unchanged = history.current();
        for (int invalid : List.of(-1, 102, Integer.MAX_VALUE)) {
            var edit = new StageEdit(unchanged.stages().get(0));
            edit.level = invalid;
            assertThrows(IllegalArgumentException.class, () -> history.replace(0, edit.freeze()));
            assertSame(unchanged, history.current());
        }
        var copy = new StageEdit(unchanged.stages().get(0));
        copy.slot = 50;
        assertThrows(IllegalArgumentException.class, () -> history.replace(0, copy.freeze()));
        assertTrue(history.canRedo());
        assertSame(unchanged, history.current());
    }
}
