package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static com.giga.nexas.stage.compiler.HellScriptEmitter.COMBAT_BANK;
import static com.giga.nexas.stage.compiler.HellScriptEmitter.FIRST_RESERVE;
import static com.giga.nexas.stage.compiler.HellStageRules.PLAYER_OFFSET_Y;
import static com.giga.nexas.stage.compiler.HellStageRules.TIMED;

/**
 * Editable combat setup for a single stage. Only calls represented by HellStage are shown.
 * The formatter reads actual emitted VM instructions, so native argument order, fixed values
 * and unit numbering stay coupled to the compiler used for export.
 */
public final class NativeStageScript {
    private static final Map<Operand, Integer> ARITY = Map.of(
            LoadMap, 3, InitDeployMek, 8, SetMekEnergy, 2, SetMekBuff, 3, SetMekHealthHellDefault, 2,
            CreateMekWithoutDeploy, 4, SetMekHealthByLevelATimes10, 2, MidDeployPreparedMek, 6, BGMPlay, 5);
    private static final Map<Integer, Operand> METHODS = ARITY.keySet().stream()
            .collect(Collectors.toUnmodifiableMap(op -> op.code, Function.identity()));
    private static final Pattern ENTRY = Pattern.compile("entry\\s+" + COMBAT_BANK);
    private static final Pattern CALL = Pattern.compile("(?:syscall\\s+)?([A-Za-z_][A-Za-z_0-9]*)\\s*\\(([^()]*)\\)\\s*;?");

    private NativeStageScript() {
    }

    /** Format native calls with absolute spawn coordinates. The menu metadata stays in the inspector. */
    public static String format(HellStage stage) {
        StringBuilder text = new StringBuilder("""
                // The compiler adds resources, AI profiles, victory rules and camera movement.
                // Keep unit IDs consecutive. Edit one call per line using decimal integers.
                // Comments are regenerated from the stage. Change the first LoadMap argument to select a map.
                """);
        if (Ps2Encounter.v3Finale(stage)) {
            text.append("// V3 finale. Keep speed modifiers 7-12 intact. Edit damage 3 and 4 equally for all enemies.\n");
        } else if (Ps2Encounter.splitPower(stage)) {
            text.append("// PS2 Hell 35 uses melee +47 and ranged +100. Set both to the same new value to override.\n");
        } else {
            text.append("// SetMekBuff(slot, 3/4, delta) adjusts melee/ranged attack. Use the same delta for every enemy.\n");
        }
        text.append("entry ").append(COMBAT_BANK).append('\n');
        boolean reserves = false;
        boolean queue = false;
        for (Call call : emitted(stage)) {
            switch (call.method) {
                case InitDeployMek -> {
                    if (call.arg(0) == 0) {
                        text.append("\n// Unit, team, meka, control, world X, world Y, height, angle\n");
                        text.append("// Edit world X and Y for every unit and the meka ID for enemies.\n");
                        text.append("// Unit 0 uses the selected player. Its Y is 400 below the formation center.\n");
                    }
                }
                case SetMekEnergy -> {
                    if (call.arg(0) == 0) {
                        text.append("\n// Starting energy and health by unit ID\n");
                    }
                }
                case CreateMekWithoutDeploy -> {
                    if (!reserves) {
                        text.append("\n// Reserves start at unit ").append(FIRST_RESERVE)
                                .append(". Set the meka ID in argument 3, then set health and energy.\n");
                        reserves = true;
                    }
                }
                case MidDeployPreparedMek -> {
                    if (!queue) {
                        text.append("\n// Remaining enemies, delay in frames, reserve ID, spawn point, height, skip delay\n");
                        text.append("// 0 waits for a clear. 99 uses a timer. 99, 0 joins the preceding wave.\n");
                        queue = true;
                    }
                }
                case BGMPlay -> text.append("\n// Change the first BGMPlay argument to select battle music.\n");
                default -> { }
            }
            text.append("syscall ").append(call.method).append('(');
            for (int i = 0; i < call.args.size(); i++) {
                if (i > 0) text.append(", ");
                text.append(call.arg(i));
            }
            text.append(")\n");
        }
        return text.toString();
    }

