package com.giga.nexas.stage.studio;

import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStage.Enemy;
import com.giga.nexas.stage.compiler.HellStage.Wave;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 一次操作的临时工作副本。只在落下鼠标或提交字段时生成历史记录。 */
final class StageEdit {
    int slot, level, mapId, centerX, centerY, bgm, playerEnergy, enemyAttackPercent;
    String title, description;
    final List<Enemy> opening;
    final List<Wave> waves;

    StageEdit(HellStage source) {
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
        waves = new ArrayList<>();
        for (var wave : source.waves()) {
            waves.add(new Wave(wave.remaining(), wave.delay(), new ArrayList<>(wave.enemies())));
        }
    }

    HellStage freeze() {
        var copies = waves.stream().map(w -> new Wave(w.remaining(), w.delay(), List.copyOf(w.enemies()))).toList();
        return new HellStage(slot, title, description, level, mapId, centerX, centerY, bgm,
                playerEnergy, List.copyOf(opening), copies, enemyAttackPercent);
    }

    static HellStage empty(int slot) {
        return new HellStage(slot, "New Stage", "Defeat all enemies.", 101, 4, 1744, 1900, 48, 100,
                List.of(new Enemy(BfeRoster.TOORU, 0, 0, 600, 0)), List.of(), 70);
    }

    // 编辑器把开场阵容视为第 0 波。后续增援的位置完全由游戏分配。
    List<Enemy> units(int wave) {
        return wave == 0 ? opening : waves.get(wave - 1).enemies();
    }

    void enemy(int wave, int index, Enemy value) {
        units(wave).set(index, value);
    }

    void addEnemy(int wave, Enemy value) {
        units(wave).add(value);
    }

    void removeEnemy(int wave, int index) {
        if (units(wave).size() == 1) throw new IllegalArgumentException("Keep at least one enemy or delete the entire wave.");
        units(wave).remove(index);
    }

    void addWave() {
        var captain = opening.get(0);
        var next = new Enemy(captain.mekaId(), 0, 0, captain.health(), captain.energy());
        waves.add(new Wave(0, 60, new ArrayList<>(List.of(next))));
    }

    void moveWave(int from, int to) {
        Collections.swap(waves, from - 1, to - 1);
    }

    void condition(int wave, int remaining, int delay) {
        waves.set(wave - 1, new Wave(remaining, delay, units(wave)));
    }
}
