package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.stage.ai.NightmareAi;
import com.giga.nexas.stage.compiler.HellStage.Enemy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static org.junit.jupiter.api.Assertions.*;

class DxNightmaresTest {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx");
    private static final String ENCODING = "windows-31j";
    private static final List<Integer> SLOTS = List.of(80, 94, 100);

    @Test
    void matchesOnlyTheCompleteMirrorDefinition() throws Exception {
        var menu = HellStageCompiler.parseMenu(BASE.resolve("dat/HellConfig.dat"));
        assertFalse(DxNightmares.matches(null));
        assertThrows(IllegalArgumentException.class, () -> DxNightmares.stage(81));
        for (int slot : SLOTS) {
            var stage = DxNightmares.stage(slot);
            assertTrue(DxNightmares.matches(stage));
            assertEquals(List.of(), new HellStageCompiler().validateProject(List.of(stage)));
            var changed = new HellStage(slot, stage.title(), stage.description(), stage.level(), stage.mapId(),
                    stage.centerX() + 1, stage.centerY(), stage.bgm(), stage.playerEnergy(), stage.opening(), stage.waves());
            assertFalse(DxNightmares.matches(changed));
            var stock = menu.getData().get(slot - 1);
            var expected = new ArrayList<>(stock);
            expected.set(19, -1);
            if (slot == 94) expected.set(13, 2);
            if (slot == 100) expected.set(6, 25);
            assertEquals(expected, DxNightmares.menu(stage, stock));
            assertEquals(stock.get(0), stage.title());
            assertEquals(stock.get(22), stage.description());
            assertEquals(stock.get(2), stage.mapId());
            assertEquals(101, stage.level());
            assertEquals(82, stage.bgm());
            assertEquals(100, stage.enemyAttackPercent());
            assertTrue(stage.waves().isEmpty());
        }
        assertEquals(230, menu.getData().get(79).get(19));
        assertEquals(1, menu.getData().get(93).get(13));
        assertEquals(0, menu.getData().get(99).get(6));
    }

