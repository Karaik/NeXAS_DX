package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;
import com.giga.nexas.stage.project.StageProject;

import java.util.List;
import java.util.function.Consumer;

/**
 * 一份打开的工程及选中位置。行号与游戏关卡号无关，第 0 波为首发，机体 -1 为玩家。
 * 所有修改先交给历史记录验证，成功后再移动选中位置。图形和纯文本视图共用这些操作。
 */
public final class StageEditor {
    private final ProjectHistory history;
    private int row, wave, unit;

    public StageEditor(StageProject initial) {
        history = new ProjectHistory(initial);
    }

    public StageProject project() { return history.current(); }
    public HellStage stage() { return project().stages().get(row); }
    public int row() { return row; }
    public int wave() { return wave; }
    public int unit() { return unit; }
    public boolean dirty() { return history.dirty(); }
    public boolean canUndo() { return history.canUndo(); }
    public boolean canRedo() { return history.canRedo(); }
    public void markSaved() { history.markSaved(); }

    public List<Enemy> members() {
        return wave == 0 ? stage().opening() : stage().waves().get(wave - 1).enemies();
    }

    public void navigate(int index) {
        if (index < 0 || index >= project().stages().size()) throw new IllegalArgumentException("Invalid stage row.");
        row = index;
        wave = unit = 0;
    }

    public void selectWave(int index) {
        if (index < 0 || index > stage().waves().size()) throw new IllegalArgumentException("Invalid wave.");
        wave = index;
        unit = 0;
    }

    public void selectUnit(int index) {
        if (index < 0 || index >= members().size()) throw new IllegalArgumentException("Invalid unit.");
        unit = index;
    }

    public void selectOnMap(int index) {
        if (index < -1 || index >= stage().opening().size()) throw new IllegalArgumentException("Invalid map selection.");
        wave = 0;
        unit = index;
    }

    public void rename(String name) {
        history.change(new StageProject(name, project().stages(), project().append()));
    }

    public void append(boolean value) {
        history.change(new StageProject(project().name(), project().stages(), value));
    }

    public void renumber() {
        history.renumber();
    }

    public void insert(boolean duplicate) {
        history.add(row, duplicate);
        navigate(row + 1);
    }

    public void delete() {
        if (project().stages().size() == 1) throw new IllegalArgumentException("Keep at least one stage in the project.");
        history.remove(row);
        navigate(Math.min(row, project().stages().size() - 1));
    }

    public void undo() {
        history.undo();
        reconcile();
    }

    public void redo() {
        history.redo();
        reconcile();
    }

    private void reconcile() {
        row = Math.min(row, project().stages().size() - 1);
        wave = Math.min(wave, stage().waves().size());
        unit = Math.min(unit, members().size() - 1);
    }

    public void applyScript(HellStage result) {
        history.replace(row, result);
        selectWave(0);
    }

    public void change(Consumer<StageEdit> update) {
        var draft = new StageEdit(stage());
        update.accept(draft);
        history.replace(row, draft.freeze());
        reconcile();
    }

    public void addWave() {
        change(StageEdit::addWave);
        selectWave(stage().waves().size());
    }

    public void moveWave(int direction) {
        int to = wave + direction;
        if (wave == 0 || to < 1 || to > stage().waves().size()) {
            throw new IllegalArgumentException("Select a reinforcement wave within the timeline.");
        }
        change(draft -> draft.moveWave(wave, to));
        selectWave(to);
    }

    public void removeWave() {
        if (wave == 0) return;
        change(draft -> draft.waves.remove(wave - 1));
        unit = 0;
    }

    public void addUnit() {
        if (wave == 0) {
            var position = Formation.freePosition(stage().opening());
            addAt(stage().centerX() + position.x(), stage().centerY() + position.y());
        } else {
            var source = members().get(unit);
            change(draft -> draft.addEnemy(wave, new Enemy(source.mekaId(), 0, 0, source.health(), source.energy())));
            selectUnit(members().size() - 1);
        }
    }

    public void removeUnit() {
        if (unit >= 0) change(draft -> draft.removeEnemy(wave, unit));
    }

    public void moveOnMap(int index, int x, int y) {
        change(draft -> {
            if (index < 0) {
                draft.centerX = x;
                draft.centerY = y - StageFormat.PLAYER_OFFSET_Y;
            } else {
                var old = draft.opening.get(index);
                draft.enemy(0, index, new Enemy(old.mekaId(), x - draft.centerX,
                        y - draft.centerY, old.health(), old.energy()));
            }
        });
    }

    public void addAt(int x, int y) {
        var opening = stage().opening();
        int id = opening.get(Math.max(0, Math.min(opening.size() - 1, unit))).mekaId();
        change(draft -> draft.addEnemy(0, new Enemy(id, x - draft.centerX, y - draft.centerY, 500, 0)));
        selectOnMap(opening.size());
    }
}
