package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.Bin.Instruction;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.stage.compiler.HellStage.Enemy;
import com.giga.nexas.stage.compiler.HellStage.Wave;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static com.giga.nexas.stage.compiler.HellStageRules.*;

/** 只接受本编译器产生的直线脚本，从实际 VM 参数还原可编辑的战斗数据。 */
final class HellScriptReader {
    private static final Set<Operand> FIELDS = Set.of(LoadMap, InitDeployMek, SetMekHealthHellDefault,
            CreateMekWithoutDeploy, SetMekHealthByLevelATimes10, SetMekEnergy, MidDeployPreparedMek, BGMPlay);

    private HellScriptReader() {
    }

    static HellStage read(Bin script, int slot, String title, String description, int level) throws IOException {
        List<int[]> deployed = new ArrayList<>();
        Map<Integer, Integer> reserves = new HashMap<>();
        Map<Integer, Integer> hp = new HashMap<>();
        Map<Integer, Integer> energy = new HashMap<>();
        List<int[]> queue = new ArrayList<>();
        int map = -1;
        int bgm = -1;
        List<Instruction> code = script.getInstructions();
        for (int i = 0; i < code.size(); i++) {
            Instruction ins = code.get(i);
            if (ins.getOpcodeNum() != CALL.code) {
                continue;
            }
            int id = ins.getOperandNum() & 0xFFFF;
            for (Operand field : FIELDS) {
                if (field.code != id) {
                    continue;
                }
                int[] args = arguments(code, i, field);
                switch (field) {
                    case LoadMap -> map = args[0];
                    case BGMPlay -> bgm = args[0];
                    case InitDeployMek -> deployed.add(args);
                    case SetMekHealthHellDefault, SetMekHealthByLevelATimes10 -> hp.put(args[0], args[1]);
                    case SetMekEnergy -> energy.put(args[0], args[1]);
                    case CreateMekWithoutDeploy -> reserves.put(args[0], args[2]);
                    case MidDeployPreparedMek -> queue.add(args);
                    default -> throw new IOException("未知关卡参数 " + field);
                }
                break;
            }
        }
        if (deployed.isEmpty() || deployed.get(0)[0] != 0 || !energy.containsKey(0)) {
            throw new IOException("关卡缺少玩家部署或初始能量");
        }
        int x = deployed.get(0)[4];
        int y = deployed.get(0)[5] - PLAYER_OFFSET_Y;
        List<Enemy> opening = new ArrayList<>();
        for (int[] unit : deployed.subList(1, deployed.size())) {
            opening.add(enemy(unit[0], unit[2], unit[4] - x, unit[5] - y, hp, energy));
        }
        List<Wave> waves = new ArrayList<>();
        int i = 0;
        while (i < queue.size()) {
            int[] lead = queue.get(i);
            List<Enemy> units = new ArrayList<>();
            do {
                int unit = queue.get(i++)[2];
                if (!reserves.containsKey(unit)) {
                    throw new IOException("增援引用了未创建的机体槽位 " + unit);
                }
                units.add(enemy(unit, reserves.get(unit), 0, 0, hp, energy));
            } while (i < queue.size() && queue.get(i)[0] == TIMED && queue.get(i)[1] == 0);
            waves.add(new Wave(lead[0], lead[1], List.copyOf(units)));
        }
        HellStage result = new HellStage(slot, title, description, level, map, x, y, bgm,
                energy.get(0), List.copyOf(opening), List.copyOf(waves));
        List<String> errors = HellStageRules.validate(List.of(result));
        if (!errors.isEmpty()) {
            throw new IOException(String.join("，", errors));
        }
        // 未在项目中单独存储的部分也必须匹配，例如 AI、胜负条件、资源释放、尾表。
        compareScript(script, new HellScriptEmitter().emit(result));
        return result;
    }

    private static Enemy enemy(int unit, int id, int x, int y, Map<Integer, Integer> hp,
                               Map<Integer, Integer> energy) throws IOException {
        if (!hp.containsKey(unit) || !energy.containsKey(unit)) {
            throw new IOException("机体槽位 " + unit + " 缺少生命或能量配置");
        }
        return new Enemy(id, x, y, hp.get(unit), energy.get(unit));
    }

    private static int[] arguments(List<Instruction> code, int pc, Operand field) throws IOException {
        int arity = switch (field) {
            case InitDeployMek -> 8;
            case MidDeployPreparedMek -> 6;
            case BGMPlay -> 5;
            case CreateMekWithoutDeploy -> 4;
            case LoadMap -> 3;
            default -> 2;
        };
        int start = pc - 2 * arity;
        if (start < 0 || (code.get(pc).getOperandNum() >>> 16) != arity) {
            throw new IOException(field + " 参数数量不符，指令 " + pc);
        }
        int[] args = new int[arity];
        for (int i = 0; i < arity; i++) {
            Instruction val = code.get(start + 2 * i);
            Instruction param = code.get(start + 2 * i + 1);
            if (val.getOpcodeNum() != VAL.code || param.getOpcodeNum() != PARAM.code || param.getOperandNum() != 0) {
                throw new IOException(field + " 应使用整数参数，指令 " + pc);
            }
            args[i] = val.getOperandNum();
        }
        return args;
    }

    private static void compareScript(Bin actual, Bin expected) throws IOException {
        if (actual.getPreCount() != 0 || actual.getTailRaw() != null
                || !actual.getStringTable().equals(expected.getStringTable())
                || !actual.getProperties().equals(expected.getProperties())
                || !actual.getProperties2().equals(expected.getProperties2())
                || !Arrays.deepEquals(actual.getTable().toArray(), expected.getTable().toArray())) {
            throw new IOException("脚本常量或入口表异常");
        }
        compareCode(actual.getInstructions(), expected.getInstructions());
    }

    static void compareCode(List<Instruction> actual, List<Instruction> expected) throws IOException {
        if (actual.size() != expected.size()) {
            throw new IOException("脚本指令总数不符");
        }
        for (int i = 0; i < actual.size(); i++) {
            Instruction a = actual.get(i);
            Instruction b = expected.get(i);
            if (a.getOpcodeNum() != b.getOpcodeNum() || a.getOperandNum() != b.getOperandNum()) {
                throw new IOException("脚本指令 " + i + " 不符，实际为 " + a.getOpcodeNum() + "/" + a.getOperandNum());
            }
        }
    }
}
