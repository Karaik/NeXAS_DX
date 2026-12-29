package com.giga.nexas.stage.campaign.bhe;

import com.giga.nexas.dto.bsdx.bin.Bin.Instruction;
import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.stage.model.HellStage;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;

/**
 * 三个みさき随剩余敌机数依次切换曲目。BHE 的 #408/730/736/423/732 对应
 * DiveX 的 #160/671/677/393/673。回调沿用原版 Hell751/752 的槽 0 与 bank 110。
 * DX 的 Hell.bin 结算入口负责 DelCallObject(0)，不修改全局脚本。
 */
public final class BheScoreChanges {
    private static final int BANK = 110;
    private static final int UNUSED = 99999;
    private final List<Instruction> code;
    private int marker;

    private BheScoreChanges(List<Instruction> source) {
        // Extend only a newly emitted straight-line combat bank. Its Return
        // is the only instruction we replace; no existing jump target moves.
        int last = source.size() - 4;
        if (last < 0 || source.get(last).getOpcodeNum() != MARKER.code
                || source.get(last + 1).getOpcodeNum() != CALL.code
                || source.get(last + 1).getOperandNum() != Return.code
                || source.get(last + 2).getOpcodeNum() != MARKER.code
                || source.get(last + 3).getOpcodeNum() != END.code) {
            throw new IllegalArgumentException("Expected unmodified Hell combat exit");
        }
        code = new ArrayList<>(source.subList(0, last));
        marker = source.get(last).getOperandNum();
    }

    /** Called after all ordinary banks have been emitted. The opening BGM remains 105. */
    public static Bin install(HellStage stage, Bin script) {
        if (stage == null || stage.slot() != 67 || !BheMirrors.matches(stage)) return script;
        if (script.getTable().size() != 3 || stage.bgm() != 105) {
            throw new IllegalArgumentException("Unexpected three-Misaki script");
        }
        var changes = new BheScoreChanges(script.getInstructions());
        var strings = new ArrayList<>(script.getStringTable());
        changes.emit(strings.size());
        strings.add("HellEX067.bin");
        var tables = new ArrayList<>(script.getTable());
        var table = ByteBuffer.allocate(68).order(ByteOrder.LITTLE_ENDIAN).putInt(BANK);
        for (int i = 0; i < 8; i++) table.putInt(-1);
        tables.add(table.array());
        script.setInstructions(changes.code);
        script.setStringTable(strings);
        script.setTable(tables);
        return script;
    }

    private void emit(int filename) {
        // As in Hell751, condition type 7 counts live opponents plus reserves.
        // Last argument -1 keeps these observers out of the win/loss decision.
        call(SetCondition, 60, 8, 7, 2, 0, -1);
        call(SetCondition, 61, 8, 7, 1, 0, -1);
        call(SetCallObject, 0, filename, BANK, -1, -1,
                UNUSED, UNUSED, UNUSED, UNUSED, UNUSED, UNUSED, UNUSED, UNUSED);
        call(Return);
        op(END, 0);

        op(START, BANK);
        var second = phase(60, 113);
        var finish = op(JMP, 0); // At most one fade per update when two opponents fall together.
        second.setOperandNum(code.size() - 1);
        var end = phase(61, 114);
        // DX adds one to the stored PC. The callback has a bare END just like Hell751.
        finish.setOperandNum(code.size() - 1);
        end.setOperandNum(code.size() - 1);
        op(END, 0);
    }

    private Instruction phase(int condition, int track) {
        op(MARKER, marker++);
        op(VAL, condition);
        op(PARAM, 0);
        op(CALL, (1 << 16) | IsConditionSatisfied.code);
        op(PUSH, 0);
        op(VAL, 1);
        op(POP, 1);
        op(CMP_EQ, 0);
        var next = op(JMP_IF_FALSE, 0);
        call(BGMSyncCrossFade, track, 50);
        // #673 removes this exact condition (673250 -> 5E8280), so repeated
        // callbacks cannot restart the same track on every frame.
        call(GetConditionRelated, condition);
        return next;
    }

    private void call(Operand fn, int... args) {
        op(MARKER, marker++);
        for (int i = 0; i < args.length; i++) {
            op(VAL, args[i]);
            op(PARAM, fn == SetCallObject && i == 1 ? 1 : 0);
        }
        op(CALL, (args.length << 16) | fn.code);
        op(MARKER, marker++);
    }

    private Instruction op(Opcode opcode, int value) {
        var instruction = new Instruction();
        instruction.setOpcodeNum(opcode.code);
        instruction.setOperandNum(value);
        instruction.setIndex(code.size());
        code.add(instruction);
        return instruction;
    }
}
