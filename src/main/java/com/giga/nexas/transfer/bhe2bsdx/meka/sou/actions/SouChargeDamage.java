package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;

import java.util.ArrayList;
import java.util.List;

/**
 * DX 648A00 将发射事件子项 37 的数值写进生成物，63FAF0 会把它加到攻击倍率。
 * BHE 的 -999 在这里是负数，导致碰撞有硬直却不扣血。只处理蒼的受影响入口。
 */
final class SouChargeDamage {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouChargeDamage() {}

    static void install(Waz waz) {
        if (waz == null) return;
        // カワラブレイク的冲击和鉄渦断的三次发射也继承了 -999。仅显示动作的达摩特效不改。
        normalize(action(waz, 140, "KAWARA03").getPhasesInfo().get(2));
        sword(action(waz, 153, "T_HANDER03"));
        var rounds = action(waz, 234, "TEKKADAN03").getPhasesInfo();
        for (int i = 1; i <= 3; i++) normalize(rounds.get(i));
    }

    private static Waz.Skill action(Waz waz, int id, String code) {
        var skill = waz.getSkillList().get(id);
        if (skill == null || !code.equals(skill.getSkillNameEnglish()))
            throw new IllegalStateException("Unexpected Sou charge action " + id);
        return skill;
    }

    private static List<SkillInfoObject> events(Waz.Skill.SkillPhase phase, int id) {
        return phase.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == id)
                .findFirst().orElseThrow().getSkillInfoObjectList();
    }

    private static CEventVal modifier(Waz.Skill.SkillPhase phase) {
        var slots = events(phase, 48).stream().map(CEventEffect.class::cast)
                .flatMap(event -> event.getCeventEffectUnitList().stream())
                .filter(row -> row.getUnitSlotNum() == 37 && row.getBuffer() == 1)
                .map(row -> (CEventVal) row.getData()).toList();
        if (slots.size() != 1 || slots.get(0).getInt1() != 0 || slots.get(0).getInt2() != 0
                || slots.get(0).getInt3() != 0) throw new IllegalStateException("Unexpected Sou projectile charge");
        return slots.get(0);
    }

    private static void normalize(Waz.Skill.SkillPhase phase) {
        var value = modifier(phase);
        if (value.getInt4() == -999) value.setInt4(0);
        else if (value.getInt4() != 0) throw new IllegalStateException("Unknown charge transfer value");
    }

    private static void sword(Waz.Skill blade) {
        var phases = blade.getPhasesInfo();
        if (phases.size() == 8) {
            if (modifier(phases.get(2)).getInt4() != 0 || modifier(phases.get(6)).getInt4() != 25
                    || modifier(phases.get(7)).getInt4() != 50 || events(phases.get(1), 71).size() != 4)
                throw new IllegalStateException("Unknown Sou sword charge tiers");
            return;
        }
        if (phases.size() != 6 || blade.getSkillSuffixList().size() != 6)
            throw new IllegalStateException("Unexpected Sou sword phases");
        var rules = events(phases.get(1), 71);
        var release = (CEventChange) rules.get(0);
        var full = (CEventChange) rules.get(1);
        if (rules.size() != 2 || release.getStartFrame() != 5 || release.getEndFrame() != 79
                || !condition(release, List.of(2, 4, 3)) || full.getStartFrame() != 80
                || full.getEndFrame() != 80 || !condition(full, List.of(0)))
            throw new IllegalStateException("Unexpected Sou sword release timing");

        // DX 用固定发射倍率。保留第 5～79 帧的松键和第 80 帧自动挥剑，
        // 按蓄力段经过的时间选用原威力、+25%、+50%。空中攻击走原第 4/5 段。
        normalize(phases.get(2));
        int middle = chargedSwing(blade, 25);
        int maximum = chargedSwing(blade, 50);
        var mediumRelease = JSON.convertValue(release, CEventChange.class);
        var lateRelease = JSON.convertValue(release, CEventChange.class);
        release.setEndFrame(19);
        mediumRelease.setStartFrame(20);
        mediumRelease.setEndFrame(49);
        lateRelease.setStartFrame(50);
        goTo(mediumRelease, middle);
        goTo(lateRelease, maximum);
        goTo(full, maximum);
        rules.add(1, mediumRelease);
        rules.add(2, lateRelease);
    }

    private static boolean condition(CEventChange rule, List<Integer> path) {
        return rule.getBsdxInfoCollectionList1().size() == 1
                && rule.getBsdxInfoCollectionList1().get(0).getTypeList().equals(path);
    }

    private static int chargedSwing(Waz.Skill blade, int bonus) {
        var phases = blade.getPhasesInfo();
        var copy = JSON.convertValue(phases.get(2), Waz.Skill.SkillPhase.class);
        modifier(copy).setInt4(bonus);
        // 原来是“下一段”。新段位于末尾，命中时仍必须跳回原版第 3 段收招。
        var onContact = (CEventChange) events(copy, 71).get(0);
        if (!condition(onContact, List.of(2, 6, 4))) throw new IllegalStateException("Missing Sou sword contact");
        goTo(onContact, 3);
        int index = phases.size();
        var suffix = new Waz.Skill.SkillSuffix();
        suffix.setInt1(index);
        suffix.setInt2(0);
        phases.add(copy);
        blade.getSkillSuffixList().add(suffix);
        blade.setPhaseQuantity(phases.size());
        return index;
    }

    private static void goTo(CEventChange event, int phase) {
        var target = event.getBsdxInfoCollectionList2().get(0);
        if (target.getInt1() != 16 || !target.getTypeList().equals(List.of(0, 0)))
            throw new IllegalStateException("Expected a native NEXT phase");
        target.setTypeList(new ArrayList<>(List.of(0, 1)));
        target.setParamList(new ArrayList<>(List.of(phase)));
    }
}
