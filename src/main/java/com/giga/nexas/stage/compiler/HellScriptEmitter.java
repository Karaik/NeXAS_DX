package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.consts.Opcode;
import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.stage.ai.CampaignProfiles;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.ai.NightmareRoster;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.campaign.bhe.BheMirrors;
import com.giga.nexas.stage.campaign.bhe.BheScoreChanges;
import com.giga.nexas.stage.compiler.camera.FormationCamera;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.giga.nexas.dto.bsdx.bin.consts.Opcode.*;
import static com.giga.nexas.dto.bsdx.bin.consts.Operand.*;
import static com.giga.nexas.stage.compiler.HellStageRules.*;

/**
 * 从阵容直接生成 BSDX 的三个地狱模式入口。所有地图、机体和增援均来自项目，
 * 无需寻找一份结构相似的旧关卡脚本。原版 Hell706 说明了预备队登记和登场的顺序。
 */
final class HellScriptEmitter {
    static final int LOAD_BANK = 1000;
    static final int ERASE_BANK = 1003;
    static final int COMBAT_BANK = 1002;
    static final int FIRST_RESERVE = 100;
    static final int CPU_LEVEL = 10;
    static final int UNSPECIFIED = -999;
    private static final int PLAYER = 0;
    private static final int PLAYER_TEAM = 1;
    private static final int ENEMY_TEAM = 2;
    // 0x24A 写入战场机体的独立修正层。3、4 分别是打击和射击攻击力，
    // 基准值 100，脚本参数为加减值。只处理敌机槽，玩家使用相同机体时不受影响。
    static final int MELEE_ATTACK = 3;
    static final int RANGED_ATTACK = 4;
    private static final int SELECTED_MEKA = -1;
    private static final int PLAYER_CONTROL = 16;
    private static final int RESOURCE_MASK = 127;
    private static final int CAMERA_X = 400;
    private static final int CAMERA_Y = 300;

    private final List<Bin.Instruction> code = new ArrayList<>();
    private final List<byte[]> tables = new ArrayList<>();
    private int marker;
    private boolean elite;
    private boolean mirror;
    private HellStage ps2;
    private boolean v3Finale;
    private boolean splitPower;

    Bin emit(HellStage stage) {
        return emit(stage, false);
    }

    /** The normal editor still formats its editable subset. Preserve the native
     * per-unit settings only for exact, unmodified scenes on the appended route. */
    Bin emit(HellStage stage, boolean campaign) {
        return emit(stage, campaign, true);
    }

    // Only the importer can request the original fixed close-up for a byte-for-byte match.
    Bin emit(HellStage stage, boolean campaign, boolean frameEnemies) {
        ps2 = campaign && Ps2Encounter.recognises(stage) ? stage : null;
        v3Finale = Ps2Encounter.v3Finale(ps2);
        splitPower = ps2 != null && Ps2Encounter.splitPower(stage);
        elite = campaign && NightmareStages.usesSpecialAi(stage);
        mirror = campaign && BheMirrors.matches(stage);
        Map<Integer, Integer> roster = stage.roster();
        // 资源装载与释放的 AI 号必须一致，避免镜像战或重复机体泄漏引用。
        for (int bank : new int[]{LOAD_BANK, ERASE_BANK}) {
            begin(bank);
            for (int mekaId : roster.keySet()) {
                call(bank == LOAD_BANK ? LoadMek : EraseMek, mekaId, RESOURCE_MASK, profile(mekaId), -1);
            }
            if (bank == LOAD_BANK) {
                call(HellLoadMekFollow21D);
            }
            end();
        }

        begin(COMBAT_BANK);
        deployOpening(stage);
        deployReserves(stage.waves(), stage.enemyAttackPercent());
        // 原版 0x29F：第 0 组为歼灭全部敌军，第 50 组为玩家被击破。
        call(SetCondition, 0, 0, 6, UNSPECIFIED, UNSPECIFIED, 50);
        call(SetCondition, 50, 0, 5, PLAYER, UNSPECIFIED, 50);
        showOpening(stage, frameEnemies);
        end();

        Bin bin = new Bin();
        bin.setExtensionName("bin");
        bin.setCharset(CHARSET.name());
        bin.setInstructions(code);
        bin.setStringTable(List.of("Smash_DeepFootStomp12"));
        bin.setProperties(List.of("nX : bank(1002)", "nY : bank(1002)", "nZ : bank(1002)"));
        bin.setProperties2(List.of());
        bin.setTable(tables);
        return mirror ? BheScoreChanges.install(stage, bin) : bin;
    }

