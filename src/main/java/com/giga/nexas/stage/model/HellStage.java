package com.giga.nexas.stage.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一行地狱选关信息与对应的完整战斗脚本。slot 从 1 开始，level 使用原版地狱度 0～101。
 * 标题、说明按 Windows-31J 保存，分别最多 30、210 字节。说明中以 {@code @n} 换行。
 * 覆盖模式使用 1～100，追加模式从 1 连续编号并受 {@link StageFormat#APPENDED_CAPACITY} 限制。
 * centerX、centerY 为地图上的敌阵中心，玩家使用选机结果，出生在中心向下 400 的位置。
 * 支持原版 1～70 和组合版的 BHE 地图 372～507、BFE 地图 509～513、曲目 0～91（原版）和 92～124（NIGHTMARE）。playerEnergy 为玩家初始能量（0～200）。
 * enemyAttackPercent 是敌方的打击和射击攻击参数，以 100 为基准，玩家不参与。
 * 开场 1～8 台，后备合计最多 11 台，每关最多 8 种不同机体。
 */
public record HellStage(
        int slot,
        String title,
        String description,
        int level,
        int mapId,
        int centerX,
        int centerY,
        int bgm,
        int playerEnergy,
        List<Enemy> opening,
        List<Wave> waves,
        int enemyAttackPercent
) {
    /** Discard mutable editor and JSON lists before sharing or caching a stage. */
    public HellStage snapshot() {
        var reserves = waves.stream()
                .map(w -> new Wave(w.remaining(), w.delay(), List.copyOf(w.enemies()))).toList();
        return new HellStage(slot, title, description, level, mapId, centerX, centerY, bgm,
                playerEnergy, List.copyOf(opening), reserves, enemyAttackPercent);
    }

    /** 菜单和资源装卸必须按第一次出现的顺序合并相同机型。 */
    public Map<Integer, Integer> roster() {
        var counts = new LinkedHashMap<Integer, Integer>();
        opening.forEach(e -> counts.merge(e.mekaId(), 1, Integer::sum));
        for (var wave : waves) {
            wave.enemies().forEach(e -> counts.merge(e.mekaId(), 1, Integer::sum));
        }
        return Collections.unmodifiableMap(counts);
    }

    /** 旧工程没有关卡级攻击调整，保持原先的出招数值。 */
    public HellStage(int slot, String title, String description, int level, int mapId,
                     int centerX, int centerY, int bgm, int playerEnergy,
                     List<Enemy> opening, List<Wave> waves) {
        this(slot, title, description, level, mapId, centerX, centerY, bgm,
                playerEnergy, opening, waves, 100);
    }

    /**
     * mekaId 为组合包 MekaGroup 下标（0～126）。开场机的 x、y 为相对敌阵中心的偏移，
     * 增援由引擎分配位置，两个偏移均填 0。health 使用脚本生命参数 1～999，energy 为 0～200。
     */
    public record Enemy(int mekaId, int x, int y, int health, int energy) {
    }

    /**
     * 按先后顺序登记增援，每波 1～8 台。remaining 是剩余敌机数门槛（0～8），0 为清场，99 为仅计时。
     * delay 是门槛满足后的等待帧数（0～4500），仅计时须至少 1 帧。队内其余机体跟随第一台登场。
     */
    public record Wave(int remaining, int delay, List<Enemy> enemies) {
    }
}
