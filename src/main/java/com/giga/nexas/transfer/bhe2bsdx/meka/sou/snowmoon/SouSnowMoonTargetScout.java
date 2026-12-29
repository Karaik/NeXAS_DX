package com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon.SouSnowMoonSingleTargetFixer.*;

/** Non-damaging, ordinary DX objects. The owner's LASTTAMA carries the layout and the least eligible charge. */
final class SouSnowMoonTargetScout {
    static final int ORIGINAL = 1, UPPER = 2, LOWER = 3;
    private static final int SELF = 0, ROCK = 1, PARENT = 2, ROOT = 3, ENEMY = 7, POS = 10, LAST = 14;
    private static final int RESULT_BASE = 0x534E0000;

    /** Values read from one native release, in ascending order of the caller's charge counter. */
    record Range(int radius, int inscribed, int counterFloor) { }

    private final List<Waz.Skill> host;
    private final String family;
    private final List<Range> ranges;
    private final CEventEffect prototype;
    private final int lifetime;
    private final List<Integer> owningAction;

    SouSnowMoonTargetScout(List<Waz.Skill> host, String family, List<Range> ranges, CEventEffect prototype, int lifetime, List<Integer> owningAction) {
        this.host = host;
        this.family = family;
        this.ranges = ranges;
        this.prototype = prototype;
        this.lifetime = lifetime;
        this.owningAction = List.copyOf(owningAction);
    }

    static int code(int layout, int rank, int count) {
        return RESULT_BASE + layout * (count + 1) + rank;
    }

    static BsdxInfoCollection accepts(int layout, int current, int count) {
        return term(List.of(2, 0, 0, 6), List.of(code(layout, 0, count), code(layout, current, count)), LAST, -1);
    }

    static BsdxInfoCollection missingLast() { return absent(LAST); }

    static String routerName(String family) { return "DX_SOU_SNOW_ROUTER_" + family; }

    CEventEffect install(int frame, int cutoff) {
        int scout = append(makeScout());
        int upper = append(makeStation(true, scout));
        int lower = append(makeStation(false, scout));
        return shot(append(makeRouter(upper, lower, cutoff)), frame, SELF, -1, -1, 0, 0);
    }

    private int append(Waz.Skill skill) {
        addOwnerEnd(skill, owningAction);
        int index = host.size();
        host.add(skill);
        return index;
    }

    static void addOwnerEnd(Waz.Skill skill, List<Integer> owner) {
        for (int phase = 0; phase < skill.getPhaseQuantity(); phase++) {
            var changes = slot(skill, phase, 71).getSkillInfoObjectList();
            int last = changes.stream().mapToInt(SkillInfoObject::getEndFrame).max().orElseThrow();
            var changedWeapon = term(List.of(2, 1, 13), owner, ROOT, -1);
            changedWeapon.setInt2(1);
            var end = route(0, last, -1, absent(ROOT), changedWeapon);
            end.setInt1(1);
            changes.add(0, end);
        }
    }