    private int profile(int mekaId) {
        if (ps2 != null) return Ps2Encounter.usesDonorDefault(ps2, mekaId) ? 0 : CampaignProfiles.bfeIndex(mekaId);
        if (elite) return NightmareRoster.profile(mekaId);
        return HellPilotAi.allIds().contains(mekaId) ? HellPilotAi.profileIndex(mekaId) : -1;
    }

    private void deployOpening(HellStage stage) {
        call(LoadMap, stage.mapId(), 0, 1);
        if (mirror) {
            for (int[] object : BheMirrors.objects(stage)) call(InitDeployTama, object);
        }
        call(InitDeployMek, PLAYER, PLAYER_TEAM, SELECTED_MEKA, PLAYER_CONTROL,
                stage.centerX(), stage.centerY() + PLAYER_OFFSET_Y, height(stage, PLAYER),
                mirror ? BheMirrors.angle(stage, PLAYER) : 180);
        int slot = 1;
        for (Enemy enemy : stage.opening()) {
            call(InitDeployMek, slot, ENEMY_TEAM, enemy.mekaId(), CPU_LEVEL,
                    stage.centerX() + enemy.x(), stage.centerY() + enemy.y(),
                    height(stage, slot), mirror ? BheMirrors.angle(stage, slot) : 0);
            slot++;
        }
        call(PlayStageBgm, 0, 0);
        call(SetMekEnergy, PLAYER, stage.playerEnergy());
        slot = 1;
        for (Enemy enemy : stage.opening()) {
            configure(slot++, enemy, SetMekHealthHellDefault, stage.enemyAttackPercent());
        }
        if (mirror) {
            for (int[] buff : BheMirrors.buffs(stage)) call(SetMekBuff, buff);
            // DX #585 selects a voice variant despite its historical enum name.
            int voice = BheMirrors.voiceSlot(stage);
            if (voice >= 0) call(SetMekVisibleState, voice, 1);
        }
    }

    private int height(HellStage stage, int slot) {
        return mirror ? BheMirrors.height(stage, slot) : (slot == PLAYER ? 1000 : 3000);
    }

    private void configure(int slot, Enemy enemy, Operand healthCommand, int attackPercent) {
        int profile = profile(enemy.mekaId());
        if (profile >= 0) {
            call(SetMekAi, slot, profile);
        }
        call(healthCommand, slot, enemy.health());
        call(SetMekEnergy, slot, enemy.energy());
        if (v3Finale) {
            // V3 Hell911 boosts four movement modes and two attack speeds.
            // These are independent of damage, even when attack is edited to 100%.
            for (int mode = 7; mode <= 10; mode++) call(SetMekBuff, slot, mode, 20);
            call(SetMekBuff, slot, 11, 10);
            call(SetMekBuff, slot, 12, 40);
        }
        if (attackPercent != 100) {
            call(SetMekBuff, slot, MELEE_ATTACK, attackPercent - 100);
            call(SetMekBuff, slot, RANGED_ATTACK, splitPower ? 100 : attackPercent - 100);
        }
    }