    /**
     * Rebuild the stage without changing its slot, title, briefing or displayed level.
     * Reject every supplied argument the compiler could not reproduce on the next export.
     */
    public static HellStage parse(HellStage original, String text) throws IOException {
        if (original == null) throw new IOException("Select a stage before editing its native calls.");
        if (text == null || text.isBlank()) throw new IOException("Enter the stage setup for entry " + COMBAT_BANK + ".");
        List<Call> calls = tokenize(text);
        Cursor source = new Cursor(calls);
        int map = source.take(LoadMap).arg(0);
        Call player = source.unit(InitDeployMek, 0);
        int x = player.arg(4);
        int y = subtract(player, player.arg(5), PLAYER_OFFSET_Y);

        List<Call> positions = new ArrayList<>();
        while (source.at(InitDeployMek)) {
            positions.add(source.unit(InitDeployMek, positions.size() + 1));
        }
        int energy = source.unit(SetMekEnergy, 0).arg(1);
        List<Enemy> opening = new ArrayList<>();
        for (Call spawn : positions) {
            opening.add(source.enemy(spawn, SetMekHealthHellDefault,
                    subtract(spawn, spawn.arg(4), x), subtract(spawn, spawn.arg(5), y)));
        }

        List<Enemy> reserves = new ArrayList<>();
        while (source.at(CreateMekWithoutDeploy)) {
            Call spawn = source.unit(CreateMekWithoutDeploy, FIRST_RESERVE + reserves.size());
            reserves.add(source.enemy(spawn, SetMekHealthByLevelATimes10, 0, 0));
        }
        List<Wave> waves = new ArrayList<>();
        int next = 0;
        while (next < reserves.size()) {
            Call leader = source.take(MidDeployPreparedMek);
            if (leader.follows()) throw error(leader.line, "The first reserve needs a trigger. Use a positive delay with 99.");
            List<Enemy> units = new ArrayList<>();
            units.add(reserves.get(next++));
            while (next < reserves.size() && source.at(MidDeployPreparedMek) && source.peek().follows()) {
                source.take(MidDeployPreparedMek);
                units.add(reserves.get(next++));
            }
            waves.add(new Wave(leader.arg(0), leader.arg(1), List.copyOf(units)));
        }
        int music = source.take(BGMPlay).arg(0);
        if (source.peek() != null) {
            throw error(source.peek().line, "Unexpected call after BGMPlay.");
        }

        HellStage result = new HellStage(original.slot(), original.title(), original.description(), original.level(),
                map, x, y, music, energy, List.copyOf(opening), List.copyOf(waves), source.attackPercent);
        List<String> errors = HellStageRules.validate(List.of(result));
        if (!errors.isEmpty()) throw new IOException(String.join("\n", errors));
        verifyReversible(calls, emitted(result));
        return result;
    }

    private static int subtract(Call call, int value, int offset) throws IOException {
        try {
            return Math.subtractExact(value, offset);
        } catch (ArithmeticException overflow) {
            throw error(call.line, "Spawn coordinates exceed the signed 32-bit range.");
        }
    }

    private static List<Call> emitted(HellStage stage) {
        var code = new HellScriptEmitter().emit(stage, Ps2Encounter.recognises(stage)).getInstructions();
        List<Call> calls = new ArrayList<>();
        for (var instruction : code) {
            if (instruction.getOpcodeNum() != Opcode.CALL.code) continue;
            int word = instruction.getOperandNum();
            Operand method = METHODS.get(word & 0xFFFF);
            if (method == null) continue;
            int arity = word >>> 16;
            if (arity != ARITY.get(method)) throw new IllegalStateException("Unexpected argument count for " + method);
            List<Integer> args = new ArrayList<>(arity);
            for (int i = instruction.getIndex() - arity * 2; i < instruction.getIndex(); i += 2) {
                var value = code.get(i);
                var parameter = code.get(i + 1);
                if (value.getOpcodeNum() != Opcode.VAL.code || parameter.getOpcodeNum() != Opcode.PARAM.code
                        || parameter.getOperandNum() != 0) {
                    throw new IllegalStateException("Expected an integer argument for " + method);
                }
                args.add(value.getOperandNum());
            }
            calls.add(new Call(method, args, 0));
        }
        return calls;
    }

    private static void verifyReversible(List<Call> input, List<Call> generated) throws IOException {
        if (input.size() != generated.size()) throw new IOException("The exported stage would have a different call count.");
        for (int i = 0; i < input.size(); i++) {
            Call actual = input.get(i);
            Call expected = generated.get(i);
            if (actual.method != expected.method) throw error(actual.line, "Expected " + expected.method + ".");
            for (int j = 0; j < actual.args.size(); j++) {
                if (actual.arg(j) != expected.arg(j)) {
                    throw error(actual.line, actual.method + " argument " + (j + 1) + " must be " + expected.arg(j)
                            + " in this stage. Use the BIN editor to change generated logic.");
                }
            }
        }
    }