    static Waz.Skill ensureOwnerEnd(Waz.Skill skill, List<Integer> owner) {
        int guarded = 0;
        Waz.Skill updated = skill;
        for (int phase = 0; phase < skill.getPhaseQuantity(); phase++) {
            var entries = slot(skill, phase, 71).getSkillInfoObjectList();
            if (entries.isEmpty()) throw invalid("雪月花の無傷捕捉器に終了規則がありません");
            var first = (CEventChange) entries.get(0);
            var conditions = first.getBsdxInfoCollectionList1();
            if (conditions.size() != 2 || !conditions.get(1).getTypeList().equals(List.of(2, 1, 13))) continue;
            var missing = conditions.get(0);
            var changed = conditions.get(1);
            boolean valid = first.getInt1() == 1 && first.getFlag() == 2 && first.getStartFrame() == 0
                    && first.getBsdxInfoCollectionList2().get(0).getTypeList().equals(List.of(0, 2))
                    && missing.getTypeList().equals(List.of(2, 1, 0)) && missing.getIntList3().equals(List.of(ROOT, 0))
                    && missing.getInt2() == 0 && changed.getInt2() == 1 && changed.getIntList3().equals(List.of(ROOT, 0))
                    && changed.getParamList().equals(owner);
            if (!valid) throw invalid("雪月花の捕捉器が異なる所有者を参照しています");
            int latestEnd = entries.stream().mapToInt(SkillInfoObject::getEndFrame).max().orElseThrow();
            if (first.getEndFrame() < latestEnd) {
                if (updated == skill) updated = copy(skill, Waz.Skill.class);
                slot(updated, phase, 71).getSkillInfoObjectList().get(0).setEndFrame(latestEnd);
            }
            guarded++;
        }
        if (guarded != 0 && guarded != skill.getPhaseQuantity()) throw invalid("雪月花の所有者終了規則が不完全です");
        if (guarded == 0) {
            updated = copy(skill, Waz.Skill.class);
            addOwnerEnd(updated, owner);
        }
        return updated;
    }
    private Waz.Skill newSkill(String role, int phases) {
        var skill = new Waz.Skill();
        skill.setSkillNameEnglish("DX_SOU_SNOW_" + role + "_" + family);
        skill.setSkillNameJapanese("雪月花・" + family + "・" + role);
        for (int p = 0; p < phases; p++) {
            // Empty unit collections are valid WAZ phases. replace() adds only the slots that are actually used.
            skill.getPhasesInfo().add(new Waz.Skill.SkillPhase());
            skill.getSkillSuffixList().add(suffix(p));
        }
        skill.setPhaseQuantity(phases);
        return skill;
    }

    private static BsdxInfoCollection term(List<Integer> types, List<Integer> params, int a, int b) {
        var result = predicate(types, params, a < 0 ? List.of() : List.of(a, 0));
        if (b >= 0) result.setIntList4(new ArrayList<>(List.of(b, 0)));
        return result;
    }

    private static BsdxInfoCollection always() { return predicate(List.of(0), List.of(), List.of()); }
    private static BsdxInfoCollection absent(int object) { return term(List.of(2, 1, 0), List.of(), object, -1); }
    private static BsdxInfoCollection present(int object) {
        var result = absent(object);
        result.setInt2(1);
        return result;
    }

    private static BsdxInfoCollection scalar(int object, int comparison, int value) {
        return term(List.of(2, 0, 0, comparison), List.of(value), object, -1);
    }

    private static BsdxInfoCollection distance(int a, int b, int comparison, int value, boolean height) {
        return term(List.of(2, 3, height ? 7 : 6, comparison), List.of(value), a, b);
    }

    private static BsdxInfoCollection side(int other, int axis, boolean front, int margin) {
        return term(List.of(2, 3, axis, front ? 2 : 3), List.of(front ? 90 - margin : 90 + margin), SELF, other);
    }

    private static CEventChange route(int start, int end, int phase, BsdxInfoCollection... conditions) {
        var result = change(start, end, Math.max(0, phase), conditions[0]);
        result.setFlag(conditions.length);
        result.setBsdxInfoCollectionList1(new ArrayList<>(List.of(conditions)));
        if (phase < 0) {
            var destination = result.getBsdxInfoCollectionList2().get(0);
            destination.setTypeList(new ArrayList<>(List.of(0, 2)));
            destination.setParamList(new ArrayList<>());
        }
        return result;
    }

