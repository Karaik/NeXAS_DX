package com.giga.nexas.stage.ai.tactics;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;

import java.util.ArrayList;
import java.util.List;

/** 用 DX 原生单位编制 DEFAULT 和 HELL_EX 的移动、攻击与反应事件。 */
final class HellCpuEvents {
    private static final int ANY = -999;
    private static final int MOVE = 1;
    private static final int ATTACK = 2;
    private static final int DASH = 2;
    private static final int BOOST = 3;
    private static final int SEARCH = 4;
    private static final int MOBILE = 0x3f;
    private static final int READY = MOBILE | 0x2000;
    private static final int CAN_FINISH = READY | 0x4000;
    private static final int OVERHEATED = MOBILE | 0x8000;
    private static final int HIT = 0xc0;
    private static final int TARGET = MOBILE | HIT;
    private static final int INTERRUPTED = 0x7c0;
    private static final int ACTION_ENDED = INTERRUPTED | 0x20000;
    private static final int BY_ACTION = 0;
    private static final int CLOSE_PATH = 1;
    private static final int SHOT_PATH = 4;
    private static final int BLOCKED = 2;
    private static final int CONTACT = 0x03;
    private static final int RANGED = 0x0c;
    private static final int REGULAR = 0;
    private static final int FC = 1;

    private final Mek mek;
    private final List<CCpuEvent> events = new ArrayList<>();

    HellCpuEvents(Mek mek) {
        this.mek = mek;
    }

    boolean hasVisibleWeapon(String sequence) {
        return mek.getMekWeaponInfoMap().values().stream().anyMatch(weapon -> weapon != null
                && sequence.equals(weapon.getWeaponSequence()) && (weapon.getWeaponIdentifier() & 2) == 0);
    }

    /** Apply only after the stage-specific base rates. Never called by DEFAULT or BFE_HELL. */
    static List<CCpuEvent> elite(List<CCpuEvent> events) {
        for (var event : events) {
            if (event instanceof CCpuEventAttack) {
                event.setActivationProbability(Math.min(10_000, event.getActivationProbability() * 8));
            }
            event.setActivationProbabilityWhenCounter(Math.min(10_000, event.getActivationProbabilityWhenCounter() * 4));
        }
        return events;
    }

    /**
     * DX tests every candidate on every eligible frame. Keep the wide move
     * coverage, but account for the sum of several viable attacks. The old
     * 75–90% reactive rolls also made group fights nearly impossible to start.
     */
    List<CCpuEvent> events(boolean campaign) {
        for (var event : events) {
            if (event instanceof CCpuEventMove move) {
                if (move.getActivationProbabilityWhenCounter() > 0) {
                    move.setActivationProbabilityWhenCounter(campaign ? 1400 : 1000);
                }
                continue;
            }
            int rate = event.getActivationProbability();
            int reactive = event.getActivationProbabilityWhenCounter();
            if (rate > 0) {
                // In ten-thousandths. A normal ranged choice is 35 / 45 per
                // frame, a close hit is 84 / 108. A confirmed follow-up gets
                // its own higher rate, but cannot open against a resting unit.
                int scaled = rate * (campaign ? 18 : 14) / 100;
                event.setActivationProbability(Math.max(1, scaled));
            }
            if (reactive > 0) {
                event.setActivationProbabilityWhenCounter(reactive * (campaign ? 20 : 15) / 100);
            }
        }
        return events;
    }

    /**
     * 按角色选择期望距离。距离过远时接近，进入内圈后侧移或后撤。
     * 所有移动都有帧上限，追赶与后撤另设退出距离，避免地形挡路后长期跑向同一侧。
     */
    void spacing(int near, int far) {
        var close = move(DASH, 0, far, ANY, 2000, 40);
        close.setInt20(near);
        var pursue = move(SEARCH, 0, far + 100, ANY, 3000, 36);
        pursue.setInt20(far);
        pursue.setShort2((short) CLOSE_PATH);
        move(DASH, 90, near, far, 1250, 18);
        var retreat = move(DASH, 145, 0, near, 1200, 15);
        retreat.setInt19(far);
        var cool = move(BOOST, 135, 0, far, 10_000, 30);
        cool.setInt25(OVERHEATED);
        cool.setInt19(far + 100);
        cool.setInt27(INTERRUPTED | 0x2000);
        var detour = move(DASH, 75, 0, ANY, 3500, 24);
        detour.setShort2((short) BLOCKED);
        detour.setShort3((short) CLOSE_PATH);
        dodge(BOOST, 170, 250, CONTACT);
        dodge(DASH, 90, ANY, RANGED);
        dodge(BOOST, 75, ANY, RANGED);
    }

