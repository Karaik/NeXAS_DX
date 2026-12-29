package com.giga.nexas.stage.campaign.dx;

import com.giga.nexas.dto.bsdx.bin.Bin.Instruction;
import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.stage.ai.NightmareRoster;
import com.giga.nexas.stage.compiler.camera.FormationCamera;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.SetMekAi;

/**
 * Three 1.08 Nightmare mirrors. The editor's regular encounter format cannot
 * express the original camera timing, per-unit modifiers or Makoto's LIGHT AI.
 * Use the matching player's Update.pac scripts for these exact definitions only.
 */
public final class DxNightmares {
    private static final int TRANQUILIZER = 18;
    private static final int YUKIE = 25;
    private static final int METAPHOR = 82;
    private record Source(String name, String hash, HellStage stage) {}

    private static final Map<Integer, Source> SOURCES = Map.of(
            80, new Source("Hell352：悪夢.bin",
                    "e8a2a78c03a91b2cd733c918aefe31444df9f886e3ef6ba58c939f2bcd104432",
                    new HellStage(80, "悪夢", "私……私、信じてる……。@nあなたなら、きっとこの悪夢を終わらせられるって……。",
                            101, 70, 2208, 2384, METAPHOR, 80, List.of(
                            new Enemy(0, 50, 50, 600, 0), new Enemy(26, -50, 50, 700, 0),
                            new Enemy(TRANQUILIZER, 75, -50, 720, 0), new Enemy(19, -75, -25, 820, 0),
                            new Enemy(TRANQUILIZER, 0, -150, 720, 0)), List.of())),
            94, new Source("Hell712：悪夢_02.bin",
                    "dfadbcbc779ea416c76ee18ee4e591215179a95028ae099028eb54fb68f1938a",
                    new HellStage(94, "悪夢アナザーバージョン", "悪夢とはまた違った悪夢。@n貴方にこの悪夢を終わらせることができるのでしょうか？",
                            101, 48, 1510, 2100, METAPHOR, 0, List.of(
                            new Enemy(8, 50, 50, 650, 50), new Enemy(24, -50, 50, 700, 50),
                            new Enemy(TRANQUILIZER, 75, -50, 900, 50), new Enemy(19, -75, -25, 750, 50)), List.of())),
            100, new Source("Hell801：悪夢_03.bin",
                    "ec51ebba55b7ac8c18fd4644e2435d72aca0b308e3eb4cf2ab9f24b95927e953",
                    new HellStage(100, "悪夢・ゼロ", "私の悪夢はあの日からずっと続いているわ……。@n今度の悪夢はいったいいつ終わるのかしら？",
                            101, 18, 1824, 1600, METAPHOR, 0, List.of(
                            new Enemy(YUKIE, 80, 50, 650, 50), new Enemy(16, -150, -50, 900, 50),
                            new Enemy(8, -80, 50, 700, 50), new Enemy(22, 150, -50, 800, 50)), List.of())));

    private DxNightmares() {}

    public static List<String> sources() {
        return List.of(source(80).name(), source(94).name(), source(100).name());
    }

    private static Source source(int slot) {
        var source = SOURCES.get(slot);
        if (source == null) throw new IllegalArgumentException("No stock Nightmare mirror for slot " + slot);
        return source;
    }

    public static HellStage stage(int slot) { return source(slot).stage(); }

    public static boolean matches(HellStage stage) {
        return stage != null && SOURCES.containsKey(stage.slot()) && stage(stage.slot()).equals(stage);
    }

