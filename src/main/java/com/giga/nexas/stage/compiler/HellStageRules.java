package com.giga.nexas.stage.compiler;

import com.giga.nexas.stage.compiler.HellStage.Enemy;
import com.giga.nexas.stage.compiler.HellStage.Wave;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 以当前 BSDX 可玩包及原版地狱模式已使用过的规模为编辑范围。 */
final class HellStageRules {
    static final Charset CHARSET = Charset.forName("windows-31j");
    static final int SLOT_COUNT = 100;
    static final int SUMMARY_SIZE = 8;
    static final int TIMED = 99;
    static final int PLAYER_OFFSET_Y = 400;
    private static final int MAX_OPENING = 8;
    // Hell706 用 100～110 号预备机分两波登场，避免与场上的普通单位重号。
    private static final int MAX_RESERVES = 11;

    private HellStageRules() {
    }

    static List<String> validate(List<HellStage> stages) {
        if (stages == null || stages.isEmpty()) {
            return List.of("项目中至少需要一个关卡");
        }
        List<String> errors = new ArrayList<>();
        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < stages.size(); i++) {
            HellStage stage = stages.get(i);
            if (stage == null) {
                errors.add("项目第 " + (i + 1) + " 条关卡为空");
                continue;
            }
            String name = "第 " + stage.slot() + " 关 ";
            if (!slots.add(stage.slot())) {
                errors.add(name + "重复使用同一选关位置");
            }
            range(errors, name + "关卡编号", stage.slot(), 1, SLOT_COUNT);
            text(errors, name + "标题", stage.title(), 30);
            text(errors, name + "说明", stage.description(), 210);
            range(errors, name + "地狱度", stage.level(), 0, 101);
            range(errors, name + "地图编号", stage.mapId(), 1, 70);
            range(errors, name + "BGM 编号", stage.bgm(), 0, 91);
            range(errors, name + "玩家初始能量", stage.playerEnergy(), 0, 200);
            if (stage.centerX() <= 0 || stage.centerY() <= 0 || (long) stage.centerY() + PLAYER_OFFSET_Y > Integer.MAX_VALUE) {
                errors.add(name + "阵型中心须为正坐标，并给玩家向下预留 400");
            }
            Set<Integer> types = new HashSet<>();
            checkEnemies(errors, name + "开场", stage, stage.opening(), false, types);
            if (stage.waves() == null) {
                errors.add(name + "缺少增援列表，无增援请填 []");
                continue;
            }
            int reserves = 0;
            for (int j = 0; j < stage.waves().size(); j++) {
                Wave wave = stage.waves().get(j);
                String label = name + "增援 " + (j + 1) + " ";
                if (wave == null) {
                    errors.add(label + "缺少波次数据");
                    continue;
                }
                if (wave.remaining() != TIMED && (wave.remaining() < 0 || wave.remaining() > MAX_OPENING)) {
                    errors.add(label + "剩余敌机数应为 0～8，定时增援填 99");
                }
                // 99、0 已表示同一波的后续机体，不可兼作下一波的起点。
                range(errors, label + "延迟帧数", wave.delay(), wave.remaining() == TIMED ? 1 : 0, 4500);
                checkEnemies(errors, label, stage, wave.enemies(), true, types);
                if (wave.enemies() != null) {
                    reserves += wave.enemies().size();
                }
            }
            if (reserves > MAX_RESERVES) {
                errors.add(name + "增援合计 " + reserves + " 台，最多 " + MAX_RESERVES + " 台");
            }
            if (types.size() > SUMMARY_SIZE) {
                errors.add(name + "敌机共 " + types.size() + " 种，选关表最多容纳 " + SUMMARY_SIZE + " 种");
            }
        }
        return List.copyOf(errors);
    }

    private static void checkEnemies(List<String> errors, String label, HellStage stage, List<Enemy> enemies,
                                     boolean reserve, Set<Integer> types) {
        if (enemies == null || enemies.isEmpty() || enemies.size() > MAX_OPENING) {
            errors.add(label + "需要 1～" + MAX_OPENING + " 台敌机");
            return;
        }
        for (int i = 0; i < enemies.size(); i++) {
            Enemy enemy = enemies.get(i);
            String unit = label + "第 " + (i + 1) + " 台敌机 ";
            if (enemy == null) {
                errors.add(unit + "缺少配置");
                continue;
            }
            types.add(enemy.mekaId());
            range(errors, unit + "机体编号", enemy.mekaId(), 0, 113);
            range(errors, unit + "生命参数", enemy.health(), 1, 999);
            range(errors, unit + "初始能量", enemy.energy(), 0, 200);
            if (reserve) {
                if (enemy.x() != 0 || enemy.y() != 0) {
                    errors.add(unit + "增援位置由游戏分配，x 和 y 均须为 0");
                }
            } else {
                long x = (long) stage.centerX() + enemy.x();
                long y = (long) stage.centerY() + enemy.y();
                if (x <= 0 || y <= 0 || x > Integer.MAX_VALUE || y > Integer.MAX_VALUE) {
                    errors.add(unit + "开场偏移超出正坐标范围");
                }
            }
        }
    }

    private static void range(List<String> errors, String label, int value, int min, int max) {
        if (value < min || value > max) {
            errors.add(label + "应为 " + min + "～" + max + "，当前为 " + value);
        }
    }

    private static void text(List<String> errors, String label, String value, int limit) {
        if (value == null || value.isBlank()) {
            errors.add(label + "不能为空");
            return;
        }
        if (value.codePoints().anyMatch(Character::isISOControl)) {
            errors.add(label + "不能包含控制字符，说明换行请使用 @n");
        }
        byte[] bytes = value.getBytes(CHARSET);
        if (!new String(bytes, CHARSET).equals(value)) {
            errors.add(label + "含有 Windows-31J 无法无损表示的字符");
        }
        if (bytes.length > limit) {
            errors.add(label + "占 " + bytes.length + " 字节，原版选关范围为 " + limit + " 字节以内");
        }
    }
}