    private void dodge(int type, int angle, int maxDistance, int reaction) {
        var event = move(type, angle, 0, maxDistance, 0, 18);
        event.setInt25(MOBILE);
        react(event, reaction, 8500);
    }

    CCpuEventMove move(int type, int angle, int min, int max, int chance, int frames) {
        var event = new CCpuEventMove();
        common(event, MOVE, min, max, chance);
        event.setInt18(frames);
        event.setInt26(0);
        event.setInt27(INTERRUPTED);
        event.setMoveType(type);
        event.setMoveSpeed(0);
        event.setMoveInertia(0);
        event.setMoveTargetType(0);
        event.setMoveTargetAngleCorrection(angle);
        event.setViewpointType(1);
        event.setViewpointAngleCorrection(0);
        event.setJumpType(1);
        event.setAscentVar1(ANY);
        event.setAscentVar2(ANY);
        // 与原版同组移动标志，跟踪、面向目标、绕障、随机选取侧移方向。
        event.setGenericFlag(0x0f);
        // All moves, including pursuit, use the unmodified attack chance.
        event.setAttackProbabilityCorrection(100);
        return event;
    }

    void melee(int max, String... names) {
        for (String name : names) attack(name, 0, max, 600, CLOSE_PATH, REGULAR);
    }

    void advance(int min, int max, String... names) {
        for (String name : names) attack(name, min, max, 450, CLOSE_PATH, REGULAR);
    }

    void shoot(int min, int max, String... names) {
        for (String name : names) attack(name, min, max, 250, SHOT_PATH, REGULAR);
    }

    void track(int min, int max, String... names) {
        for (String name : names) height(attack(name, min, max, 200, SHOT_PATH, REGULAR), ANY, ANY);
    }

    void antiAir(int max, String name) {
        height(attack(name, 0, max, 900, BY_ACTION, REGULAR), 55, 350);
    }

    void follow(int max, String... names) {
        for (String name : names) {
            var event = attack(name, 0, max, 2500, BY_ACTION, REGULAR);
            event.setInt26(HIT);
            event.setInt1(6);
            height(event, -150, 200);
        }
    }

    void counter(int max, String name) {
        react(attack(name, 0, max, 0, BY_ACTION, REGULAR), CONTACT, 9000);
    }

    void intercept(int min, int max, String name) {
        var event = attack(name, min, max, 0, BY_ACTION, REGULAR);
        height(event, ANY, ANY);
        react(event, RANGED, 7500);
    }

    void desperation(int min, int max, String name) {
        var event = attack(name, min, max, 700, BY_ACTION, REGULAR);
        event.setActivationDurabilityMaxPercentage(50);
    }

    void finisher(int min, int max, String name) {
        var event = attack(name, min, max, 1200, BY_ACTION, FC);
        event.setInt1(5);
        event.setInt25(CAN_FINISH);
        height(event, -100, 150);
    }

    static void react(CCpuEvent event, int mask, int chance) {
        event.setShort4((short) mask);
        event.setActivationProbabilityWhenCounter(chance);
    }

    private CCpuEventAttack attack(String name, int min, int max, int chance, int path, int category) {
        // 派生动作可能与原招共享 weaponSequence。按最终 MEK 中的独立日文名绑定，保留真实行号。
        Integer row = null;
        for (var entry : mek.getMekWeaponInfoMap().entrySet()) {
            var action = entry.getValue();
            if (action == null || !name.equals(action.getWeaponName())) continue;
            if (row != null || action.getWeaponCategory() != category || (action.getWeaponIdentifier() & 2) != 0
                    || action.getWazSequence() < 0) {
                throw new IllegalArgumentException(mek.getFileName() + " · Duplicate, hidden or incompatible AI action " + name);
            }
            row = entry.getKey();
        }
        if (row == null) throw new IllegalArgumentException(mek.getFileName() + " · Missing AI action " + name);
        return attackByRow(row, min, max, chance, path);
    }

