package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public final class BfeCpu extends Bfe {
    private short hpBars, hpBarsLevel, armor, armorLevel, defense, defenseLevel;
    private short meleePower, meleePowerLevel, meleeHeat, meleeHeatLevel;
    private short shotPower, shotPowerLevel, shotHeat, shotHeatLevel;
    private short[] money;
    private int mechType;
    private byte byteField33;
    private short[] movementSounds;
    private short shortField48;
    private List<Move> moves = new ArrayList<>();
    private List<Combo> combos = new ArrayList<>();
    private List<Counter> counters = new ArrayList<>();

    public static BfeCpu parse(byte[] data, Charset encoding) throws IOException {
        BfeCpu result = new BfeCpu();
        result.load("cpu", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) {
        hpBars = in.readShort();
        hpBarsLevel = in.readShort();
        armor = in.readShort();
        armorLevel = in.readShort();
        defense = in.readShort();
        defenseLevel = in.readShort();
        meleePower = in.readShort();
        meleePowerLevel = in.readShort();
        meleeHeat = in.readShort();
        meleeHeatLevel = in.readShort();
        shotPower = in.readShort();
        shotPowerLevel = in.readShort();
        shotHeat = in.readShort();
        shotHeatLevel = in.readShort();
        money = shorts(in, 2);
        mechType = u8(in);
        byteField33 = in.readByte();
        movementSounds = shorts(in, 6);
        int moveCount = u16(in);
        shortField48 = in.readShort();
        require(moveCount == u16(in), "Mismatched CPU move counts");
        for (int i = 0; i < moveCount; i++) {
            moves.add(new Move(u16(in), u8(in), u8(in), in.readInt(), shorts(in, 20),
                    in.readShort(), in.readShort(), in.readShort(), in.readShort(), readCondition(in), in.readInt()));
        }
        int comboCount = u16(in);
        for (int i = 0; i < comboCount; i++) {
            Combo combo = new Combo();
            combo.interrupt = u8(in);
            combo.tail = in.readBytes(3);
            int count = u16(in);
            for (int j = 0; j < count; j++) {
                Attack attack = new Attack();
                attack.flags = u8(in);
                attack.byteField1 = in.readByte();
                attack.skill = in.readShort();
                attack.cancelWhen = in.readShort();
                attack.time = in.readShort();
                attack.levelCorrection = in.readShort();
                attack.interruptProbability = in.readShort();
                attack.condition = readCondition(in);
                combo.attacks.add(attack);
            }
            combos.add(combo);
        }
        int counterCount = u16(in);
        for (int i = 0; i < counterCount; i++) {
            counters.add(new Counter(u8(in), in.readByte(), in.readShort(), u8(in), u8(in), in.readShort(),
                    in.readShort(), in.readShort(), in.readShort(), shorts(in, 5)));
        }
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        out.writeShort(hpBars);
        out.writeShort(hpBarsLevel);
        out.writeShort(armor);
        out.writeShort(armorLevel);
        out.writeShort(defense);
        out.writeShort(defenseLevel);
        out.writeShort(meleePower);
        out.writeShort(meleePowerLevel);
        out.writeShort(meleeHeat);
        out.writeShort(meleeHeatLevel);
        out.writeShort(shotPower);
        out.writeShort(shotPowerLevel);
        out.writeShort(shotHeat);
        out.writeShort(shotHeatLevel);
        shorts(out, money, 2);
        u8(out, mechType);
        out.writeByte(byteField33);
        shorts(out, movementSounds, 6);
        u16(out, moves.size());
        out.writeShort(shortField48);
        u16(out, moves.size());
        for (Move move : moves) {
            u16(out, move.flags);
            u8(out, move.type);
            u8(out, move.target);
            out.writeInt(move.targetVariable);
            shorts(out, move.parameters, 20);
            out.writeShort(move.preWait);
            out.writeShort(move.time);
            out.writeShort(move.attackProbability);
            out.writeShort(move.shortField54);
            writeCondition(out, move.condition);
            out.writeInt(move.endCondition);
        }
        u16(out, combos.size());
        for (Combo combo : combos) {
            u8(out, combo.interrupt);
            bytes(out, combo.tail, 3);
            u16(out, combo.attacks.size());
            for (Attack attack : combo.attacks) {
                u8(out, attack.flags);
                out.writeByte(attack.byteField1);
                out.writeShort(attack.skill);
                out.writeShort(attack.cancelWhen);
                out.writeShort(attack.time);
                out.writeShort(attack.levelCorrection);
                out.writeShort(attack.interruptProbability);
                writeCondition(out, attack.condition);
            }
        }
        u16(out, counters.size());
        for (Counter counter : counters) {
            u8(out, counter.type);
            out.writeByte(counter.byteField1);
            out.writeShort(counter.action);
            u8(out, counter.value);
            u8(out, counter.requiredLevel);
            out.writeShort(counter.probability);
            out.writeShort(counter.levelProbability);
            out.writeShort(counter.delay);
            out.writeShort(counter.levelDelay);
            shorts(out, counter.parameters, 5);
        }
    }

    private static Condition readCondition(BinaryReader in) {
        return new Condition(u8(in), u8(in), in.readShort(), in.readInt(), in.readInt(), in.readInt(),
                in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readShort(), in.readShort());
    }

    private static void writeCondition(BinaryWriter out, Condition condition) throws IOException {
        u8(out, condition.priority);
        u8(out, condition.requiredLevel);
        out.writeShort(condition.shortField2);
        out.writeInt(condition.maxHp);
        out.writeInt(condition.minRange);
        out.writeInt(condition.maxRange);
        out.writeInt(condition.minHeight);
        out.writeInt(condition.maxHeight);
        out.writeInt(condition.selfState);
        out.writeInt(condition.enemyState);
        out.writeShort(condition.probability);
        out.writeShort(condition.cpuProbability);
    }

    public record Condition(int priority, int requiredLevel, short shortField2, int maxHp,
                            int minRange, int maxRange, int minHeight, int maxHeight, int selfState, int enemyState,
                            short probability, short cpuProbability) {}

    public record Move(int flags, int type, int target, int targetVariable, short[] parameters, short preWait,
                       short time, short attackProbability, short shortField54, Condition condition, int endCondition) {}

    public record Counter(int type, byte byteField1, short action, int value, int requiredLevel, short probability,
                          short levelProbability, short delay, short levelDelay, short[] parameters) {}

    @Getter
    @Setter
    public static final class Combo {
        private int interrupt;
        private byte[] tail;
        private List<Attack> attacks = new ArrayList<>();
    }

    @Getter
    @Setter
    public static final class Attack {
        private int flags;
        private byte byteField1;
        private short skill, cancelWhen, time, levelCorrection, interruptProbability;
        private Condition condition;
    }
}