    private void deployReserves(List<Wave> waves, int attackPercent) {
        int slot = FIRST_RESERVE;
        for (Wave wave : waves) {
            for (Enemy enemy : wave.enemies()) {
                call(CreateMekWithoutDeploy, slot, ENEMY_TEAM, enemy.mekaId(), CPU_LEVEL);
                configure(slot++, enemy, SetMekHealthByLevelATimes10, attackPercent);
            }
        }
        // 0x29E 与 0x2A0 固定包围整张登场表。普通关卡也发送这对零参数调用。
        call(SetAllySpawnPoint);
        slot = FIRST_RESERVE;
        for (Wave wave : waves) {
            for (int i = 0; i < wave.enemies().size(); i++) {
                call(MidDeployPreparedMek, i == 0 ? wave.remaining() : TIMED,
                        i == 0 ? wave.delay() : 0, slot++, UNSPECIFIED, 0, 0);
            }
        }
        call(TriggerAllyAction);
    }

    private void showOpening(HellStage stage, boolean frameEnemies) {
        // 游戏会按地形修正出生高度，因此第一帧镜头使用引擎实际坐标。
        focusPlayer();
        call(SetRenderColorFilter, 0);
        call(SetMekTransparencyMode, PLAYER, 0);
        call(Zoom, 0, 300, 300, CAMERA_X, CAMERA_Y, 0);
        call(FadeIn, 50, 0);
        call(Wait, 10, 0);
        call(Zoom, 100, 100, 100, CAMERA_X, CAMERA_Y, 0);
        if (height(stage, PLAYER) > 0) call(SetMekLandingMotion, PLAYER, -200, UNSPECIFIED);
        for (int i = 1; i <= stage.opening().size(); i++) {
            if (height(stage, i) > 0) call(SetMekLandingMotion, i, -300, UNSPECIFIED);
        }
        call(SetMekAfterimageEffectRecovery, PLAYER, 30);
        call(RegisterMekSpawnPoint);
        call(DeleteAllySlot0);
        // DX #663（历史枚举名 DeleteAllySlot3）等待指定机体先离地再落地。
        // BHE 36、51 全员地面出生，没有 #601，空等会让开战脚本无法返回。
        if (height(stage, PLAYER) > 0) call(DeleteAllySlot3, PLAYER);
        call(Wait, 10, 0);
        int left = stage.centerX() - CAMERA_X;
        int top = stage.centerY() - CAMERA_Y;
        var shots = frameEnemies && !v3Finale ? FormationCamera.plan(stage) : List.<FormationCamera.Shot>of();
        // 地面出生的关卡不用等落地。第一镜直接对准敌军，避免过场从空地划过。
        if (shots.isEmpty()) call(Scroll, 30, left, top - 200, 0, 0);
        else if (height(stage, 1) > 0) {
            var first = shots.get(0);
            call(Scroll, 30, first.left(), first.top() - 100, 0, 0);
        }
        boolean enemyLanding = height(stage, 1) > 0;
        if (enemyLanding) call(DeleteAllySlot3, 1);
        call(BGMPlay, stage.bgm(), 100, 0, 100, 0);
        if (enemyLanding) call(SEPlay, 0, 100, 0, 100, 0);
        if (shots.isEmpty()) {
            legacyIntroduction(left, top);
        } else {
            int hold = FormationCamera.hold(shots.size(), height(stage, PLAYER) == 0 && !enemyLanding);
            introduceEnemies(shots, hold);
        }
        if (mirror && stage.slot() == 51) {
            for (int enemy = 1; enemy <= stage.opening().size(); enemy++) {
                call(SetMekAfterimageParamJ, enemy, 30);
                call(SetMekAfterimageEffectRecovery, enemy, 30);
            }
        }
        call(ShowOpenCombat);
        call(Scroll, 40, left, top + 300, 0, 0);
        call(SetScreenEffectB, 40, -998, 0, 0);
        call(Zoom, 40, 100, 100, CAMERA_X, CAMERA_Y, 0);
        call(Wait, 60, 0);
        call(SetScreenEffectB, 0, 0, 0, 0);
    }

