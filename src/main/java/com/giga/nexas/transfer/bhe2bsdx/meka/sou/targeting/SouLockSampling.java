package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Native WAZ operations shared by Sou's lock samplers and their calling weapons. */
final class SouLockSampling {
    private SouLockSampling() { }

    static CEventEffect emitSampler(int group, int skill) {
        CEventEffect effect = new CEventEffect(19);
        effect.setStartFrame(0); effect.setEndFrame(0); effect.setSlotNum(48);
        effect.setInt1(1); effect.setInt2(0); effect.setInt3(0); effect.setInt4(0);
        effect.setInt5(-1); effect.setInt6(-1); effect.setInt7(-1);
        effect.setInt8(0); effect.setInt9(1); effect.setInt10(0); effect.setInt11(0);
        CEventWazaSelect ref = new CEventWazaSelect(4);
        ref.setStartFrame(0); ref.setEndFrame(0); ref.setWazFileNo(group); ref.setWazSequenceNo(skill);
        effectUnit(effect, 3, ref);
        CEventValRandom one = new CEventValRandom(2);
        one.setStartFrame(0); one.setEndFrame(0); one.setInt1(0); one.setInt2(1);
        one.setInt3(0); one.setInt4(0); one.setInt5(1); one.setInt6(0);
        effectUnit(effect, 4, one);
        CEventValRandom interval = new CEventValRandom(2);
        interval.setStartFrame(0); interval.setEndFrame(0); interval.setInt1(0); interval.setInt2(0);
        interval.setInt3(0); interval.setInt4(0); interval.setInt5(0); interval.setInt6(0);
        effectUnit(effect, 6, interval);
        return effect;
    }

    static void effectUnit(CEventEffect effect, int number, SkillInfoObject data) {
        CEventEffect.CEventEffectUnit unit = new CEventEffect.CEventEffectUnit();
        unit.setUnitSlotNum(number); unit.setCeventEffectUnitQuantity(number); unit.setBuffer(1); unit.setData(data);
        effect.getCeventEffectUnitList().add(unit);
    }
    static void appendPhase(Waz.Skill skill, Waz.Skill.SkillPhase phase) {
        Waz.Skill.SkillSuffix suffix = new Waz.Skill.SkillSuffix();
        suffix.setInt1(skill.getPhasesInfo().size()); suffix.setInt2(0);
        skill.getPhasesInfo().add(phase); skill.getSkillSuffixList().add(suffix);
        skill.setPhaseQuantity(skill.getPhasesInfo().size());
    }
    static SkillUnit unit(Waz.Skill.SkillPhase phase, int number) {
        for (SkillUnit unit : phase.getSkillUnitCollection()) if (Integer.valueOf(number).equals(unit.getUnitQuantity())) return unit;
        SkillUnit unit = new SkillUnit(number, "Sou lock sampling");
        phase.getSkillUnitCollection().add(unit);
        phase.getSkillUnitCollection().sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        return unit;
    }
    static void scalar(Waz.Skill.SkillPhase phase, int operation, int amount) {
        CEventVal value = new CEventVal(0);
        value.setSlotNum(35); value.setStartFrame(0); value.setEndFrame(0);
        value.setInt1(0); value.setInt2(amount); value.setInt3(operation); value.setInt4(amount);
        unit(phase, 35).setSkillInfoObjectList(new ArrayList<>(List.of(value)));
    }
    static List<SkillInfoObject> lifecycle(Waz.Skill.SkillPhase phase, int end) {
        var changes = unit(phase, 71).getSkillInfoObjectList();
        changes.add(change(0, end, -1, objectNull(2, false)));
        changes.add(change(0, end, -1, term(List.of(2, 8, 9), List.of(), List.of(0, 0), List.of(), 0)));
        return changes;
    }
    static CEventChange change(int start, int end, int entry, BsdxInfoCollection... conditions) {
        CEventChange change = new CEventChange(34);
        change.setSlotNum(71); change.setStartFrame(start); change.setEndFrame(end);
        change.setFlag(conditions.length); change.setInt1(0);
        change.setBsdxInfoCollectionList1(new ArrayList<>(List.of(conditions)));
        change.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(entry))));
        return change;
    }
    static BsdxInfoCollection destination(int entry) {
        BsdxInfoCollection route = term(entry < 0 ? List.of(0, 2) : List.of(0, 1),
                entry < 0 ? List.of() : List.of(entry), List.of(), List.of(), 0);
        route.setInt1(16);
        return route;
    }
    static BsdxInfoCollection unconditional() { return term(List.of(0), List.of(), List.of(), List.of(), 0); }
    static BsdxInfoCollection clock(int frame, int comparison) {
        return term(List.of(2, 0, 1, comparison), List.of(frame), List.of(2, 0), List.of(), 0);
    }
    static BsdxInfoCollection scalarCondition(int object, int comparison, int amount) {
        return term(List.of(2, 0, 0, comparison), List.of(amount), List.of(object, 0), List.of(), 0);
    }
    static BsdxInfoCollection objectNull(int object, boolean invert) {
        return term(List.of(2, 1, 0), List.of(), List.of(object, 0), List.of(), invert ? 1 : 0);
    }
    static BsdxInfoCollection term(List<Integer> types, List<Integer> params, List<Integer> first, List<Integer> second, int invert) {
        BsdxInfoCollection term = new BsdxInfoCollection();
        term.setInt1(0); term.setTypeList(new ArrayList<>(types)); term.setParamList(new ArrayList<>(params));
        term.setIntList3(new ArrayList<>(first)); term.setIntList4(new ArrayList<>(second)); term.setInt2(invert);
        return term;
    }
    static BsdxInfoCollection heightRange(int object, int low, int high) {
        return term(List.of(2, 3, 3, 6), List.of(low, high), List.of(object, 0), List.of(), 0);
    }
}
