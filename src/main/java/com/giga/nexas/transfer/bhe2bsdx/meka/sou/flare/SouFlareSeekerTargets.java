package com.giga.nexas.transfer.bhe2bsdx.meka.sou.flare;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Native DX target selection, per-target heat relay and worm graph for Sou's equipped Flare Seeker. */
final class SouFlareSeekerTargets {
    static final List<String> NAMES = List.of("SOU134_ROCK_MARK", "SOU134_NEAREST_MARK",
            "SOU134_ASSIGNED_WORM", "SOU134_LOCK_ORIGIN");
    private static final List<String> LABELS = List.of("蒼：フレアシーカー・指定照準", "蒼：フレアシーカー・追加照準",
            "蒼：フレアシーカー・誘導虫", "蒼：フレアシーカー・索敵中心");
    private static final int SELF = 0, ROCK = 1, PARENT = 2, ROOT = 3, ENEMY = 7, POS = 10, LAST = 14;
    private static final int HEAT = 1, CHARGE_FREE = 3;
    // The marker normally ends when its worm disappears. This bounds a stale monitor state.
    private static final int MONITOR_END = 1500;
    private static final int ORIGIN_END = 12;

    record Limits(int budget, int radius) { }
    record Indices(int fixed, int nearest, int worm, int origin) { }

    private SouFlareSeekerTargets() { }

