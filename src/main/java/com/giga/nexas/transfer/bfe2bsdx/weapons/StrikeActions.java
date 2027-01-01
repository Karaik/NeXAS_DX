package com.giga.nexas.transfer.bfe2bsdx.weapons;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz.Skill;
import com.giga.nexas.dto.bsdx.waz.Waz.Skill.SkillPhase;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 工作对象是独立的 WAZ 副本，使用 DX 原生护甲、命中、判定缩放和阶段切换事件。 */
final class StrikeActions {
    // 与 true_strikes.asm 配对。仅这三个装甲攻击力标记走专用的受击分支。
    static final int BREAK = -0x4e58;
    static final int GATHER = -0x4e59;
    static final int TIMED_GATHER = -0x4e5a;

    private StrikeActions() {}

    static void kick(Skill skill) {
        require(skill.getPhasesInfo().size() == 4, "Expected four Kaiser phases");
        for (var phase : skill.getPhasesInfo()) {
            require(events(phase, 36).isEmpty(), "Unexpected Kaiser armor");
            // 610300 在交给 61B460 前乘 100。每个阶段写同一个目标值，切段不会累加。
            events(phase, 36).add(value(36, 0, 2));
        }
        var attack = hit(skill.getPhasesInfo().get(1));
        require(attack.getInt11() == 100, "Unexpected Kaiser armor damage");
        attack.setInt11(BREAK);
    }

    static void shoulder(Skill skill) {
        var phases = skill.getPhasesInfo();
        require(phases.size() == 3 && skill.getSkillSuffixList().size() == 3, "Unexpected shoulder phases");
        var preparation = phases.get(0);
        var armor = events(preparation, 36);
        require(armor.size() == 2 && ((CEventVal) armor.get(0)).getInt4() == 16
                && ((CEventVal) armor.get(1)).getInt4() == 0, "Unexpected shoulder guard");
        // 在改成全程护甲之前取原作开启、关闭帧。甲三级依次为 17～34、13～30、11～28，
        // 蒼为 11～28。蒼的 FEI 已重写切段条件，但两条原始护甲事件仍在。
        int first = armor.get(0).getStartFrame();
        int release = armor.get(1).getStartFrame();
        require(List.of(11, 13, 17).contains(first) && release == first + 18, "Unexpected counter window");
        for (var phase : phases) {
            var protection = events(phase, 36);
            protection.clear();
            protection.add(value(36, 0, 16));
        }

        // P1→P2 沿用前摇受击的两倍效果。P3 无受击自动出招。P4→P5 只在原判定窗受击时进入。
        // 三路都从原动作复制后再写补正，避免三倍叠乘已有的两倍。两段反击共用原来的停顿时长。
        var windupHit = phases.get(2);
        var normal = TrueStrikes.copy(windupHit, SkillPhase.class);
        hit(normal).setInt11(BREAK);
        appendPhase(skill, normal);
        appendPhase(skill, TrueStrikes.copy(phases.get(1), SkillPhase.class));
        var timedHit = TrueStrikes.copy(windupHit, SkillPhase.class);
        appendPhase(skill, timedHit);
        counter(windupHit, GATHER, 2);
        counter(timedHit, TIMED_GATHER, 3);

        var routes = events(preparation, 71);
        routes.clear();
        routes.add(route(0, first - 1, 1, true));
        routes.add(route(first, release - 1, 4, true));
        routes.add(route(release, release, 3, false));
    }

    private static void appendPhase(Skill skill, SkillPhase phase) {
        var suffix = new Skill.SkillSuffix();
        suffix.setInt1(skill.getPhasesInfo().size());
        suffix.setInt2(0);
        skill.getSkillSuffixList().add(suffix);
        skill.getPhasesInfo().add(phase);
        skill.setPhaseQuantity(skill.getPhasesInfo().size());
    }

    private static void counter(SkillPhase powered, int tag, int multiplier) {
        var strike = hit(powered);
        require(strike.getInt11() == 300 && strike.getStartComboCorrection() < 0
                && strike.getMidComboCorrection() < 0, "Unexpected shoulder correction");
        strike.setInt11(tag);
        strike.setStartComboCorrection(strike.getStartComboCorrection() * multiplier);
        strike.setMidComboCorrection(strike.getMidComboCorrection() * multiplier);
        // 体积由 true_sphere 在原有命中窗内按 XYZ 判断，绝不改变本体大小或受击框。
        require(events(powered, 43).isEmpty(), "Unexpected shoulder attack scale");
        // 61CD20 将 int3/4 写入受击硬直（+18EC），不是击退位移。
        // 保留原来起手 60 和连段中 100 的控制时间，只去掉水平速度和击飞。
        for (var nested : strike.getCeventHitUnitList()) {
            if (!(nested.getData() instanceof CEventNokezori reaction)) continue;
            require(reaction.getInt3() == 60 && reaction.getInt4() == 100, "Unexpected shoulder hitstun");
            reaction.setInt8(0);
            reaction.setInt10(0);
        }
    }

    private static CEventHit hit(SkillPhase phase) {
        var hits = events(phase, 41);
        require(hits.size() == 1 && hits.get(0) instanceof CEventHit, "Expected a single native hit event");
        return (CEventHit) hits.get(0);
    }

    private static List<SkillInfoObject> events(SkillPhase phase, int slot) {
        var tracks = phase.getSkillUnitCollection();
        for (var track : tracks) if (track.getUnitQuantity() == slot) return track.getSkillInfoObjectList();
        var result = new SkillUnit(slot, "DX true strike");
        tracks.add(result);
        tracks.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
        return result.getSkillInfoObjectList();
    }

    private static CEventVal value(int slot, int frame, int value) {
        var event = new CEventVal(0);
        event.setSlotNum(slot);
        event.setStartFrame(frame);
        event.setEndFrame(frame);
        event.setInt1(0);
        event.setInt2(0);
        event.setInt3(0);
        event.setInt4(value);
        return event;
    }

    private static CEventChange route(int first, int last, int to, boolean armoredHit) {
        var event = new CEventChange(34);
        event.setSlotNum(71);
        event.setStartFrame(first);
        event.setEndFrame(last);
        event.setFlag(1);
        event.setInt1(0);
        var condition = term(0, armoredHit ? List.of(2, 6, 6) : List.of(0));
        if (armoredHit) condition.setIntList3(new ArrayList<>(List.of(0, 0)));
        var target = term(16, List.of(0, 1));
        target.getParamList().add(to);
        event.getBsdxInfoCollectionList1().add(condition);
        event.getBsdxInfoCollectionList2().add(target);
        return event;
    }

    private static BsdxInfoCollection term(int kind, List<Integer> path) {
        var term = new BsdxInfoCollection();
        term.setInt1(kind);
        term.setTypeList(new ArrayList<>(path));
        term.setParamList(new ArrayList<>());
        term.setIntList3(new ArrayList<>());
        term.setIntList4(new ArrayList<>());
        term.setInt2(0);
        return term;
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
