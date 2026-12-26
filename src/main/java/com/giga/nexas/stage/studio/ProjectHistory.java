package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.stream.IntStream;

/** 快照共享未修改的关卡。每次编辑都能整体撤销，包括阵容、增援和地图切换。 */
final class ProjectHistory {
    private StageProject saved, current;
    private final Deque<StageProject> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    ProjectHistory(StageProject initial) {
        saved = current = initial.checked();
    }

    StageProject current() { return current; }
    boolean dirty() { return !current.equals(saved); }
    void markSaved() { saved = current; }
    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }

    void undo() {
        if (canUndo()) {
            redo.push(current);
            current = undo.pop();
        }
    }

    void redo() {
        if (canRedo()) {
            undo.push(current);
            current = redo.pop();
        }
    }

    void change(StageProject next) {
        if (next.equals(current)) return;
        next.checked();
        undo.push(current);
        if (undo.size() > 120) undo.removeLast();
        current = next;
        redo.clear();
    }

    void replace(int index, HellStage stage) {
        var stages = new ArrayList<>(current.stages());
        stages.set(index, stage);
        change(new StageProject(current.name(), stages));
    }

    void add(int after, boolean duplicate) {
        var stages = new ArrayList<>(current.stages());
        int slot = IntStream.rangeClosed(1, HellStageCompiler.MAX_APPENDED_STAGES).filter(id -> stages.stream().noneMatch(s -> s.slot() == id))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("No free stage slots remain."));
        var edit = new StageEdit(duplicate ? stages.get(after) : StageEdit.empty(slot));
        edit.slot = slot;
        stages.add(after + 1, edit.freeze());
        change(new StageProject(current.name(), stages));
    }

    void remove(int index) {
        var stages = new ArrayList<>(current.stages());
        stages.remove(index);
        change(new StageProject(current.name(), stages));
    }

    void renumber() {
        var result = new ArrayList<HellStage>();
        for (var stage : current.stages()) {
            var edit = new StageEdit(stage);
            edit.slot = result.size() + 1;
            result.add(edit.freeze());
        }
        change(new StageProject(current.name(), result));
    }
}