    private CCpuEventAttack attackByRow(int row, int min, int max, int chance, int path) {
        var event = new CCpuEventAttack();
        common(event, ATTACK, min, max, chance);
        // 660D70 分别检测接近路线和弹道。追击、对空、反击和 FC 可同时包含两种攻击。
        // 显式指定的派生射击（如シールドショット）仍按弹道检查，即使沿用了近战模板。
        if (path == BY_ACTION) {
            int type = mek.getMekWeaponInfoMap().get(row).getWeaponType();
            path = type == 1 || type == 2 ? SHOT_PATH : CLOSE_PATH;
        }
        event.setShort2((short) path);
        event.setInt27(ACTION_ENDED);
        event.setMekWeaponInfoMapNo(row);
        height(event, -55, 85);
        return event;
    }

    // DX 6614B0 先比较 +40/+44 的相对高度，后比较 +48/+52 的角差，旧 DTO 的这两组名称相反。
    static void height(CCpuEvent event, int min, int max) {
        event.setActivationAngleRangeMin(min);
        event.setActivationAngleRangeMax(max);
    }

    /** 已按原盘 CPU 设定概率的事件，不再叠加普通关或高压关的倍率。 */
    List<CCpuEvent> nativeRates() {
        return List.copyOf(events);
    }

    /** The PS2 binding is explicit so same-name equipment cannot select a different row. */
    CCpuEventAttack boundAttack(int slot, String expected, int min, int max, int chance) {
        var weapon = mek.getMekWeaponInfoMap().get(slot);
        if (weapon == null || !expected.equals(weapon.getWeaponName()) || weapon.getWazSequence() < 0
                || (weapon.getWeaponIdentifier() & 2) != 0 || expected.startsWith("SCRIPT:")
                || (weapon.getWeaponCategory() != REGULAR && weapon.getWeaponCategory() != FC)) {
            throw new IllegalArgumentException(mek.getFileName() + " · Invalid BFE weapon " + slot + " " + expected);
        }
        var result = attackByRow(slot, min, max, chance, BY_ACTION);
        if (weapon.getWeaponCategory() == FC) result.setInt25(CAN_FINISH);
        return result;
    }

    private void common(CCpuEvent e, int type, int min, int max, int chance) {
        // DX 的 CCpuEvent_Read 在事件标识后还会读一次类型。BHE 的概率前多一项，不能照搬其行布局。
        var attachment = new BsdxInfoCollection();
        attachment.setInt1(20);
        attachment.getTypeList().add(1);
        attachment.getIntList3().addAll(List.of(1, 0));
        attachment.setInt2(0);
        e.getBsdxInfoCollectionList().add(attachment);
        e.setType((short) type);
        e.setShort1((short) type);
        // 660120 取最小优先级，等优先级从通过检测的动作中随机抽取。6614B0 按万分比判定。
        e.setInt1(8);
        e.setInt2(0);
        e.setActivationProbability(chance);
        e.setActivationProbabilityWhenCounter(0);
        e.setInt5(100);
        e.setActivationRangeMin(min);
        e.setActivationRangeMax(max);
        height(e, ANY, ANY);
        e.setActivationAltitudeMin(ANY);
        e.setActivationAltitudeMax(ANY);
        e.setActivationDurabilityMinPercentage(ANY);
        e.setActivationDurabilityMaxPercentage(ANY);
        e.setInt14(ANY);
        e.setInt15(ANY);
        e.setActivationHeatMin(ANY);
        e.setActivationHeatMax(ANY);
        e.setInt18(ANY);
        e.setInt19(ANY);
        e.setInt20(ANY);
        e.setInt21(ANY);
        e.setInt22(ANY);
        e.setInt23(ANY);
        e.setInt24(ANY);
        e.setInt25(READY);
        e.setInt26(TARGET);
        e.setShort2((short) 0);
        e.setInt28(0);
        e.setShort3((short) 0);
        e.setShort4((short) 0);
        events.add(e);
    }
}