    @Test
    void preservesNativeCallOrderCameraBgmAndTailOnDisk(@TempDir Path temp) throws Exception {
        var dispatch = script(BASE.resolve("bin/Hell.bin"));
        var names = SLOTS.stream().map(slot -> dispatch.getStringTable().get(slot + 2) + ".bin").toList();
        assertEquals(names, DxNightmares.sources());
        for (int slot : SLOTS) {
            var source = script(BASE.resolve("bin").resolve(names.get(SLOTS.indexOf(slot))));
            var stage = DxNightmares.stage(slot);
            var adjusted = DxNightmares.emit(BASE, stage);
            Path file = temp.resolve("mirror" + slot + ".bin");
            new BinGenerator().generate(file.toString(), adjusted, ENCODING);
            var restored = script(file);
            if (slot == 100) {
                byte[] original = Files.readAllBytes(BASE.resolve("bin/Hell801：悪夢_03.bin"));
                var expected = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN);
                for (int pc : List.of(2, 66, 177)) expected.putInt(8 + 8 * pc + 4, 25);
                assertArrayEquals(original, Files.readAllBytes(file));
            }
            HellScriptReader.compareCode(adjusted.getInstructions(), restored.getInstructions());
            assertEquals(source.getStringTable(), restored.getStringTable());
            assertEquals(source.getProperties(), restored.getProperties());
            assertEquals(source.getProperties2(), restored.getProperties2());
            assertArrayEquals(source.getPreInstructions(), restored.getPreInstructions());
            assertArrayEquals(source.getTailRaw(), restored.getTailRaw());
            assertEquals(source.getTable().size(), restored.getTable().size());
            for (int n = 0; n < source.getTable().size(); n++) {
                assertArrayEquals(source.getTable().get(n), restored.getTable().get(n));
            }
            int marker = 0;
            for (var ins : restored.getInstructions()) {
                if (ins.getOpcodeNum() == MARKER.code) assertEquals(marker++, ins.getOperandNum());
            }
            assertEquals(List.of(List.of(82, 100, 0, 100, 0)), calls(restored, BGMPlay));
            assertEquals(calls(source, SetCondition), calls(restored, SetCondition));
            assertEquals(calls(source, Scroll), calls(restored, Scroll));
            assertEquals(calls(source, Zoom), calls(restored, Zoom));
            var deployed = calls(restored, InitDeployMek);
            assertEquals(List.of(0, 1, -1, 16, stage.centerX(), stage.centerY() + 400, 1000, 180), deployed.get(0));
            assertEquals(stage.opening().size() + 1, deployed.size());
            for (int i = 0; i < stage.opening().size(); i++) {
                var enemy = stage.opening().get(i);
                assertEquals(List.of(i + 1, 2, enemy.mekaId(), 10, stage.centerX() + enemy.x(),
                        stage.centerY() + enemy.y(), 3000, 0), deployed.get(i + 1));
                assertEquals(List.of(i + 1, enemy.health()), calls(restored, SetMekHealthHellDefault).get(i));
            }
            assertEquals(calls(restored, LoadMek), calls(restored, EraseMek));
            if (slot != 80) assertTrue(calls(restored, SetMekAi).isEmpty());
        }
    }

    @Test
    void stage180SelectsOnlyTheFourAppendedProfiles() throws Exception {
        var stage = DxNightmares.stage(80);
        var mirror = DxNightmares.emit(BASE, stage);
        assertEquals(List.of(0, 26, 18, 19), stage.opening().stream().map(Enemy::mekaId).toList());
        var loads = calls(mirror, LoadMek);
        var ais = calls(mirror, SetMekAi);
        assertEquals(4, loads.size());
        assertEquals(4, ais.size());
        for (int i = 0; i < 4; i++) {
            int id = stage.opening().get(i).mekaId();
            int profile = NightmareAi.profileIndex(id);
            assertEquals(List.of(id, 127, profile, -1), loads.get(i));
            assertEquals(List.of(i + 1, profile), ais.get(i));
        }
        assertEquals(List.of(List.of(0, 80)), calls(mirror, SetMekEnergy));
        assertTrue(calls(mirror, SetMekBuff).isEmpty());
    }

    @Test
    void stage194AddsOneTranquilizerWithoutChangingTheOriginalFour() throws Exception {
        var source = script(BASE.resolve("bin/Hell712：悪夢_02.bin"));
        var mirror = DxNightmares.emit(BASE, DxNightmares.stage(94));
        assertEquals(calls(source, LoadMek), calls(mirror, LoadMek));
        assertEquals(List.of(8, 127, 1, -1), calls(mirror, LoadMek).get(0));
        assertEquals(List.of(5, 2, 18, 10, 1510, 1950, 3000, 0), calls(mirror, InitDeployMek).get(5));
        assertEquals(List.of(5, 900), calls(mirror, SetMekHealthHellDefault).get(4));
        for (var type : List.of(InitDeployMek, SetMekHealthHellDefault, SetMekEnergy, SetMekBuff, SetMekLandingMotion)) {
            var old = calls(source, type);
            var now = calls(mirror, type);
            assertEquals(old, now.stream().filter(args -> args.get(0) != 5).toList());
            assertEquals(old.stream().filter(args -> args.get(0) == 3).count(),
                    now.stream().filter(args -> args.get(0) == 5).count());
            if (type != InitDeployMek) {
                assertEquals(old.stream().filter(args -> args.get(0) == 3).map(args -> args.subList(1, args.size())).toList(),
                        now.stream().filter(args -> args.get(0) == 5).map(args -> args.subList(1, args.size())).toList());
            }
        }
        assertEquals(45, calls(mirror, SetMekBuff).size());
    }

    @Test
    void stage200OnlyChangesTheThreeKouOperandsToYukie() throws Exception {
        var old = script(BASE.resolve("bin/Hell801：悪夢_03.bin")).getInstructions();
        var mirror = DxNightmares.emit(BASE, DxNightmares.stage(100));
        assertEquals(old.size(), mirror.getInstructions().size());
        for (int pc = 0; pc < old.size(); pc++) {
            var actual = mirror.getInstructions().get(pc);
            assertEquals(old.get(pc).getOpcodeNum(), actual.getOpcodeNum());
            int expected = List.of(2, 66, 177).contains(pc) ? 25 : old.get(pc).getOperandNum();
            assertEquals(expected, actual.getOperandNum(), "PC " + pc);
        }
        assertEquals(48, calls(mirror, SetMekBuff).size());
        assertEquals(List.of(8, 127, 1, -1), calls(mirror, LoadMek).get(2));
        assertEquals(List.of(25, 127, -1, -1), calls(mirror, LoadMek).get(0));
    }

    @Test
    void refusesAForeignOriginalInsteadOfEditingItsOffsets(@TempDir Path temp) throws Exception {
        var bin = Files.createDirectory(temp.resolve("bin"));
        for (int slot : SLOTS) {
            String name = DxNightmares.sources().get(SLOTS.indexOf(slot));
            var bytes = Files.readAllBytes(BASE.resolve("bin").resolve(name));
            bytes[bytes.length / 2] ^= 1;
            Files.write(bin.resolve(name), bytes);
            assertThrows(IOException.class, () -> DxNightmares.emit(temp, DxNightmares.stage(slot)));
        }
    }

    private static Bin script(Path file) throws IOException {
        return new BinParser().parse(Files.readAllBytes(file), file.getFileName().toString(), ENCODING);
    }

    // The originals pass arithmetic expressions and two local formation variables. Evaluate
    // these straight-line instructions independently of the mirror generator's pinned PCs.
    private static List<List<Integer>> calls(Bin script, Operand method) {
        var result = new ArrayList<List<Integer>>();
        var args = new ArrayList<Integer>();
        var memory = new HashMap<Integer, Integer>();
        var stack = new ArrayDeque<Integer>();
        int value = 0, left = 0;
        for (var ins : script.getInstructions()) {
            int op = ins.getOpcodeNum(), arg = ins.getOperandNum();
            if (op == VAL.code) value = arg;
            else if (op == STORE.code) memory.put(arg, value);
            else if (op == LOAD.code) value = memory.get(value);
            else if (op == PUSH.code) stack.push(value);
            else if (op == POP.code) left = stack.pop();
            else if (op == ADD.code) value = left + value;
            else if (op == SUB.code) value = left - value;
            else if (op == MUL.code) value = left * value;
            else if (op == PARAM.code) args.add(value);
            else if (op == CALL.code) {
                assertEquals(arg >>> 16, args.size());
                if ((arg & 0xffff) == method.code) result.add(List.copyOf(args));
                args.clear();
            }
        }
        return result;
    }
}