    public static List<Object> menu(HellStage stage, List<Object> stock) {
        if (!matches(stage) || stock.size() != 23 || !stage.title().equals(stock.get(0))
                || !Integer.valueOf(stage.mapId()).equals(stock.get(2))) {
            throw new IllegalArgumentException("Expected the matching 1.08 Nightmare stage and menu row.");
        }
        var copy = new ArrayList<>(stock);
        // Keep the original display order and concealed enemy counts. Do not
        // tie the new entry to the original stage 80's shop unlock (item 230).
        copy.set(19, -1);
        copy.set(1, stage.level());
        copy.set(22, stage.description());
        if (stage.slot() == 80) copy.set(13, 2);    // Third displayed enemy type is Tranquilizer.
        if (stage.slot() == 100) copy.set(6, YUKIE); // Kou is fourth in the menu but first in combat.
        return copy;
    }

    public static Bin emit(Path bsdxRoot, HellStage stage) throws IOException {
        return emit(bsdxRoot, stage, true);
    }

    static Bin emit(Path bsdxRoot, HellStage stage, boolean frameEnemies) throws IOException {
        if (!matches(stage)) throw new IOException("The Nightmare definition has been edited.");
        var source = source(stage.slot());
        var path = bsdxRoot.resolve("bin").resolve(source.name());
        byte[] bytes = Files.readAllBytes(path);
        // Each pinned script is straight-line code with no jump targets to
        // relocate. Reject foreign scripts before using any of the PCs below.
        try {
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if (!source.hash().equals(hash)) throw new IOException("Unexpected 1.08 source " + source.name());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("Missing SHA-256 provider", e);
        }
        var original = new BinParser().parse(bytes, source.name(), StageFormat.CHARSET.name());
        var code = original.getInstructions();
        switch (stage.slot()) {
            case 80 -> {
                var select = aggressiveProfiles(code, stage, 74, 9, 25, 41, 57);
                secondTranquilizer(code, stage.opening().get(4), select);
            }
            case 94 -> {
                // In the chapel, change only the four AI profiles. Keep every
                // original buff, energy value, landing, camera and music cue.
                var select = aggressiveProfiles(code, stage, 64, 6, 19, 34, 49);
                code.addAll(302, select); // after player energy and before enemy HP
            }
            case 100 -> {
                // Three references, all to enemy slot 1. Leave player -1, all
                // 48 modifiers, Makoto's LIGHT table and the other units alone.
                replace(code, 2, 0, YUKIE);   // LoadMek
                replace(code, 66, 0, YUKIE);  // EraseMek
                replace(code, 177, 0, YUKIE); // InitDeployMek
            }
            default -> throw new IOException("Unknown Nightmare slot");
        }
        if (frameEnemies) frameOpening(code, stage);
        int marker = 0;
        for (int pc = 0; pc < code.size(); pc++) {
            var ins = code.get(pc);
            ins.setIndex(pc);
            if (ins.getOpcodeNum() == MARKER.code) ins.setOperandNum(marker++);
            // BinParser also caches non-call operands as text. BinGenerator
            // prioritizes that editor field, even when operandNum was changed.
            if (ins.getOpcodeNum() != CALL.code) ins.setNativeFunction(null);
        }
        return original;
    }

    private static void frameOpening(List<Instruction> code, HellStage stage) throws IOException {
        var shots = FormationCamera.plan(stage);
        if (shots.size() != 1) throw new IOException("Unexpected spread in the original DX formation");
        var shot = shots.get(0);
        // The three pinned scripts share the same arithmetic for the enemy
        // close-up after the music starts: x - 400, y - 35 - 300. Only change
        // these literals, the zoom pair and the landing shake. The surrounding
        // player shots and every native call stay at their original positions.
        boolean intro = false;
        int scrolls = 0, zooms = 0;
        for (int pc = 0; pc < code.size(); pc++) {
            var op = code.get(pc);
            if (op.getOpcodeNum() != CALL.code) continue;
            int id = op.getOperandNum() & 0xffff;
            if (id == Operand.ShowOpenCombat.code) break;
            if (id == Operand.BGMPlay.code) intro = true;
            if (!intro) continue;
            if (id == Operand.Scroll.code) {
                replace(code, pc - 24, 10, 0);
                replace(code, pc - 19, 400, stage.centerX() - shot.left());
                replace(code, pc - 12, 35, stage.centerY() - shot.centerY());
                scrolls++;
            } else if (id == Operand.Zoom.code) {
                int old = zooms == 0 ? 300 : 280;
                int value = zooms == 0 ? shot.percent() : shot.endPercent();
                replace(code, pc - 10, old, value);
                replace(code, pc - 8, old, value);
                zooms++;
            } else if (id == Operand.Shake.code) {
                replace(code, pc - 6, 24, 6);
            }
        }
        if (scrolls != 1 || zooms != 2) throw new IOException("Unexpected DX camera sequence");
    }