    private static CEventTerm selection(int type, int group, int mode, List<Integer> params, int a, int b, int end) {
        var selected = term(List.of(mode), params, a, b);
        selected.setInt1(group);
        var event = new CEventTerm(type);
        event.setStartFrame(0);
        event.setEndFrame(end);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(selected)));
        return event;
    }

    private static CEventTerm position(int selector, int end) {
        return selection(5, 20, selector < 0 ? 0 : 1, List.of(), selector, -1, end);
    }

    private static CEventValRandom fixed(int type, int value, int end) {
        var event = new CEventValRandom(type);
        event.setStartFrame(0);
        event.setEndFrame(end);
        event.setInt1(0);
        event.setInt2(value);
        event.setInt3(0);
        event.setInt4(0);
        event.setInt5(value);
        event.setInt6(0);
        return event;
    }

    private static CEventVal resultValue(int value) {
        var event = new CEventVal(0);
        event.setStartFrame(0);
        event.setEndFrame(0);
        event.setInt1(0);
        event.setInt2(0);
        event.setInt3(0);
        event.setInt4(value);
        return event;
    }

    private void hold(Waz.Skill skill, int phase) {
        replace(skill, phase, 18, List.of(fixed(3, 0, lifetime)));
        replace(skill, phase, 19, List.of(fixed(3, 0, lifetime)));
        replace(skill, phase, 21, List.of(fixed(2, 0, lifetime)));
    }

    private void axes(Waz.Skill skill, int phase) {
        hold(skill, phase);
        replace(skill, phase, 8, List.of(selection(9, 18, 4, List.of(0), -1, -1, lifetime)));
        replace(skill, phase, 10, List.of(fixed(3, -1, lifetime)));
        replace(skill, phase, 15, List.of(selection(10, 18, 4, List.of(90), -1, -1, lifetime)));
        replace(skill, phase, 17, List.of(fixed(3, -1, lifetime)));
    }

    private static CEventEffect.CEventEffectUnit inner(int slot, SkillInfoObject event) {
        var result = new CEventEffect.CEventEffectUnit();
        result.setBuffer(1);
        result.setUnitSlotNum(slot);
        result.setCeventEffectUnitQuantity(slot);
        result.setData(event);
        return result;
    }

    private CEventEffect shot(int target, int frame, int origin, int from, int to, int angle, int offset) {
        var shot = copy(prototype, CEventEffect.class);
        shot.setStartFrame(frame);
        shot.setEndFrame(frame);
        var children = shot.getCeventEffectUnitList();
        children.removeIf(unit -> !List.of(3, 4, 6).contains(unit.getUnitSlotNum()));
        SouSnowMoonTargetCapture.reference(shot).setWazSequenceNo(target);
        children.add(inner(7, position(origin, 0)));
        children.add(inner(8, from < 0 ? selection(9, 18, 4, List.of(angle), -1, -1, 0)
 : selection(9, 18, 1, List.of(), from, to, 0)));
        children.add(inner(9, fixed(3, 0, 0)));
        children.add(inner(10, fixed(3, offset, 0)));
        children.add(inner(11, fixed(3, -9999, 0)));
        children.add(inner(36, resultValue(0)));
        return shot;
    }

    private Waz.Skill makeScout() {
        var skill = newSkill("SCOUT", 2 + ranges.size());
        hold(skill, 0);
        replace(skill, 0, 71, List.of(route(1, 1, 1, always()), route(2, 2, -1, always())));
        hold(skill, 1);
        replace(skill, 1, 11, List.of(position(ENEMY, 0)));
        var admissions = new ArrayList<CEventChange>();
        for (int i = 0; i < ranges.size(); i++) {
            int radius = ranges.get(i).inscribed();
            admissions.add(route(1, 1, 2 + i, present(POS), present(ROCK), distance(POS, ROCK, 5, 0, false),
                    distance(ROOT, POS, 2, radius, true), distance(ROOT, ROCK, 2, radius, true)));
            int phase = 2 + i;
            hold(skill, phase);
            replace(skill, phase, 11, List.of(position(-1, lifetime)));
            replace(skill, phase, 35, List.of(resultValue(i + 1)));
            replace(skill, phase, 71, List.of(route(0, lifetime, -1, absent(PARENT)), route(0, lifetime, -1, absent(POS)),
                    route(0, lifetime, -1, absent(ROCK)), route(0, lifetime, -1, distance(POS, ROCK, 0, 0, false)),
                    route(0, lifetime, -1, distance(ROOT, POS, 5, radius, true)),
                    route(0, lifetime, -1, distance(ROOT, ROCK, 5, radius, true)), route(lifetime, lifetime, -1, always())));
        }
        admissions.add(route(2, 2, -1, always()));
        replace(skill, 1, 71, admissions);
        return skill;
    }

    private Waz.Skill makeStation(boolean upper, int scout) {
        int count = ranges.size(), firstDecision = 2 * count, firstResult = firstDecision + 2;
        int other = upper ? UPPER : LOWER;
        var skill = newSkill(upper ? "UPPER_STATION" : "LOWER_STATION", firstResult + 2 * count);
        for (int rank = 0; rank < count; rank++) {
            for (int direction = 0; direction < 2; direction++) {
                int phase = 2 * rank+direction;
                axes(skill, phase);
                replace(skill, phase, 48, List.of(shot(scout, 0, ROOT, direction == 0 ? ROOT : ROCK,
                        direction == 0 ? ROCK : ROOT, 0, ranges.get(rank).radius() * 9 / 10)));
                var checks = new ArrayList<CEventChange>();
                checks.add(route(0, lifetime, -1, absent(PARENT)));
                checks.add(route(0, lifetime, -1, absent(ROCK)));
                var accepted = term(List.of(2, 0, 0, 6), List.of(1, count), LAST, -1);
                for (boolean front : List.of(false, true)) {
                    checks.add(route(5, 7, firstDecision, accepted, side(ROCK, 9, front, 3), side(LAST, 9, !front, 3)));
                }
                for (boolean horizontal : List.of(false, true)) for (boolean vertical : List.of(false, true)) {
                    checks.add(route(5, 7, firstDecision + 1, accepted, side(ROCK, 9, horizontal, 3), side(LAST, 9, horizontal, 3),
                            side(ROCK, 8, vertical, 8), side(LAST, 8, !vertical, 8)));
                }
                if (direction == 0) {
                    checks.add(route(8, 8, phase + 1, always()));
                } else {
                    // Try larger source geometries only when the owner actually reaches their charge.
                    for (int next = count - 1; next > rank; next--) {
                        checks.add(route(8, lifetime - 1, 2 * next, scalar(ROOT, 3, ranges.get(next).counterFloor())));
                    }
                    checks.add(route(lifetime, lifetime, -1, always()));
                }
                replace(skill, phase, 71, checks);
            }
        }
        for (int mode = 0; mode < 2; mode++) {
            int decision = firstDecision+mode;
            axes(skill, decision);
            var checks = new ArrayList<CEventChange>();
            for (int rank = 0; rank < count; rank++) {
                int phase = firstResult + mode * count + rank;
                checks.add(route(0, 1, phase, scalar(LAST, 0, rank + 1)));
                axes(skill, phase);
                replace(skill, phase, 35, List.of(resultValue(code(mode == 0 ? ORIGINAL : other, rank, count))));
                replace(skill, phase, 71, List.of(route(0, lifetime, -1, absent(PARENT)), route(0, lifetime, -1, absent(LAST)),
                        route(0, lifetime, -1, absent(ROCK)), route(0, lifetime, -1, scalar(LAST, 1, rank + 1)),
                        route(lifetime, lifetime, -1, always())));
            }
            checks.add(route(2, 2, -1, always()));
            replace(skill, decision, 71, checks);
        }
        return skill;
    }

    private Waz.Skill makeRouter(int upper, int lower, int cutoff) {
        int count = ranges.size();
        var skill = newSkill("ROUTER", 3 + 3 * count);
        axes(skill, 0);
        replace(skill, 0, 71, List.of(route(1, 1, 1, present(ROCK), side(ROCK, 8, false, 0)),
                route(1, 1, 2, present(ROCK), side(ROCK, 8, true, 1)), route(2, 2, -1, always())));
        for (int p = 1; p <= 2; p++) {
            axes(skill, p);
            replace(skill, p, 48, List.of(shot(p == 1 ? upper : lower, 0, ROOT, -1, -1, p == 1 ? 180 : 0, cutoff)));
            var checks = new ArrayList<CEventChange>();
            checks.add(route(0, lifetime, -1, absent(ROOT)));
            for (int layout : List.of(ORIGINAL, p == 1 ? UPPER : LOWER)) {
                for (int rank = 0; rank < count; rank++) {
                    int phase = 3 + (layout - 1) * count + rank;
                    int result = code(layout, rank, count);
                    checks.add(route(1, lifetime - 1, phase, scalar(LAST, 0, result)));
                    hold(skill, phase);
                    replace(skill, phase, 35, List.of(resultValue(result)));
                    replace(skill, phase, 71, List.of(route(0, lifetime, -1, absent(PARENT)), route(0, lifetime, -1, absent(LAST)),
                            route(0, lifetime, -1, scalar(LAST, 1, result)), route(lifetime, lifetime, -1, always())));
                }
            }
            checks.add(route(lifetime, lifetime, -1, always()));
            replace(skill, p, 71, checks);
        }
        return skill;
    }
}