    static Limits limits(com.giga.nexas.dto.bhe.waz.Waz.Skill original) {
        var counter = original.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam.class::isInstance)
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam.class::cast)
                .flatMap(e -> e.getUnitList().stream()).filter(u -> u.getUnitSlotNum() == 0 && u.getData() != null)
                .map(u -> (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal) u.getData())
                .findFirst().orElseThrow();
        var area = original.getPhasesInfo().get(2).getSkillUnitCollection().stream()
                .flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd.class::isInstance)
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd.class::cast)
                .filter(e -> e.getInt1() == 0).findFirst().orElseThrow();
        if (counter.getInt4() < 1 || area.getInt4() < 0)
            throw new IllegalStateException("Flare Seeker has invalid source lock limits");
        return new Limits(counter.getInt4(), area.getInt4());
    }

    /** The caller owns carrier. Public worm, effects and impact data remain independent. */
    static List<Waz.Skill> install(Waz.Skill carrier, Waz.Skill publicWorm, int group, Indices ids, Limits limits) {
        var effects = slot(carrier.getPhasesInfo().get(2), 48).getSkillInfoObjectList();
        var shot = copy((CEventEffect) effects.get(1), CEventEffect.class);
        ((CEventWazaSelect) inner(shot, 3)).setWazSequenceNo(ids.worm());
        // The marker is at the victim. The original projectile is still born at its launch origin.
        ((CEventTerm) inner(shot, 7)).getBsdxInfoCollectionList().get(0).setIntList3(list(PARENT, 0));
        var scatter = (CEventEffect) slot(carrier.getPhasesInfo().get(3), 48).getSkillInfoObjectList().get(0);
        var originShot = emit(group, ids.origin(), 0, 0, -1);
        effectUnit(originShot, 22, angle(0, 0));
        effectUnit(originShot, 28, angle(90, 0));
        effects.set(1, originShot);
        var exits = slot(carrier.getPhasesInfo().get(2), 71).getSkillInfoObjectList();
        var finish = (CEventChange) exits.get(0);
        exits.set(1, change(finish.getStartFrame(), finish.getEndFrame(), 4, false, always()));

        int sectors = Math.min(360, limits.budget() - 1);
        var heat = targetGauge(publicWorm, 1, HEAT);
        var charge = targetGauge(publicWorm, 3, CHARGE_FREE);
        return List.of(marker(false, shot, scatter, limits.radius(), sectors, heat, charge),
                marker(true, shot, scatter, limits.radius(), sectors, heat, charge), assignedWorm(publicWorm),
                origin(group, ids, limits.radius(), sectors, scatter));
    }

    private static int targetGauge(Waz.Skill worm, int phase, int gauge) {
        return slot(worm.getPhasesInfo().get(phase), 71).getSkillInfoObjectList().stream()
                .map(CEventChange.class::cast).flatMap(e -> e.getBsdxInfoCollectionList1().stream())
                .filter(t -> t.getTypeList().size() == 4 && t.getTypeList().subList(0, 3).equals(List.of(2, 5, gauge))
                        && t.getIntList3().equals(List.of(ROCK, 0)))
                .findFirst().orElseThrow().getParamList().get(0);
    }

    private static Waz.Skill origin(int group, Indices ids, int radius, int sectors, CEventEffect scatter) {
        var origin = skill(3);
        // Original flags 0 try the saved ROCK first. A failed initial registration ends the search.
        var first = append(origin);
        stabilizeOrigin(first, ORIGIN_END);
        add(first, 48, markerShot(group, ids.fixed(), 0, 0, -1));
        add(first, 71, change(0, ORIGIN_END, -1, false, absent(ROOT)));
        add(first, 71, change(ORIGIN_END, ORIGIN_END, 2, true, absent(LAST), counter(LAST, 4, 0)));
        add(first, 71, change(ORIGIN_END, ORIGIN_END, 1, false, always()));

        int end = sectors + ORIGIN_END;
        var search = append(origin);
        stabilizeOrigin(search, end);
        for (int role = 0; role < sectors; role++) {
            int from = 360 * role / sectors;
            int to = 360 * (role + 1) / sectors - 1;
            add(search, 48, markerShot(group, ids.nearest(), (from + to) / 2, (int) (radius * 2L / 3), role));
        }
        finishOrigin(search, end);

        var fallback = append(origin);
        stabilizeOrigin(fallback, end);
        // The rejected primary already emits one. Spend every remaining original P3 ticket exactly once.
        for (int frame = 0; frame < sectors; frame++) add(fallback, 48, scatterAt(scatter, frame, SELF));
        finishOrigin(fallback, end);
        return origin;
    }

    private static void stabilizeOrigin(Waz.Skill.SkillPhase phase, int end) {
        add(phase, 8, angle(0, end));
        add(phase, 10, value(3, -1, end));
        add(phase, 15, angle(90, end));
        add(phase, 17, value(3, -1, end));
        holdPosition(phase, end);
    }

    private static void finishOrigin(Waz.Skill.SkillPhase phase, int end) {
        add(phase, 71, change(0, end, -1, false, absent(ROOT)));
        add(phase, 71, change(end, end, -1, false, always()));
    }

    private static CEventEffect scatterAt(CEventEffect prototype, int frame, int origin) {
        var shot = copy(prototype, CEventEffect.class);
        shot.setStartFrame(frame);
        shot.setEndFrame(frame);
        ((CEventTerm) inner(shot, 7)).getBsdxInfoCollectionList().get(0).setIntList3(list(origin, 0));
        return shot;
    }

    private static Waz.Skill marker(boolean alternate, CEventEffect shot, CEventEffect scatter, int radius, int sectors, int heat, int charge) {
        var marker = skill(alternate ? 1 : 0);
        var placement = append(marker);
        holdPosition(placement, 1);
        // The native selector must read ENEMY after the child's offset from the carrier has taken effect.
        add(placement, 71, change(1, 1, 7, false, always()));
        var selection = append(marker);
        followTarget(selection, 1);
        add(selection, 71, change(1, 1, -1, true, absent(ROOT), absent(PARENT)));
        add(selection, 71, change(1, 1, 8, false, absent(POS)));
        add(selection, 71, change(1, 1, 10, false,
                term(0, List.of(2, 3, 6, 2), List.of(radius), PARENT, alternate ? SELF : ROCK)));
        // An unconditional fallback on the conditional frame displaced valid admissions in live play.
        add(selection, 71, change(2, 2, 8, false, always()));

        var launch = append(marker);
        followTarget(launch, 1);
        add(launch, 48, copy(shot, CEventEffect.class));
        // A 0f change can skip the only Effect update. Give the 0f launch its own frame.
        add(launch, 71, change(1, 1, 3, false, always()));
        for (int state = 0; state < 4; state++) {
            var monitor = append(marker);
            followTarget(monitor, MONITOR_END);
            add(monitor, 35, scalar(state));
            add(monitor, 71, change(0, MONITOR_END, -1, true, absent(ROOT), absent(POS), absent(LAST)));
            for (int next = 0; next < 4; next++) {
                if (next != state) add(monitor, 71, change(0, MONITOR_END, 3 + next, false,
                        term(0, List.of(2, 5, HEAT, (next & 2) == 0 ? 4 : 3), List.of(heat), POS, -1),
                        term(0, List.of(2, 5, CHARGE_FREE, (next & 1) == 0 ? 5 : 2), List.of(charge), POS, -1)));
            }
            add(monitor, 71, change(MONITOR_END, MONITOR_END, -1, false, always()));
        }
        var acquisition = append(marker);
        add(acquisition, 11, position(alternate ? ENEMY : ROCK, 0));
        holdPosition(acquisition, 0);
        add(acquisition, 71, change(1, 1, 1, false, always()));

        var unassigned = append(marker);
        add(unassigned, 71, change(0, sectors + ORIGIN_END, -1, true, absent(ROOT), absent(PARENT)));
        if (alternate) {
            for (int role = 0; role < sectors; role++)
                add(unassigned, 71, change(role + 1, role + 1, 9, false, counter(SELF, 0, role)));
        } else {
            add(unassigned, 35, scalar(-1));
            add(unassigned, 71, change(1, 1, 9, false, always()));
        }
        var disperse = append(marker);
        add(disperse, 48, scatterAt(scatter, 0, PARENT));
        add(disperse, 71, change(1, 1, -1, false, always()));

        var height = append(marker);
        followTarget(height, 1);
        int targetEntry = alternate ? 11 : 2;
        add(height, 71, change(1, 1, 8, false, absent(POS)));
        add(height, 71, change(1, 1, targetEntry, false, heightRange(SELF, 0, radius), heightRange(PARENT, 0, radius)));
        add(height, 71, change(1, 1, targetEntry, false, heightRange(SELF, 0, 0), heightRange(PARENT, -radius, radius)));
        add(height, 71, change(1, 1, targetEntry, false, heightRange(PARENT, 0, 0), heightRange(SELF, -radius, radius)));
        add(height, 71, change(1, 1, targetEntry, false, withinHeight(radius)));
        add(height, 71, change(2, 2, 8, false, always()));
        if (alternate) {
            var bearing = append(marker);
            followTarget(bearing, 1);
            var rockPresent = absent(ROCK);
            rockPresent.setInt2(1);
            add(bearing, 71, change(1, 1, 8, false, rockPresent,
                    term(0, List.of(2, 3, 6, 2), List.of(0), POS, ROCK)));
            for (int role = 0; role < sectors; role++) {
                int from = 360 * role / sectors;
                int to = 360 * (role + 1) / sectors - 1;
                // VIEW and VIEW2 are unsigned angles from two perpendicular axes.
                if (from <= 180) sector(bearing, role, from, Math.min(180, to), 2);
                if (to > 180) sector(bearing, role, 360 - to, 360 - Math.max(181, from), 5);
            }
            add(bearing, 71, change(2, 2, 8, false, always()));
        }
        return marker;
    }

    private static void sector(Waz.Skill.SkillPhase phase, int role, int from, int to, int sideComparison) {
        add(phase, 71, change(1, 1, 2, false, counter(SELF, 0, role),
                term(0, List.of(2, 3, 8, 6), List.of(from, to), PARENT, POS),
                term(0, List.of(2, 3, 9, sideComparison), List.of(90), PARENT, POS)));
    }

    private static BsdxInfoCollection heightRange(int who, int min, int max) {
        return term(0, List.of(2, 3, 3, 6), List.of(min, max), who, -1);
    }

    private static BsdxInfoCollection withinHeight(int radius) {
        // Both comparison actors have zero body height. The marker was grounded before binding to the target base.
        return term(0, List.of(2, 3, 4, 6), List.of(-radius, radius), SELF, PARENT);
    }

    private static CEventEffect markerShot(int group, int target, int direction, int distance, int role) {
        var shot = emit(group, target, direction, distance, role);
        // The native ground launch offset is also used by original effects. Otherwise attached POS retains the launch Z.
        effectUnit(shot, 11, value(3, -9999, 0));
        return shot;
    }

    private static Waz.Skill assignedWorm(Waz.Skill original) {
        var worm = copy(original, Waz.Skill.class);
        worm.setSkillNameEnglish(NAMES.get(2));
        worm.setSkillNameJapanese(LABELS.get(2));
        for (int index : List.of(1, 3, 4, 5)) {
            var phase = worm.getPhasesInfo().get(index);
            for (var object : slot(phase, 15).getSkillInfoObjectList())
                ((CEventTerm) object).getBsdxInfoCollectionList().get(0).setIntList4(list(PARENT, 0));
            for (var object : slot(phase, 20).getSkillInfoObjectList()) ((CEventHeight) object).setInt1(1);
            var changes = slot(phase, 71);
            for (var object : changes.getSkillInfoObjectList()) {
                var route = (CEventChange) object;
                var terms = new ArrayList<BsdxInfoCollection>();
                for (var old : route.getBsdxInfoCollectionList1()) {
                    if (!old.getIntList3().equals(List.of(ROCK, 0))) {
                        terms.add(old);
                    } else if (old.getTypeList().equals(List.of(2, 1, 0))) {
                        terms.add(absent(PARENT));
                    } else if (old.getTypeList().equals(List.of(2, 5, HEAT, 3))) {
                        terms.add(counter(PARENT, 3, 2));
                    } else if (old.getTypeList().equals(List.of(2, 5, CHARGE_FREE, 2)) && route.getInt1() == 1) {
                        terms.add(counter(PARENT, 0, 1));
                        terms.add(counter(PARENT, 0, 3));
                    } else {
                        throw new IllegalStateException("Unsupported Flare Seeker target condition " + old.getTypeList());
                    }
                }
                route.setBsdxInfoCollectionList1(terms);
                route.setFlag(terms.size());
            }
            if (index == 1) {
                // Spawn channel one has already selected P1. The source Lv3 worm's absent channel four starts at zero.
                add(phase, 35, scalar(0));
            } else {
                int last = changes.getSkillInfoObjectList().stream().mapToInt(SkillInfoObject::getEndFrame).max().orElseThrow();
                changes.getSkillInfoUnknownList().clear();
                add(phase, 71, change(last, last, 6, false, always()));
            }
        }
        return worm;
    }
    /** Repair the same-frame fallback used by the earlier assigned-target graph without moving any skill. */
    static Waz.Skill restoreDecisionWindow(Waz.Skill original, boolean alternate) {
        Waz.Skill repaired = null;
        for (int phase : alternate ? List.of(1, 10, 11) : List.of(1, 10)) {
            var entries = slot(original.getPhasesInfo().get(phase), 71).getSkillInfoObjectList();
            var fallback = (CEventChange) entries.get(entries.size() - 1);
            if (fallback.getStartFrame() != 1 || fallback.getEndFrame() != 1
                    || !fallback.getBsdxInfoCollectionList2().get(0).getParamList().equals(List.of(8))
                    || !fallback.getBsdxInfoCollectionList1().get(0).getTypeList().equals(List.of(0))) continue;
            if (repaired == null) repaired = copy(original, Waz.Skill.class);
            var events = slot(repaired.getPhasesInfo().get(phase), 71).getSkillInfoObjectList();
            var updated = events.get(events.size() - 1);
            updated.setStartFrame(2);
            updated.setEndFrame(2);
        }
        return repaired == null ? original : repaired;
    }

    private static Waz.Skill skill(int role) {
        var result = new Waz.Skill();
        result.setSkillNameEnglish(NAMES.get(role));
        result.setSkillNameJapanese(LABELS.get(role));
        return result;
    }

    private static Waz.Skill.SkillPhase append(Waz.Skill skill) {
        var phase = new Waz.Skill.SkillPhase();
        var suffix = new Waz.Skill.SkillSuffix();
        suffix.setInt1(skill.getPhasesInfo().size());
        suffix.setInt2(0);
        skill.getSkillSuffixList().add(suffix);
        skill.getPhasesInfo().add(phase);
        skill.setPhaseQuantity(skill.getPhasesInfo().size());
        return phase;
    }

    private static SkillUnit slot(Waz.Skill.SkillPhase phase, int id) {
        for (var existing : phase.getSkillUnitCollection()) if (existing.getUnitQuantity() == id) return existing;
        var unit = new SkillUnit(id, "Flare Seeker");
        phase.getSkillUnitCollection().add(unit);
        phase.getSkillUnitCollection().sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        return unit;
    }

    private static void add(Waz.Skill.SkillPhase phase, int id, SkillInfoObject event) {
        event.setSlotNum(id);
        slot(phase, id).getSkillInfoObjectList().add(event);
    }

    private static void holdPosition(Waz.Skill.SkillPhase phase, int end) {
        add(phase, 18, value(3, 0, end));
        add(phase, 19, value(3, 0, end));
        add(phase, 21, value(2, 0, end));
    }

    private static void followTarget(Waz.Skill.SkillPhase phase, int end) {
        add(phase, 11, position(-1, end));
        holdPosition(phase, end);
    }

    private static CEventTerm position(int selector, int end) {
        var event = new CEventTerm(5);
        event.setStartFrame(0);
        event.setEndFrame(end);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(
                term(20, List.of(selector < 0 ? 0 : 1), List.of(), selector, -1))));
        return event;
    }

    private static CEventTerm angle(int degrees, int end) {
        var event = new CEventTerm(9);
        event.setStartFrame(0);
        event.setEndFrame(end);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(
                term(18, List.of(4), List.of(degrees), -1, -1))));
        return event;
    }

    private static CEventValRandom value(int type, int amount, int end) {
        var event = new CEventValRandom(type);
        event.setStartFrame(0);
        event.setEndFrame(end);
        event.setInt1(0);
        event.setInt2(amount);
        event.setInt3(0);
        event.setInt4(0);
        event.setInt5(amount);
        event.setInt6(0);
        return event;
    }

    private static CEventVal scalar(int state) {
        var event = new CEventVal(0);
        event.setStartFrame(0);
        event.setEndFrame(0);
        event.setInt1(0);
        event.setInt2(state);
        event.setInt3(0);
        event.setInt4(state);
        return event;
    }

    private static BsdxInfoCollection absent(int object) {
        return term(0, List.of(2, 1, 0), List.of(), object, -1);
    }

    private static BsdxInfoCollection counter(int object, int comparison, int value) {
        return term(0, List.of(2, 0, 0, comparison), List.of(value), object, -1);
    }

    private static BsdxInfoCollection always() {
        return term(0, List.of(0), List.of(), -1, -1);
    }

    private static BsdxInfoCollection term(int root, List<Integer> path, List<Integer> params, int first, int second) {
        var term = new BsdxInfoCollection();
        term.setInt1(root);
        term.setTypeList(new ArrayList<>(path));
        term.setParamList(new ArrayList<>(params));
        term.setIntList3(first < 0 ? new ArrayList<>() : list(first, 0));
        term.setIntList4(second < 0 ? new ArrayList<>() : list(second, 0));
        term.setInt2(0);
        return term;
    }

    private static ArrayList<Integer> list(int first, int second) {
        return new ArrayList<>(List.of(first, second));
    }

    private static CEventChange change(int start, int end, int target, boolean or, BsdxInfoCollection... terms) {
        var route = new CEventChange(34);
        route.setStartFrame(start);
        route.setEndFrame(end);
        route.setSlotNum(71);
        route.setFlag(terms.length);
        route.setInt1(or ? 1 : 0);
        route.setBsdxInfoCollectionList1(new ArrayList<>(List.of(terms)));
        var destination = target < 0 ? term(16, List.of(0, 2), List.of(), -1, -1)
                : term(16, List.of(0, 1), List.of(target), -1, -1);
        route.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination)));
        return route;
    }

    private static CEventEffect emit(int group, int target, int direction, int distance, int role) {
        var effect = new CEventEffect(19);
        effect.setStartFrame(0);
        effect.setEndFrame(0);
        effect.setSlotNum(48);
        effect.setInt1(1);
        effect.setInt2(0);
        effect.setInt3(0);
        effect.setInt4(0);
        effect.setInt5(-1);
        effect.setInt6(-1);
        effect.setInt7(-1);
        effect.setInt8(0);
        effect.setInt9(1);
        effect.setInt10(0);
        effect.setInt11(0);
        var ref = new CEventWazaSelect(4);
        ref.setStartFrame(0);
        ref.setEndFrame(0);
        ref.setWazFileNo(group);
        ref.setWazSequenceNo(target);
        effectUnit(effect, 3, ref);
        effectUnit(effect, 4, value(2, 1, 0));
        effectUnit(effect, 6, value(2, 0, 0));
        effectUnit(effect, 7, position(SELF, 0));
        effectUnit(effect, 8, angle(direction, 0));
        effectUnit(effect, 9, value(3, 0, 0));
        effectUnit(effect, 10, value(3, distance, 0));
        if (role >= 0) effectUnit(effect, 36, scalar(role));
        return effect;
    }

    private static void effectUnit(CEventEffect effect, int id, SkillInfoObject data) {
        var unit = new CEventEffect.CEventEffectUnit();
        unit.setUnitSlotNum(id);
        unit.setCeventEffectUnitQuantity(id);
        unit.setBuffer(1);
        unit.setData(data);
        effect.getCeventEffectUnitList().add(unit);
    }

    private static SkillInfoObject inner(CEventEffect effect, int id) {
        return effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == id)
                .findFirst().orElseThrow().getData();
    }

    private static <T> T copy(T value, Class<T> type) {
        return SouFlareSeekerSingleTargetFixer.copy(value, type);
    }
}
