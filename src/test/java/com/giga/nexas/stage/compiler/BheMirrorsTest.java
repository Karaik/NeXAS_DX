package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin.Instruction;
import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.stage.campaign.bhe.BheMirrors;
import com.giga.nexas.stage.campaign.bhe.BheScoreChanges;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static org.junit.jupiter.api.Assertions.*;

class BheMirrorsTest {
    private static HellStage mirror(int slot) {
        return BheMirrors.stages().stream().filter(row -> row.slot() == slot).findFirst().orElseThrow();
    }

    @Test
    void allMirrorsRetainTheOrderedSourceRosterAndTheSelectedPlayer() {
        var rows = BheMirrors.stages();
        assertEquals(List.of(9, 16, 19, 25, 27, 29, 35, 36, 47, 48, 51, 52, 59, 61, 64, 67, 68),
                rows.stream().map(HellStage::slot).toList());
        assertEquals(51, rows.stream().mapToInt(row -> row.opening().size()).sum());
        for (var stage : rows) {
            assertTrue(BheMirrors.matches(stage));
            assertTrue(StageMaps.isBhe(stage.mapId()));
            assertTrue(stage.title().getBytes(HellStageRules.CHARSET).length <= 30);
            assertTrue(stage.description().getBytes(HellStageRules.CHARSET).length <= 210);
            assertEquals(0, stage.playerEnergy());
            assertTrue(stage.opening().stream().allMatch(enemy -> enemy.energy() == 0));
            assertEquals(100, stage.enemyAttackPercent());
            assertTrue(stage.waves().isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> stage.opening().clear());
            int expected = stage.slot() == 36 || stage.slot() == 51 ? 0 : 1000;
            assertEquals(expected, BheMirrors.height(stage, 0));
            assertEquals(expected * 3, BheMirrors.height(stage, 1));
        }
        assertEquals(List.of(113, 105, 112, 108),
                mirror(52).opening().stream().map(HellStage.Enemy::mekaId).toList());
        assertEquals(List.of(108, 108, 108),
                mirror(67).opening().stream().map(HellStage.Enemy::mekaId).toList());
        assertEquals(507, mirror(52).mapId());
        assertEquals(112, mirror(52).bgm());
        assertEquals(6, BheMirrors.buffs(mirror(29)).size());
    }

    @Test
    void noLandingWaitOrImpactSoundForGroundStarts() {
        for (var stage : BheMirrors.stages()) {
            var code = new HellScriptEmitter().emit(stage, true).getInstructions();
            var calls = code.stream().filter(i -> i.getOpcodeNum() == CALL.code)
                    .map(i -> (i.getOperandNum() & 65535)).toList();
            boolean ground = stage.slot() == 36 || stage.slot() == 51;
            assertEquals(ground ? 0 : stage.opening().size() + 1,
                    java.util.Collections.frequency(calls, SetMekLandingMotion.code));
            assertEquals(ground ? 0 : 2, java.util.Collections.frequency(calls, DeleteAllySlot3.code));
            assertEquals(ground ? 0 : 1, java.util.Collections.frequency(calls, SEPlay.code));
            assertEquals(1, java.util.Collections.frequency(calls, ShowOpenCombat.code));
        }
    }

    @Test
    void theTwoLeviathansFlankTheOriginalFourWithTheirOwnAnglesAndSecurityDevices() {
        var stage = mirror(68);
        assertEquals(101, stage.level());
        assertEquals(506, stage.mapId());
        assertEquals(110, stage.bgm());
        assertEquals(1800, stage.centerX());
        assertEquals(3700, stage.centerY() + 400);
        assertEquals(List.of(121, 108, 113, 107, 19, 122),
                stage.opening().stream().map(HellStage.Enemy::mekaId).toList());
        assertEquals(List.of(900, 910, 650, 520, 910, 950),
                stage.opening().stream().map(HellStage.Enemy::health).toList());
        int[] angles = {180, 270, 315, 0, 0, 45, 90};
        for (int i = 0; i < angles.length; i++) assertEquals(angles[i], BheMirrors.angle(stage, i));
        var buffs = BheMirrors.buffs(stage);
        assertEquals(44, buffs.size());
        assertArrayEquals(new int[]{2, 3, 10}, buffs.get(0));
        assertArrayEquals(new int[]{4, 3, 100}, buffs.get(22));
        assertTrue(buffs.stream().allMatch(v -> v[0] >= 2 && v[0] <= 5 && v[1] >= 3 && v[1] <= 13));
        var props = BheMirrors.objects(stage);
        assertEquals(4, props.size());
        assertArrayEquals(new int[]{80, 8, 107, 900, 3200, 0, 1}, props.get(0));
        assertArrayEquals(new int[]{83, 8, 107, 3200, 4200, 0, 1}, props.get(3));
        props.get(0)[2] = 999;
        buffs.get(0)[0] = 999;
        assertEquals(107, BheMirrors.objects(stage).get(0)[2]);
        assertEquals(2, BheMirrors.buffs(stage).get(0)[0]);
    }