    private static List<Call> tokenize(String text) throws IOException {
        List<Call> calls = new ArrayList<>();
        boolean entry = false;
        int line = 0;
        for (String raw : text.split("\\R")) {
            line++;
            int comment = raw.indexOf("//");
            String statement = (comment < 0 ? raw : raw.substring(0, comment)).strip();
            if (statement.isEmpty()) continue;
            if (!entry) {
                if (!ENTRY.matcher(statement).matches()) throw error(line, "Start with entry " + COMBAT_BANK + ".");
                entry = true;
                continue;
            }
            var matcher = CALL.matcher(statement);
            if (!matcher.matches()) throw error(line, "Expected one call such as syscall SetMekEnergy(0, 100).");
            Operand method;
            try {
                method = Operand.valueOf(matcher.group(1));
            } catch (IllegalArgumentException e) {
                throw error(line, "Unknown native call " + matcher.group(1) + ".");
            }
            if (!ARITY.containsKey(method)) {
                throw error(line, method + " cannot be stored in a visual stage. Use the BIN editor for this call.");
            }
            String[] values = matcher.group(2).split(",", -1);
            if (values.length != ARITY.get(method)) {
                throw error(line, method + " requires " + ARITY.get(method) + " arguments.");
            }
            List<Integer> args = new ArrayList<>(values.length);
            for (String value : values) {
                try {
                    args.add(Integer.parseInt(value.strip()));
                } catch (NumberFormatException e) {
                    throw error(line, method + " argument " + (args.size() + 1) + " must be a signed 32-bit integer.");
                }
            }
            calls.add(new Call(method, args, line));
        }
        if (!entry) throw new IOException("Missing entry " + COMBAT_BANK + ".");
        return calls;
    }

    private static IOException error(int line, String message) {
        return new IOException("Line " + line + " · " + message);
    }

    private record Call(Operand method, List<Integer> args, int line) {
        int arg(int index) {
            return args.get(index);
        }

        boolean follows() {
            return arg(0) == TIMED && arg(1) == 0;
        }
    }

    private static final class Cursor {
        private final List<Call> calls;
        private int index;
        private int attackPercent = 100;

        Cursor(List<Call> calls) {
            this.calls = calls;
        }

        Call peek() {
            return index < calls.size() ? calls.get(index) : null;
        }

        boolean at(Operand method) {
            return peek() != null && peek().method == method;
        }

        Call take(Operand method) throws IOException {
            if (peek() == null) throw new IOException("Missing " + method + " at the end of the stage.");
            if (!at(method)) throw error(peek().line, "Expected " + method + " before " + peek().method + ".");
            return calls.get(index++);
        }

        Call unit(Operand method, int slot) throws IOException {
            Call call = take(method);
            if (call.arg(0) != slot) throw error(call.line, method + " must refer to unit " + slot + " here.");
            return call;
        }

        Enemy enemy(Call spawn, Operand healthMethod, int x, int y) throws IOException {
            int hp = unit(healthMethod, spawn.arg(0)).arg(1);
            int energy = unit(SetMekEnergy, spawn.arg(0)).arg(1);
            // The six speed modifiers are generated from the exact V3 roster.
            // verifyReversible checks every value and rejects them on other stages.
            if (at(SetMekBuff) && peek().arg(1) == 7) {
                for (int type = 7; type <= 12; type++) {
                    var speed = unit(SetMekBuff, spawn.arg(0));
                    if (speed.arg(1) != type) throw error(speed.line, "Expected speed modifier " + type + ".");
                }
            }
            if (at(SetMekBuff)) {
                Call melee = unit(SetMekBuff, spawn.arg(0));
                Call ranged = unit(SetMekBuff, spawn.arg(0));
                if (melee.arg(1) != HellScriptEmitter.MELEE_ATTACK || ranged.arg(1) != HellScriptEmitter.RANGED_ATTACK
                        || melee.arg(2) != ranged.arg(2) && !(melee.arg(2) == 47 && ranged.arg(2) == 100)) {
                    throw error(melee.line, "Use matching attack adjustments for melee (3) and ranged (4).");
                }
                attackPercent = 100 + melee.arg(2);
            }
            return new Enemy(spawn.arg(2), x, y, hp, energy);
        }
    }
}
