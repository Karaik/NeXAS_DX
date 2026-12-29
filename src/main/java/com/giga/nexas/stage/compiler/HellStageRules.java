package com.giga.nexas.stage.compiler;

import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 以当前 BSDX 可玩包及原版地狱模式已使用过的规模为编辑范围。 */
final class HellStageRules {
    static final Charset CHARSET = StageFormat.CHARSET;
    static final int SLOT_COUNT = StageFormat.ORIGINAL_COUNT;
    static final int SUMMARY_SIZE = StageFormat.SUMMARY_SIZE;
    static final int TIMED = StageFormat.TIMED;
    static final int PLAYER_OFFSET_Y = StageFormat.PLAYER_OFFSET_Y;
    private static final int MAX_OPENING = 8;
    // Hell706 用 100～110 号预备机分两波登场，避免与场上的普通单位重号。
    private static final int MAX_RESERVES = 11;

    private HellStageRules() {
    }

    static List<String> validate(List<HellStage> stages) {
        return validate(stages, HellStageCompiler.MAX_APPENDED_STAGES);
    }

    static List<String> validate(List<HellStage> stages, int maximumSlot) {
        if (stages == null || stages.isEmpty()) {
            return List.of("A project needs at least one stage.");
        }
        List<String> errors = new ArrayList<>();
        Set<Integer> slots = new HashSet<>();
        for (int i = 0; i < stages.size(); i++) {
            HellStage stage = stages.get(i);
            if (stage == null) {
                errors.add("Project entry " + (i + 1) + " is empty.");
                continue;
            }
            String name = "Stage " + stage.slot() + " · ";
            if (!slots.add(stage.slot())) {
                errors.add(name + "This stage slot is already in use.");
            }
            range(errors, name + "Stage slot", stage.slot(), 1, maximumSlot);
            text(errors, name + "Title", stage.title(), 30);
            text(errors, name + "Briefing", stage.description(), 210);
            range(errors, name + "Hell level", stage.level(), 0, 101);
            if (!StageMaps.isSupported(stage.mapId())) {
                errors.add(name + "Map ID must be a DiveX, BHE or BFE battle map.");
            }
            range(errors, name + "Music ID", stage.bgm(), 0, NightmareStages.LAST_TRACK);
            range(errors, name + "Player energy", stage.playerEnergy(), 0, 200);
            range(errors, name + "Enemy attack (%)", stage.enemyAttackPercent(), 0, 200);
            if (stage.centerX() <= 0 || stage.centerY() <= 0 || (long) stage.centerY() + PLAYER_OFFSET_Y > Integer.MAX_VALUE) {
                errors.add(name + "Use positive center coordinates and leave 400 units below the formation for the player.");
            }
            Set<Integer> types = new HashSet<>();
            checkEnemies(errors, name + "Starting units · ", stage, stage.opening(), false, types);
            if (stage.waves() == null) {
                errors.add(name + "Missing wave list. Use [] for no reinforcements.");
                continue;
            }
            int reserves = 0;
            for (int j = 0; j < stage.waves().size(); j++) {
                Wave wave = stage.waves().get(j);
                String label = name + "Wave " + (j + 1) + " · ";
                if (wave == null) {
                    errors.add(label + "is missing wave data.");
                    continue;
                }
                if (wave.remaining() != TIMED && (wave.remaining() < 0 || wave.remaining() > MAX_OPENING)) {
                    errors.add(label + "Specify 0–8 remaining enemies or 99 for a timer.");
                }
                // 99、0 已表示同一波的后续机体，不可兼作下一波的起点。
                range(errors, label + "delay (frames)", wave.delay(), wave.remaining() == TIMED ? 1 : 0, 4500);
                checkEnemies(errors, label, stage, wave.enemies(), true, types);
                if (wave.enemies() != null) {
                    reserves += wave.enemies().size();
                }
            }
            if (reserves > MAX_RESERVES) {
                errors.add(name + "There are " + reserves + " reinforcements. The limit is " + MAX_RESERVES + ".");
            }
            if (types.size() > SUMMARY_SIZE) {
                errors.add(name + "There are " + types.size() + " enemy types. The menu supports up to " + SUMMARY_SIZE + ".");
            }
        }
        return List.copyOf(errors);
    }

    private static void checkEnemies(List<String> errors, String label, HellStage stage, List<Enemy> enemies,
                                     boolean reserve, Set<Integer> types) {
        if (enemies == null || enemies.isEmpty() || enemies.size() > MAX_OPENING) {
            errors.add(label + "Choose 1–" + MAX_OPENING + " enemies.");
            return;
        }
        for (int i = 0; i < enemies.size(); i++) {
            Enemy enemy = enemies.get(i);
            String unit = label + "Enemy " + (i + 1) + " · ";
            if (enemy == null) {
                errors.add(unit + "Missing enemy settings.");
                continue;
            }
            types.add(enemy.mekaId());
            range(errors, unit + "Unit ID", enemy.mekaId(), 0, BfeRoster.CAPACITY - 1);
            range(errors, unit + "Durability", enemy.health(), 1, 999);
            range(errors, unit + "Starting energy", enemy.energy(), 0, 200);
            if (reserve) {
                if (enemy.x() != 0 || enemy.y() != 0) {
                    errors.add(unit + "Set X and Y to zero for reinforcements. The game places them automatically.");
                }
            } else {
                long x = (long) stage.centerX() + enemy.x();
                long y = (long) stage.centerY() + enemy.y();
                if (x <= 0 || y <= 0 || x > Integer.MAX_VALUE || y > Integer.MAX_VALUE) {
                    errors.add(unit + "The spawn offset places the unit outside the valid coordinate range.");
                }
            }
        }
    }

    private static void range(List<String> errors, String label, int value, int min, int max) {
        if (value < min || value > max) {
            errors.add(label + " must be between " + min + " and " + max + ". Current value · " + value);
        }
    }

    private static void text(List<String> errors, String label, String value, int limit) {
        if (value == null || value.isBlank()) {
            errors.add(label + " cannot be empty.");
            return;
        }
        if (value.codePoints().anyMatch(Character::isISOControl)) {
            errors.add(label + " cannot contain control characters. Use @n for a line break in the briefing.");
        }
        byte[] bytes = value.getBytes(CHARSET);
        if (!new String(bytes, CHARSET).equals(value)) {
            errors.add(label + " contains characters the game cannot encode in Windows-31J.");
        }
        if (bytes.length > limit) {
            errors.add(label + " uses " + bytes.length + " bytes. Maximum · " + limit + " bytes.");
        }
    }
}