    private static List<Instruction> aggressiveProfiles(List<Instruction> code, HellStage stage,
                                                        int eraseDelta, int... loadPcs) throws IOException {
        // LoadMek and EraseMek are per distinct model. SetMekAi is per deployed
        // slot, so both Tranquilizers use the same resource and each gets an AI.
        var roster = stage.roster();
        if (roster.size() != loadPcs.length) throw new IOException("Unexpected Nightmare roster");
        int index = 0;
        for (int id : roster.keySet()) {
            int profile = NightmareRoster.profile(id);
            if (profile <= 0) throw new IOException("Missing HELL_EX for " + id);
            // Makoto loads LIGHT (literal 1). The other stock scripts encode
            // the default as 1 * -1. Replace just the signed factor there.
            int expected = id == 8 ? 1 : -1;
            int pc = loadPcs[index++];
            replace(code, pc, expected, profile);
            replace(code, pc + eraseDelta, expected, profile);
        }
        var select = new ArrayList<Instruction>();
        for (int i = 0; i < stage.opening().size(); i++) {
            int profile = NightmareRoster.profile(stage.opening().get(i).mekaId());
            select.add(instruction(MARKER, 0));
            select.add(instruction(VAL, i + 1));
            select.add(instruction(PARAM, 0));
            select.add(instruction(VAL, profile));
            select.add(instruction(PARAM, 0));
            select.add(instruction(CALL, (2 << 16) | SetMekAi.code));
            select.add(instruction(MARKER, 0));
        }
        return select;
    }

    private static void secondTranquilizer(List<Instruction> code, Enemy extra,
                                          List<Instruction> select) throws IOException {
        // Hell352 uses a line-number instruction after each opening marker.
        // Clone slot 3's deployment, 720 HP parameter and landing in descending
        // PC order. The new unit is on the clear rear tile (2208, 2234).
        var landing = copyToFifthSlot(code, 570, 584);
        var health = copyToFifthSlot(code, 345, 353);
        var deploy = copyToFifthSlot(code, 253, 283);
        replace(deploy, 13, 75, extra.x());
        replace(deploy, 20, 50, -extra.y());
        code.addAll(598, landing);
        code.addAll(361, health);
        code.addAll(329, select);
        code.addAll(313, deploy);
    }

    private static List<Instruction> copyToFifthSlot(List<Instruction> code, int from, int to) throws IOException {
        var copy = new ArrayList<Instruction>();
        for (int pc = from; pc < to; pc++) {
            var original = code.get(pc);
            var ins = new Instruction();
            ins.setOpcodeNum(original.getOpcodeNum());
            ins.setOperandNum(original.getOperandNum());
            copy.add(ins);
        }
        replace(copy, 2, 3, 5);
        return copy;
    }

    private static void replace(List<Instruction> code, int pc, int expected, int value) throws IOException {
        var ins = code.get(pc);
        if (ins.getOpcodeNum() != VAL.code || ins.getOperandNum() != expected) {
            throw new IOException("Unexpected Nightmare operand at PC " + pc);
        }
        ins.setOperandNum(value);
    }

    private static Instruction instruction(Opcode op, int operand) {
        var ins = new Instruction();
        ins.setOpcodeNum(op.code);
        ins.setOperandNum(operand);
        return ins;
    }
}
