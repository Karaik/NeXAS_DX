package com.giga.nexas.stage.project.edit;

import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** 一次操作的临时工作副本。只在落下鼠标或提交字段时生成历史记录。 */
public final class StageEdit {
    int slot, level, mapId, centerX, centerY, bgm, playerEnergy, enemyAttackPercent;
    String title, description;
    final List<Enemy> opening;
    final List<Wave> waves;

    public StageEdit(HellStage source) {
        slot = source.slot();
        title = source.title();
        description = source.description();
        level = source.level();
        mapId = source.mapId();
        centerX = source.centerX();
        centerY = source.centerY();
        bgm = source.bgm();
        playerEnergy = source.playerEnergy();
        enemyAttackPercent = source.enemyAttackPercent();
        opening = new ArrayList<>(source.opening());
        waves = new ArrayList<>(source.waves());
    }

    public HellStage freeze() {
        return new HellStage(slot, title, description, level, mapId, centerX, centerY, bgm,
                playerEnergy, opening, waves, enemyAttackPercent);
    }

    public static HellStage empty(int slot) {
        return new HellStage(slot, "New Stage", "Defeat all enemies.", 32, 4, 1744, 1900, 48, 100,
                List.of(new Enemy(BfeRoster.TOORU, 0, 0, 600, 0)), List.of(), 70);
    }

    public void setSlot(int value) { slot = value; }
    public void setTitle(String value) { title = value; }
    public void setDescription(String value) { description = value; }
    public void setLevel(int value) { level = value; }
    public void setMapId(int value) { mapId = value; }
    public void setCenterX(int value) { centerX = value; }
    public void setCenterY(int value) { centerY = value; }
    public void setBgm(int value) { bgm = value; }
    public void setPlayerEnergy(int value) { playerEnergy = value; }
    public void setEnemyAttackPercent(int value) { enemyAttackPercent = value; }

    public void setRemaining(int wave, int remaining) {
        int delay = waves.get(wave - 1).delay();
        condition(wave, remaining, Math.max(remaining == StageFormat.TIMED ? 1 : 0, delay));
    }

    public void setDelay(int wave, int delay) {
        condition(wave, waves.get(wave - 1).remaining(), delay);
    }

    public Enemy enemy(int wave, int index) {
        return units(wave).get(index);
    }

    // 编辑器把开场阵容视为第 0 波。后续增援的位置完全由游戏分配。
    private List<Enemy> units(int wave) {
        return wave == 0 ? opening : waves.get(wave - 1).enemies();
    }

    /** 单独替换受影响的一波，其余增援继续使用已验证的快照。 */
    private void updateUnits(int wave, Consumer<List<Enemy>> update) {
        if (wave == 0) {
            update.accept(opening);
            return;
        }
        var previous = waves.get(wave - 1);
        var enemies = new ArrayList<>(previous.enemies());
        update.accept(enemies);
        waves.set(wave - 1, new Wave(previous.remaining(), previous.delay(), enemies));
    }

    public void enemy(int wave, int index, Enemy value) {
        updateUnits(wave, units -> units.set(index, value));
    }

    public void addEnemy(int wave, Enemy value) {
        updateUnits(wave, units -> units.add(value));
    }

    public void removeEnemy(int wave, int index) {
        if (units(wave).size() == 1) throw new IllegalArgumentException("Keep at least one enemy or delete the entire wave.");
        updateUnits(wave, units -> units.remove(index));
    }

    public void addWave() {
        var captain = opening.get(0);
        var next = new Enemy(captain.mekaId(), 0, 0, captain.health(), captain.energy());
        waves.add(new Wave(0, 60, List.of(next)));
    }

    void moveWave(int from, int to) {
        Collections.swap(waves, from - 1, to - 1);
    }

    public void condition(int wave, int remaining, int delay) {
        waves.set(wave - 1, new Wave(remaining, delay, units(wave)));
    }
}