    @Test
    void slotNumberAloneDoesNotAttachBossEventsToAnEditedStage() {
        var m = mirror(68);
        var edit = new HellStage(m.slot(), m.title(), m.description(), m.level(), m.mapId(),
                m.centerX() + 1, m.centerY(), m.bgm(), m.playerEnergy(), m.opening(), m.waves());
        assertFalse(BheMirrors.matches(edit));
        assertTrue(BheMirrors.buffs(edit).isEmpty());
        assertTrue(BheMirrors.objects(edit).isEmpty());
        assertEquals(0, BheMirrors.angle(edit, 1));
        assertEquals(180, BheMirrors.angle(edit, 0));
        assertEquals(-1, BheMirrors.voiceSlot(edit));
    }

    @Test
    void onlyAyayakaSelectsTheSecondVoiceColumn() {
        for (var stage : BheMirrors.stages()) {
            int voice = BheMirrors.voiceSlot(stage);
            assertEquals(switch (stage.slot()) {
                case 9 -> 2;
                case 16, 64 -> 1;
                default -> -1;
            }, voice);
            if (voice != -1) assertEquals(104, stage.opening().get(voice - 1).mekaId());
        }
    }

    /** Exercise the native callback rules without requiring a game installation. */
    @Test
    void theCallbackRunsEachFadeOnceAndLeavesTheVictoryConditionsAlone(@TempDir Path temp) throws Exception {
        var stage = mirror(67);
        // Build an ordinary template without another copy of the #67 callback.
        var ordinary = new HellStage(stage.slot(), "Control", stage.description(), stage.level(), stage.mapId(),
                stage.centerX(), stage.centerY(), stage.bgm(), stage.playerEnergy(), stage.opening(), stage.waves());
        var base = new HellScriptEmitter().emit(ordinary);
        assertSame(base, BheScoreChanges.install(ordinary, base));
        var script = BheScoreChanges.install(stage, base);
        Path path = temp.resolve("HellEX067.bin");
        new BinGenerator().generate(path.toString(), script, "windows-31j");
        var restored = new BinParser().parse(Files.readAllBytes(path), path.getFileName().toString(), "windows-31j");
        assertEquals(4, restored.getTable().size());
        assertEquals(110, ByteBuffer.wrap(restored.getTable().get(3)).order(ByteOrder.LITTLE_ENDIAN).getInt());
        assertEquals("HellEX067.bin", restored.getStringTable().get(1));
        var code = restored.getInstructions();
        int callback = restored.getEntryPointIndices().get(3);
        assertEquals(START.code, code.get(callback).getOpcodeNum());
        assertEquals(110, code.get(callback).getOperandNum());
        int registered = 0;
        var thresholds = new java.util.HashMap<Integer, Integer>();
        for (int i = 0; i < callback; i++) {
            if (call(code.get(i), SetCondition, 6)) {
                if (code.get(i - 12).getOperandNum() < 60) continue;
                assertEquals(8, code.get(i - 10).getOperandNum());
                assertEquals(7, code.get(i - 8).getOperandNum());
                assertEquals(-1, code.get(i - 2).getOperandNum());
                thresholds.put(code.get(i - 12).getOperandNum(), code.get(i - 6).getOperandNum());
            } else if (call(code.get(i), SetCallObject, 13)) {
                registered++;
                assertEquals(0, code.get(i - 26).getOperandNum());
                assertEquals(1, code.get(i - 24).getOperandNum());
                assertEquals(PARAM.code, code.get(i - 23).getOpcodeNum());
                assertEquals(1, code.get(i - 23).getOperandNum());
                assertEquals(110, code.get(i - 22).getOperandNum());
            }
        }
        assertEquals(1, registered);
        assertEquals(java.util.Map.of(60, 2, 61, 1), thresholds);
        for (var remaining : List.of(List.of(3, 2, 2, 1, 1), List.of(3, 1, 1, 1))) {
            var active = new java.util.HashMap<>(thresholds);
            var played = new ArrayList<Integer>();
            for (int count : remaining) {
                int pc = callback + 1, loops = 0, before = played.size();
                boolean hit = false;
                while (code.get(pc).getOpcodeNum() != END.code) {
                    assertTrue(++loops < 100);
                    var ins = code.get(pc);
                    if (call(ins, IsConditionSatisfied, 1)) {
                        hit = count <= active.getOrDefault(code.get(pc - 2).getOperandNum(), -1);
                    } else if (call(ins, BGMSyncCrossFade, 2)) {
                        assertEquals(50, code.get(pc - 2).getOperandNum());
                        played.add(code.get(pc - 4).getOperandNum());
                    } else if (call(ins, GetConditionRelated, 1)) {
                        assertNotNull(active.remove(code.get(pc - 2).getOperandNum()));
                    } else if (ins.getOpcodeNum() == JMP.code || ins.getOpcodeNum() == JMP_IF_FALSE.code && !hit) {
                        pc = ins.getOperandNum();
                    }
                    pc++;
                }
                assertTrue(played.size() - before <= 1);
            }
            assertTrue(active.isEmpty());
            assertEquals(List.of(113, 114), played);
        }
    }

    private static boolean call(Instruction ins, Operand target, int arity) {
        return ins.getOpcodeNum() == Opcode.CALL.code && ins.getOperandNum() == ((arity << 16) | target.code);
    }
}