    private void introduceEnemies(List<FormationCamera.Shot> shots, int hold) {
        for (int i = 0; i < shots.size(); i++) {
            var shot = shots.get(i);
            // 远距离换组用切镜，不把演出时间花在两组之间的空地图上。
            call(Scroll, 0, shot.left(), shot.top(), 0, 0);
            if (i == 0) call(SetScreenEffectB, 0, 1000, 1000, 0);
            call(Zoom, 0, shot.percent(), shot.percent(), CAMERA_X, CAMERA_Y, 0);
            if (shots.size() == 1) {
                int end = shot.endPercent();
                call(Zoom, hold, end, end, CAMERA_X, CAMERA_Y, 0);
                call(Shake, 20, 1, 6, 1, 0);
            }
            call(Wait, hold, 0);
        }
    }

    private void legacyIntroduction(int left, int top) {
        // The three-enemy Hell361 intro aims 50 units above the formation.
        // V3 scales its 300 -> 280 zoom pair to 200 -> floor(200 * 280 / 300).
        int start = v3Finale ? 200 : 300;
        int end = start * 280 / 300;
        call(Scroll, 10, left, v3Finale ? top - 50 : top, 0, 0);
        call(SetScreenEffectB, 0, 1000, 1000, 0);
        call(Zoom, 0, start, start, CAMERA_X, CAMERA_Y, 0);
        call(Zoom, 100, end, end, CAMERA_X, CAMERA_Y, 0);
        call(Shake, 50, 1, 24, 1, 0);
        call(BlurZoom, 0, 5, 10, 0);
        call(BlurZoom, 100, 0, 0, 0);
        call(Wait, 100, 0);
    }

    private void focusPlayer() {
        Operand[] coordinates = {GetMekInitialX, GetMekInitialY, GetMekInitialZ};
        for (int i = 0; i < coordinates.length; i++) {
            param(PLAYER, false);
            invoke(coordinates[i], 1);
            op(STORE, i);
        }
        // Scroll(0, nX - 400, nY - nZ - 300, 0, 0)
        op(MARKER, marker++);
        param(0, false);
        local(0);
        subtract(CAMERA_X);
        op(PARAM, 0);
        local(1);
        op(PUSH, 0);
        local(2);
        op(POP, 1);
        op(SUB, 0);
        subtract(CAMERA_Y);
        op(PARAM, 0);
        param(0, false);
        param(0, false);
        invoke(Scroll, 5);
        op(MARKER, marker++);
    }

    private void local(int index) {
        op(VAL, index);
        op(LOAD, 0);
    }

    private void subtract(int value) {
        op(PUSH, 0);
        op(VAL, value);
        op(POP, 1);
        op(SUB, 0);
    }

    private void begin(int bank) {
        // 每个入口在尾表有 68 字节：入口号、八个无绑定的参数槽和八个零。
        ByteBuffer table = ByteBuffer.allocate(17 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        table.putInt(bank);
        for (int i = 0; i < 8; i++) {
            table.putInt(-1);
        }
        tables.add(table.array());
        op(START, bank);
    }

    private void end() {
        call(Return);
        op(END, 0);
    }

    private void call(Operand function, int... args) {
        op(MARKER, marker++);
        for (int i = 0; i < args.length; i++) {
            param(args[i], function == SEPlay && i == 0);
        }
        invoke(function, args.length);
        op(MARKER, marker++);
    }

    private void param(int value, boolean string) {
        op(VAL, value);
        op(PARAM, string ? 1 : 0);
    }

    private void invoke(Operand function, int arity) {
        op(CALL, (arity << 16) | function.code);
    }

    private void op(Opcode opcode, int value) {
        Bin.Instruction instruction = new Bin.Instruction();
        instruction.setOpcodeNum(opcode.code);
        instruction.setOperandNum(value);
        instruction.setIndex(code.size());
        code.add(instruction);
    }
}
