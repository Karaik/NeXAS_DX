package com.giga.nexas.stage.compiler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static org.junit.jupiter.api.Assertions.*;

class HellStageCompilerTest {
    private static final Path STOCK = Path.of("src/main/resources/game/bsdx");
    private static final String CHARSET = "windows-31j";
    private final HellStageCompiler compiler = new HellStageCompiler();

    @TempDir
    Path temp;

    @Test
    void campaignRoundTripsAndPreservesUneditedSlots() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Path campaign = Path.of("src/main/resources/stage/overdrive.json");
        var json = mapper.readTree(campaign.toFile()).required("stages");
        List<HellStage> stages = List.of(mapper.treeToValue(json, HellStage[].class));
        byte[] beforeDat = Files.readAllBytes(STOCK.resolve("dat/HellConfig.dat"));
        byte[] beforeBin = Files.readAllBytes(STOCK.resolve("bin/Hell.bin"));
        Path out = temp.resolve("assets");
        List<Path> files = compiler.compile(STOCK, out, stages);

        assertEquals(stages.size() + 2, files.size());
        assertEquals(stages, compiler.readBack(STOCK, out, stages.stream().map(HellStage::slot).toList()));
        assertEquals(List.of(stages.get(19), stages.get(0)), compiler.readBack(STOCK, out, List.of(20, 1)));
        assertArrayEquals(beforeDat, Files.readAllBytes(STOCK.resolve("dat/HellConfig.dat")));
        assertArrayEquals(beforeBin, Files.readAllBytes(STOCK.resolve("bin/Hell.bin")));
        Dat menu = dat(out.resolve("HellConfig.dat"));
        Bin dispatch = bin(out.resolve("Hell.bin"));
        Dat original = dat(STOCK.resolve("dat/HellConfig.dat"));
        Bin source = bin(STOCK.resolve("bin/Hell.bin"));
        assertEquals(source.getInstructions(), dispatch.getInstructions());
        assertEquals(source.getStringTable().subList(stages.size() + 3, 103), dispatch.getStringTable().subList(stages.size() + 3, 103));
        assertEquals(original.getData().subList(stages.size(), 100), menu.getData().subList(stages.size(), 100));
        Set<Integer> pilots = new HashSet<>();
        for (HellStage stage : stages) {
            String name = String.format(Locale.ROOT, "HellEX%03d", stage.slot());
            assertEquals(name, dispatch.getStringTable().get(stage.slot() + 2));
            assertEquals(-1, menu.getData().get(stage.slot() - 1).get(19));
            Bin script = bin(out.resolve(name + ".bin"));
            assertEquals(calls(script, LoadMek), calls(script, EraseMek));
            for (List<Integer> args : calls(script, LoadMek)) {
                int id = args.get(0);
                assertEquals(List.of(id, 127, HellPilotAi.profileIndex(id), -1), args);
                pilots.add(id);
            }
            assertEquals(stage.opening().size() + stage.waves().stream().mapToInt(wave -> wave.enemies().size()).sum(),
                    calls(script, SetMekAi).size());
        }
        assertEquals(HellPilotAi.allIds(), pilots);
    }

    @Test
    void appendsUnlockedCampaignAndExecutesAllNativeBranches() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var rows = mapper.readTree(Path.of("src/main/resources/stage/overdrive.json").toFile()).required("stages");
        List<HellStage> stages = List.of(mapper.treeToValue(rows, HellStage[].class));
        Path appended = temp.resolve("appended");
        Path replaced = temp.resolve("replaced");
        compiler.compileAppended(STOCK, appended, stages);
        compiler.compile(STOCK, replaced, stages);
        var slots = stages.stream().map(HellStage::slot).toList();
        assertEquals(stages, compiler.readBackAppended(STOCK, appended, slots));

        byte[] source = Files.readAllBytes(STOCK.resolve("dat/HellConfig.dat"));
        byte[] extended = Files.readAllBytes(appended.resolve("HellConfig.dat"));
        assertArrayEquals(source, java.util.Arrays.copyOf(extended, source.length));
        Bin original = bin(STOCK.resolve("bin/Hell.bin"));
        Bin dispatch = bin(appended.resolve("Hell.bin"));
        Dat config = dat(appended.resolve("HellConfig.dat"));
        assertEquals(150, config.getData().size());
        for (int slot = 1; slot <= 150; slot++) {
            String name;
            if (slot <= 100) {
                name = original.getStringTable().get(slot + 2);
            } else {
                name = String.format(Locale.ROOT, "HellEX%03d", slot - 100);
                assertEquals(-1, config.getData().get(slot - 1).get(19));
                assertEquals(-1L, Files.mismatch(appended.resolve(name + ".bin"), replaced.resolve(name + ".bin")));
            }
            assertEquals(List.of(name), dispatchCalls(dispatch, slot), "slot " + slot);
        }
        assertEquals(List.of(), dispatchCalls(dispatch, 0));
        assertEquals(List.of(), dispatchCalls(dispatch, 151));
    }

    /** 单独执行入口 9 的 switch，包括公共返回路径，检测错跳、漏跳和贯穿多个调用块。 */
    private static List<String> dispatchCalls(Bin bin, int slot) {
        var code = bin.getInstructions();
        int pc = bin.getEntryPoints().stream().filter(ins -> ins.getOperandNum() == 9)
                .findFirst().orElseThrow().getIndex();
        while (code.get(pc + 1).getOpcodeNum() != Opcode.CMP_EQ.code) {
            pc++;
        }
        List<String> called = new ArrayList<>();
        int value = 0;
        String script = null;
        for (int step = 0; step < code.size(); step++) {
            var ins = code.get(pc++);
            int op = ins.getOpcodeNum();
            int arg = ins.getOperandNum();
            if (op == Opcode.VAL.code) {
                value = arg;
            } else if (op == Opcode.CMP_EQ.code) {
                value = value == slot ? 1 : 0;
            } else if (op == Opcode.JMP.code || op == Opcode.JMP_IF_TRUE.code && value != 0) {
                pc = arg + 1;
            } else if (op == Opcode.PARAM.code && arg == 1) {
                script = bin.getStringTable().get(value);
            } else if (isCall(ins, CallScript)) {
                assertNotNull(script);
                called.add(script);
                script = null;
            } else if (isCall(ins, Return)) {
                return called;
            }
        }
        throw new AssertionError("分派没有返回 " + slot);
    }

    @Test
    void appendedSlotsUseProjectNumbersAndCannotHaveGaps() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> compiler.compileAppended(STOCK, temp, List.of(sample())));
        assertFalse(Files.exists(temp.resolve("Hell.bin")));
        HellStage first = new HellStage(1, "敵襲", "第一陣", 101, 4, 1744, 1900, 48, 10,
                List.of(new Enemy(104, 0, 0, 650, 200)), List.of());
        compiler.compileAppended(STOCK, temp, List.of(first));
        assertEquals(List.of(first), compiler.readBackAppended(STOCK, temp, List.of(1)));
        assertThrows(IllegalArgumentException.class, () -> compiler.readBackAppended(STOCK, temp, List.of(2)));
        assertThrows(IOException.class, () -> compiler.readBack(STOCK, temp, List.of(1)));
    }

    @Test
    void ps2StagesSetOneProfilePerUnitAndUseTheSameSlotForBothResourceBanks() throws Exception {
        var rows = com.giga.nexas.stage.project.StageProject.nightmare().stages();
        compiler.compileAppended(STOCK, temp, rows);
        for (int slot : List.of(113, 117, 129, 130, 135)) {
            var row = rows.get(slot - 1);
            Bin script = bin(temp.resolve("HellEX" + slot + ".bin"));
            var loaded = calls(script, LoadMek);
            assertEquals(loaded, calls(script, EraseMek));
            var selected = calls(script, SetMekAi);
            var expected = new ArrayList<>(row.opening());
            row.waves().forEach(wave -> expected.addAll(wave.enemies()));
            assertEquals(expected.size(), selected.size());
            for (int i = 0; i < expected.size(); i++) {
                int actor = expected.get(i).mekaId();
                int index = slot == 135 && i < 2 ? 0 : com.giga.nexas.stage.ai.CampaignProfiles.bfeIndex(actor);
                assertEquals(List.of(actor, 127, index, -1), loaded.get(i));
                assertEquals(List.of(i == 4 ? 100 : i + 1, index), selected.get(i));
            }
            assertEquals(row, NativeStageScript.parse(row, NativeStageScript.format(row)));
            var waves = calls(script, MidDeployPreparedMek);
            if (slot == 113) assertEquals(List.of(List.of(3, 0, 100, -999, 0, 0)), waves);
            else assertTrue(waves.isEmpty());
            if (slot == 135) verifyV3Finale(row, script);
            else assertTrue(calls(script, SetMekBuff).isEmpty());
        }
    }

    private static void verifyV3Finale(HellStage row, Bin script) throws Exception {
        assertTrue(Ps2Encounter.v3Finale(row));
        assertFalse(Ps2Encounter.splitPower(row));
        assertEquals("電子の世界で悪夢をみた", row.title());
        assertEquals("……。", row.description());
        assertEquals(101, row.level());
        assertEquals(List.of(List.of(509, 0, 1)), calls(script, LoadMap));
        assertEquals(List.of(List.of(115, 100, 0, 100, 0)), calls(script, BGMPlay));
        assertEquals(List.of(List.of(0, 1, -1, 16, 1552, 1616, 1000, 180),
                List.of(1, 2, 122, 10, 1552, 1156, 3000, 0),
                List.of(2, 2, 114, 10, 1402, 1266, 3000, 0),
                List.of(3, 2, 125, 10, 1702, 1266, 3000, 0)), calls(script, InitDeployMek));
        assertEquals(List.of(List.of(1, 720), List.of(2, 650), List.of(3, 520)), calls(script, SetMekHealthHellDefault));
        assertEquals(List.of(List.of(0, 0), List.of(1, 0), List.of(2, 0), List.of(3, 0)), calls(script, SetMekEnergy));
        assertEquals(List.of(List.of(1, 0), List.of(2, 0), List.of(3, 3)), calls(script, SetMekAi));
        var buffs = new ArrayList<List<Integer>>();
        for (int id = 1; id <= 3; id++) {
            for (int mode = 7; mode <= 10; mode++) buffs.add(List.of(id, mode, 20));
            buffs.add(List.of(id, 11, 10));
            buffs.add(List.of(id, 12, 40));
            buffs.add(List.of(id, 3, 20));
            buffs.add(List.of(id, 4, 20));
        }
        assertEquals(buffs, calls(script, SetMekBuff));
        assertEquals(List.of(List.of(0, 300, 300, 400, 300, 0), List.of(100, 100, 100, 400, 300, 0),
                List.of(0, 200, 200, 400, 300, 0), List.of(100, 186, 186, 400, 300, 0),
                List.of(40, 100, 100, 400, 300, 0)), calls(script, Zoom));
        assertEquals(row, EncounterScript.parse(row, EncounterScript.format(row)));
        var text = NativeStageScript.format(row);
        assertThrows(IOException.class, () -> NativeStageScript.parse(row,
                text.replace("SetMekBuff(2, 12, 40)", "SetMekBuff(2, 12, 41)")));
        String changed = text;
        for (int id = 1; id <= 3; id++) {
            for (int type : List.of(3, 4)) {
                String prefix = "SetMekBuff(" + id + ", " + type + ", ";
                changed = changed.replace(prefix + "20)", prefix + "47)");
            }
        }
        var modified = NativeStageScript.parse(row, changed);
        assertEquals(147, modified.enemyAttackPercent());
        assertFalse(Ps2Encounter.splitPower(modified));
        assertTrue(NativeStageScript.format(modified).contains("SetMekBuff(3, 4, 47)"));
    }

    @Test
    void originalTooruFirstFinaleKeepsItsSplitDamageProfilesAndScriptBytes() throws Exception {
        var old = new ObjectMapper().readValue(Path.of("src/test/resources/stage/legacy-235.json").toFile(), HellStage.class);
        assertTrue(Ps2Encounter.recognises(old));
        assertFalse(Ps2Encounter.v3Finale(old));
        assertTrue(Ps2Encounter.splitPower(old));
        assertNotEquals(old, NightmareStages.template(135));
        Path script = temp.resolve("HellEX135.bin");
        new BinGenerator().generate(script.toString(), new HellScriptEmitter().emit(old, true), CHARSET);
        var original = bin(script);
        var expected = List.of(List.of(114, 127, 3, -1), List.of(122, 127, 3, -1), List.of(125, 127, 3, -1));
        assertEquals(expected, calls(original, LoadMek));
        assertEquals(expected, calls(original, EraseMek));
        assertEquals(List.of(List.of(1, 3), List.of(2, 3), List.of(3, 3)), calls(original, SetMekAi));
        assertEquals(List.of(List.of(1, 3, 47), List.of(1, 4, 100), List.of(2, 3, 47),
                List.of(2, 4, 100), List.of(3, 3, 47), List.of(3, 4, 100)), calls(original, SetMekBuff));
        assertEquals(old, HellScriptReader.read(original, old.slot(), old.title(), old.description(), old.level(), true));
        assertEquals(old, NativeStageScript.parse(old, NativeStageScript.format(old)));
        // Previous 127-unit release, before the V3 mirror. No binary fixture is distributed.
        assertEquals("b0ac94ee3cd79ec18f604c723892ee559046de35cd5c82a22558bebbc4d66350",
                java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(script))));
    }

    @Test
    void deploysSelectedPlayerCpuTenAndPreparedWavesWithNativeConditions() throws Exception {
        HellStage stage = sample();
        compiler.compile(STOCK, temp, List.of(stage));
        Bin script = bin(temp.resolve("HellEX100.bin"));
        assertEquals(List.of(1000, 1003, 1002), script.getEntryPoints().stream().map(Bin.Instruction::getOperandNum).toList());
        assertEquals(List.of(List.of(103, 127, 1, -1), List.of(0, 127, -1, -1), List.of(108, 127, 3, -1)),
                calls(script, LoadMek));
        assertEquals(List.of(List.of(0, 1, -1, 16, 2208, 2784, 1000, 180),
                List.of(1, 2, 103, 10, 2088, 2434, 3000, 0), List.of(2, 2, 0, 10, 2328, 2334, 3000, 0)),
                calls(script, InitDeployMek));
        assertEquals(List.of(List.of(100, 2, 108, 10), List.of(101, 2, 103, 10), List.of(102, 2, 108, 10)),
                calls(script, CreateMekWithoutDeploy));
        assertEquals(List.of(List.of(1, 1), List.of(100, 3), List.of(101, 1), List.of(102, 3)), calls(script, SetMekAi));
        assertEquals(List.of(List.of(0, 180, 100, -999, 0, 0), List.of(99, 0, 101, -999, 0, 0),
                List.of(99, 120, 102, -999, 0, 0)), calls(script, MidDeployPreparedMek));
        assertEquals(List.of(List.of(0, 0, 6, -999, -999, 50), List.of(50, 0, 5, 0, -999, 50)), calls(script, SetCondition));
        assertEquals(List.of(List.of()), calls(script, ShowOpenCombat));
        List<Object> summary = dat(temp.resolve("HellConfig.dat")).getData().get(99);
        assertEquals(List.of(103, 0, 108, -999, -999, -999, -999, -999), summary.subList(3, 11));
        assertEquals(List.of(2, 1, 2, 0, 0, 0, 0, 0), summary.subList(11, 19));
        assertEquals(List.of(stage), compiler.readBack(STOCK, temp, List.of(100)));
    }

    @Test
    void appendBoundaryIncludesLastPerUnitRecordAndRejectsTheNextOne() throws Exception {
        List<HellStage> project = new ArrayList<>();
        for (int i = 1; i <= HellStageCompiler.MAX_APPENDED_STAGES; i++) {
            project.add(new HellStage(i, "増援" + i, "全機撃破", 101, 4, 1744, 1900, 48, 10,
                    List.of(new Enemy(104, 0, 0, 650, 200)), List.of()));
        }
        assertTrue(compiler.validateAppended(project).isEmpty());
        compiler.compileAppended(STOCK, temp, project);
        assertEquals(List.of("HellEX039"), dispatchCalls(bin(temp.resolve("Hell.bin")), 139));
        assertEquals(List.of("HellEX040"), dispatchCalls(bin(temp.resolve("Hell.bin")), 140));
        assertEquals(List.of("HellEX050"), dispatchCalls(bin(temp.resolve("Hell.bin")), 150));
        assertEquals(List.of("HellEX156"), dispatchCalls(bin(temp.resolve("Hell.bin")), 256));
        assertEquals(List.of(), dispatchCalls(bin(temp.resolve("Hell.bin")), 257));
        assertFalse(compiler.validate(project).isEmpty(), "Replace mode is still limited to 100 rows");
        project.add(new HellStage(157, "範囲外", "全機撃破", 101, 4, 1744, 1900, 48, 10,
                List.of(new Enemy(104, 0, 0, 650, 200)), List.of()));
        assertTrue(compiler.validateAppended(project).stream().anyMatch(error -> error.contains("156")));
        assertThrows(IllegalArgumentException.class, () -> compiler.compileAppended(STOCK, temp.resolve("extra"), project));
    }

    @Test
    void rejectsUnencodableTextAndInvalidUnitsBeforeWriting() {
        HellStage invalid = new HellStage(1, "🚀", "bad\nline", 102, 0, 0, 0, 125, 201,
                List.of(new Enemy(127, -1, -1, 0, -1)),
                List.of(new Wave(99, 0, List.of(new Enemy(1, 20, 0, 1, 0)))));
        String errors = String.join("\n", compiler.validate(List.of(invalid, invalid)));
        for (String field : List.of("Windows-31J", "control characters", "Hell level", "Map ID", "Music ID", "center coordinates",
                "energy", "Unit ID", "Durability", "delay", "for reinforcements", "already in use")) {
            assertTrue(errors.contains(field), field);
        }
        Path out = temp.resolve("bad");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(STOCK, out, List.of(invalid)));
        assertFalse(Files.exists(out));
    }

    @Test
    void countsDistinctTypesAcrossWavesAndRejectsReserveOverflow() {
        List<Enemy> many = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            many.add(new Enemy(i, 0, 0, 200, 30));
        }
        HellStage crowded = new HellStage(2, "嵐", "全撃破", 101, 7, 2000, 2400, 57, 0,
                List.of(new Enemy(10, 0, 0, 250, 50)),
                List.of(new Wave(0, 1, many), new Wave(1, 60, Collections.nCopies(4, many.get(0)))));
        String errors = String.join("\n", compiler.validate(List.of(crowded)));
        assertTrue(errors.contains("9 enemy types"));
        assertTrue(errors.contains("12 reinforcements"));
    }

    @Test
    void refusesToOverwriteAndDetectsDamageToNativeVictoryConditions() throws Exception {
        compiler.compile(STOCK, temp, List.of(sample()));
        Path file = temp.resolve("HellEX100.bin");
        byte[] bytes = Files.readAllBytes(file);
        assertThrows(IOException.class, () -> compiler.compile(STOCK, temp, List.of(sample())));
        assertArrayEquals(bytes, Files.readAllBytes(file));
        int call = bin(file).getInstructions().stream().filter(ins -> isCall(ins, SetCondition))
                .findFirst().orElseThrow().getIndex();
        // 在二进制中只改动胜利判定参数，不触碰敌机、菜单或项目元数据。
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int start = Integer.BYTES * 2 + data.getInt(0) * 8;
        int offset = start + (call - 8) * 8 + Integer.BYTES;
        assertEquals(6, data.getInt(offset));
        data.putInt(offset, 5);
        Files.write(file, bytes);
        IOException error = assertThrows(IOException.class, () -> compiler.readBack(STOCK, temp, List.of(100)));
        assertTrue(error.getMessage().contains("HellEX100.bin"));
    }

    @Test
    void rejectsInvalidMenuBeforeProducingAnOverlay() throws Exception {
        Path input = Files.createDirectories(temp.resolve("source/dat"));
        Files.write(input.resolve("HellConfig.dat"), new byte[128]);
        Path out = temp.resolve("bad");
        assertThrows(IOException.class, () -> compiler.compile(input.getParent(), out, List.of(sample())));
        assertFalse(Files.exists(out));
    }

    private static HellStage sample() {
        return new HellStage(100, "反撃", "援軍を警戒せよ。@n全機撃破で勝利。", 101, 70, 2208, 2384, 82, 50,
                List.of(new Enemy(103, -120, 50, 650, 200), new Enemy(0, 120, -50, 450, 180)),
                List.of(new Wave(0, 180, List.of(new Enemy(108, 0, 0, 500, 60), new Enemy(103, 0, 0, 400, 40))),
                        new Wave(99, 120, List.of(new Enemy(108, 0, 0, 720, 90)))));
    }

    private static boolean isCall(Bin.Instruction ins, Operand method) {
        return ins.getOpcodeNum() == Opcode.CALL.code && ins.getNativeId() == method.code;
    }

    private static List<List<Integer>> calls(Bin script, Operand method) {
        List<List<Integer>> result = new ArrayList<>();
        var code = script.getInstructions();
        for (Bin.Instruction ins : code) {
            if (isCall(ins, method)) {
                List<Integer> args = new ArrayList<>();
                for (int i = ins.getIndex() - ins.getParamCount() * 2; i < ins.getIndex(); i += 2) {
                    assertEquals(Opcode.VAL.code, code.get(i).getOpcodeNum());
                    assertEquals(Opcode.PARAM.code, code.get(i + 1).getOpcodeNum());
                    args.add(code.get(i).getOperandNum());
                }
                result.add(args);
            }
        }
        return result;
    }

    private static Bin bin(Path file) throws IOException {
        return new BinParser().parse(Files.readAllBytes(file), file.getFileName().toString(), CHARSET);
    }

    private static Dat dat(Path file) throws IOException {
        return new DatParser().parse(Files.readAllBytes(file), file.getFileName().toString(), CHARSET);
    }
}
