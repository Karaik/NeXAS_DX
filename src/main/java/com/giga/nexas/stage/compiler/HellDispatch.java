package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.Bin.Instruction;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.stage.compiler.HellStageRules.SLOT_COUNT;

/** 对 Hell.bin 原生入口 9 的关卡号分派表扩容，不改变任何原版关卡号。 */
final class HellDispatch {
    static final int FIRST_SCRIPT = 3;
    private static final int BANK_DISPATCH = 9;

    private HellDispatch() {
    }

    /**
     * 在末项比较后插入新的三指令比较，在公共返回块前插入对应的 CallScript。
     * 分支操作数是目标 PC 减一。两个插入点之间的旧调用块只需平移第一个增量，
     * 跳过整张分派表的公共出口则须平移两个增量。每个新调用块沿用原参数传递约定。
     */
    static void extend(Bin dispatch, int extra) throws IOException {
        int test = verify(dispatch, SLOT_COUNT);
        List<Instruction> old = dispatch.getInstructions();
        int afterTests = test + 3;
        int lastCase = old.get(test + 2).getOperandNum() + 1;
        int exit = lastCase;
        while (exit < old.size() && old.get(exit).getOpcodeNum() != JMP.code) {
            exit++;
        }
        if (lastCase < afterTests || exit >= old.size() || old.get(exit).getOperandNum() != exit) {
            throw new IOException("The final Hell.bin branch does not return to the shared exit.");
        }
        int afterCases = exit + 1;
        int caseWidth = afterCases - lastCase;
        int testDelta = extra * (afterTests - test);
        int caseDelta = extra * caseWidth;
        int markers = (int) old.subList(lastCase, afterCases).stream().filter(i -> i.getOpcodeNum() == MARKER.code).count();
        List<Instruction> result = new ArrayList<>(old.size() + testDelta + caseDelta);
        for (int pc = 0; pc < old.size(); pc++) {
            if (pc == afterTests) {
                for (int n = 0; n < extra; n++) {
                    add(result, VAL.code, SLOT_COUNT + n + 1);
                    add(result, CMP_EQ.code, 0);
                    add(result, JMP_IF_TRUE.code, exit + testDelta + n * caseWidth);
                }
            }
            if (pc == afterCases) {
                for (int n = 1; n <= extra; n++) {
                    for (int j = lastCase; j < afterCases; j++) {
                        Instruction template = old.get(j);
                        int op = template.getOpcodeNum();
                        int arg = template.getOperandNum();
                        if (op == VAL.code && old.get(j + 1).getOpcodeNum() == PARAM.code
                                && old.get(j + 1).getOperandNum() == 1) {
                            arg += n;
                        } else if (op == MARKER.code) {
                            arg += n * markers;
                        } else if (op == JMP.code) {
                            arg = exit + testDelta + caseDelta;
                        }
                        add(result, op, arg);
                    }
                }
            }
            Instruction ins = old.get(pc);
            int op = ins.getOpcodeNum();
            int arg = ins.getOperandNum();
            if (op == JMP.code || op == JMP_IF_TRUE.code || op == JMP_IF_FALSE.code) {
                int target = arg + 1;
                if (target >= afterTests) {
                    arg += testDelta;
                }
                if (target >= afterCases) {
                    arg += caseDelta;
                }
            } else if (op == MARKER.code && pc >= afterCases) {
                arg += markers * extra;
            }
            add(result, op, arg);
        }
        dispatch.setInstructions(result);
    }

    private static void add(List<Instruction> code, int op, int arg) {
        Instruction instruction = new Instruction();
        instruction.setOpcodeNum(op);
        instruction.setOperandNum(arg);
        instruction.setIndex(code.size());
        code.add(instruction);
    }

    /**
     * 入口 9 按关卡编号比较后跳转到各自的 CallScript。
     * 验证每个分支实际引用的字符串下标，避免在其它版本的分发表上误写。
     */
    static int verify(Bin dispatch, int count) throws IOException {
        if (dispatch.getStringTable().size() != FIRST_SCRIPT + count) {
            throw new IOException("Hell.bin has the wrong number of stage names.");
        }
        List<Instruction> code = dispatch.getInstructions();
        boolean inDispatch = false;
        int nextSlot = 1;
        int lastTest = -1;
        for (int i = 0; i + 2 < code.size() && nextSlot <= count; i++) {
            Instruction ins = code.get(i);
            if (ins.getOpcodeNum() == START.code) {
                inDispatch = ins.getOperandNum() == BANK_DISPATCH;
            }
            if (!inDispatch || ins.getOpcodeNum() != VAL.code || ins.getOperandNum() != nextSlot
                    || code.get(i + 1).getOpcodeNum() != CMP_EQ.code || code.get(i + 2).getOpcodeNum() != JMP_IF_TRUE.code) {
                continue;
            }
            // 跳转指令指向目标块前一条指令，VM 在分派后自增 PC。
            int pc = code.get(i + 2).getOperandNum() + 1;
            while (pc >= 0 && pc < code.size() && code.get(pc).getOpcodeNum() == MARKER.code) {
                pc++;
            }
            if (pc < 0 || pc >= code.size() - 1 || code.get(pc).getOpcodeNum() != VAL.code
                    || code.get(pc).getOperandNum() != FIRST_SCRIPT + nextSlot - 1
                    || code.get(pc + 1).getOpcodeNum() != PARAM.code || code.get(pc + 1).getOperandNum() != 1) {
                throw new IOException("Hell.bin stage " + nextSlot + " has the wrong script index.");
            }
            while (pc < code.size() && code.get(pc).getOpcodeNum() != CALL.code) {
                pc++;
            }
            if (pc == code.size() || (code.get(pc).getOperandNum() & 0xFFFF) != Operand.CallScript.code) {
                throw new IOException("Hell.bin stage " + nextSlot + " is missing CallScript.");
            }
            lastTest = i;
            nextSlot++;
        }
        if (nextSlot <= count) {
            throw new IOException("Hell.bin is missing the branch for stage " + nextSlot + ".");
        }
        return lastTest;
    }
}
