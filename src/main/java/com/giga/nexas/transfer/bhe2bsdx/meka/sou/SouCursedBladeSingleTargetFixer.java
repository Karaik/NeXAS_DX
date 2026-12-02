package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 単一の保存ROCKを、基点高度から範囲内と証明できる条件で採集する中間候補。
 * 未証明の両側非零高度または時刻飛びは従来の単発へ戻す。多対象の履歴と再照準は未対応。
 */
final class SouCursedBladeSingleTargetFixer {
    private static final List<Signature> FAMILY = List.of(
            new Signature("呪装刀Lv1", "JUSOUTOU01"),
            new Signature("呪装刀Lv2", "JUSOUTOU02"),
            new Signature("呪装刀Lv3", "JUSOUTOU03"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouCursedBladeSingleTargetFixer() { }

    static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Waz target = context.getReboundWaz();
        int installed = 0;
        for (Signature family : FAMILY) {
            long count = target.getSkillList().stream().filter(s -> s != null && helperName(family).equals(s.getSkillNameEnglish())).count();
            if (count > 1) throw invalid("Ground sampler identity is duplicated");
            installed += (int) count;
        }
        if (installed == FAMILY.size()) {
            List<Waz.Skill> repaired = null;
            for (Signature family : FAMILY) {
                LocatedSkill located = findTarget(target, family);
                if (targetChanges(located.skill(), 2).stream().anyMatch(SouCursedBladeSingleTargetFixer::isNext)) {
                    Waz.Skill caller = copy(located.skill());
                    endRecovery(caller);
                    if (repaired == null) repaired = new ArrayList<>(target.getSkillList());
                    repaired.set(located.index(), caller);
                }
                for (int index = 0; index < target.getSkillList().size(); index++) {
                    Waz.Skill helper = target.getSkillList().get(index);
                    if (helper == null || !helperName(family).equals(helper.getSkillNameEnglish())) continue;
                    Waz.Skill upgraded = upgradeHeightPredicates(helper);
                    if (upgraded != helper) {
                        if (repaired == null) repaired = new ArrayList<>(target.getSkillList());
                        repaired.set(index, upgraded);
                    }
                }
            }
            if (repaired != null) target.setSkillList(repaired);
            return;
        }
        if (installed != 0) throw invalid("Ground sampler family is only partially installed");
        var source = sourceMain(context);
        int group = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        List<Waz.Skill> candidates = new ArrayList<>(target.getSkillList());
        for (Signature signature : FAMILY) {
            LocatedSkill located = findTarget(target, signature);
            SamplePlan plan = samplePlan(findSource(source, signature));
            Waz.Skill caller = copy(located.skill());
            installCaller(caller, plan, group, candidates.size());
            candidates.set(located.index(), caller);
            candidates.add(sampler(signature, plan));
        }
        target.setSkillList(candidates);
        context.getBaseline().getWazaGroupGrp().getWazaList().get(group).setParam(candidates.size());
        context.getGrpAppendPlan().getTargetWazSkillCountByGroupIndex().put(group, candidates.size());
    }

    private static String helperName(Signature signature) { return "DX_SOU_CURSED_GROUND_" + signature.english(); }

    private static SamplePlan samplePlan(com.giga.nexas.dto.bhe.waz.Waz.Skill source) {
        Window entry = sourceEntryWindow(source);
        var sample = source.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(s -> Integer.valueOf(67).equals(s.getUnitQuantity())).findFirst().orElseThrow();
        var loop = sample.getSkillInfoUnknownList().get(0);
        int interval = loop.getEndFrame() - loop.getStartFrame() + 1;
        if (interval <= 0) throw invalid("Sampling interval is not positive");
        List<Integer> frames = new ArrayList<>();
        for (int frame = sample.getSkillInfoObjectList().get(0).getStartFrame(); frame < entry.start(); frame += interval)
            frames.add(frame);
        var area = source.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(s -> Integer.valueOf(66).equals(s.getUnitQuantity())).findFirst().orElseThrow();
        var start = area.getSkillInfoObjectList().stream()
                .filter(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd.class::isInstance)
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd.class::cast)
                .filter(e -> Integer.valueOf(0).equals(e.getInt1())).findFirst().orElseThrow();
        var repeat = sourceMultilockChange(source, 1);
        int end = source.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(s -> Integer.valueOf(82).equals(s.getUnitQuantity())).flatMap(s -> s.getSkillInfoObjectList().stream())
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange.class::cast)
                .mapToInt(e -> e.getEndFrame()).max().orElseThrow();
        return new SamplePlan(frames, start.getInt4(), entry, new Window(repeat.getStartFrame(), repeat.getEndFrame()), end + 1);
    }

    /** Keep the original sample states and add only certified base-height comparisons. */
    private static Waz.Skill sampler(Signature signature, SamplePlan plan) {
        Waz.Skill helper = new Waz.Skill();
        helper.setSkillNameJapanese("★蒼：呪装刀・地上採集：" + signature.japanese());
        helper.setSkillNameEnglish(helperName(signature));
        int hold = plan.frames().size() * 2, unsupported = hold + 1;
        for (int i = 0; i < plan.frames().size(); i++) {
            int next = i + 1 == plan.frames().size() ? hold : (i + 1) * 2;
            int frame = plan.frames().get(i);
            Waz.Skill.SkillPhase waiting = phase();
            var events = lifecycle(waiting, plan.end());
            // A skipped parent clock is unsupported, never reconstructed with a later position sample.
            events.add(change(0, plan.end(), unsupported, clock(frame, 5)));
            events.add(change(0, plan.end(), next, clock(frame, 0), objectNull(1, false)));
            events.add(change(0, plan.end(), unsupported, clock(frame, 0), height(2, 1)));
            events.add(change(0, plan.end(), unsupported, clock(frame, 0), height(1, 1)));
            events.add(change(0, plan.end(), i * 2 + 1, clock(frame, 0),
                    term(List.of(2, 3, 6, 2), List.of(plan.radius()), List.of(2, 0), List.of(1, 0), 0)));
            events.add(change(0, plan.end(), next, clock(frame, 0)));
            if (i == 0) scalar(waiting, 0, 0);
            appendPhase(helper, waiting);
            Waz.Skill.SkillPhase accepted = phase();
            scalar(accepted, 1, 1);
            lifecycle(accepted, plan.end()).add(change(0, plan.end(), next, unconditional()));
            appendPhase(helper, accepted);
        }
        Waz.Skill.SkillPhase held = phase();
        lifecycle(held, plan.end());
        appendPhase(helper, held);
        Waz.Skill.SkillPhase fallback = phase();
        scalar(fallback, 0, -1);
        lifecycle(fallback, plan.end()).add(change(0, plan.end(), hold, unconditional()));
        appendPhase(helper, fallback);
        return upgradeHeightPredicates(helper);
    }

    /** Replace only legacy sampling predicates; all actor phases, counters and references retain their indices. */
    private static Waz.Skill upgradeHeightPredicates(Waz.Skill original) {
        Waz.Skill upgraded = null;
        for (int phase = 0; phase < original.getPhasesInfo().size(); phase++) {
            List<CEventChange> routes = targetChanges(original, phase);
            if (routes.stream().anyMatch(c -> hasCondition(c, List.of(2, 3, 3, 6)))) continue;
            CEventChange accepted = routes.stream().filter(c -> hasCondition(c, List.of(2, 3, 6, 2))).findFirst().orElse(null);
            if (accepted == null) continue; // Accepted/held/fallback phases do not perform geometric sampling.
            BsdxInfoCollection timing = accepted.getBsdxInfoCollectionList1().stream()
                    .filter(c -> c.getTypeList().equals(List.of(2, 0, 1, 0))).findFirst().orElseThrow();
            int frame = timing.getParamList().get(0);
            int radius = accepted.getBsdxInfoCollectionList1().stream().filter(c -> c.getTypeList().equals(List.of(2, 3, 6, 2)))
                    .findFirst().orElseThrow().getParamList().get(0);
            CEventChange skipped = routes.stream().filter(c -> c.getBsdxInfoCollectionList1().size() == 1
                    && hasCondition(c, List.of(2, 0, 1, 0))).findFirst().orElseThrow();
            CEventChange unsupported = routes.stream().filter(c -> hasCondition(c, List.of(2, 3, 3, 1))).findFirst().orElseThrow();
            List<CEventChange> replacement = List.of(
                    withConditions(skipped, clock(frame, 0), term(List.of(2, 3, 6, 5), List.of(radius), List.of(2, 0), List.of(1, 0), 0)),
                    withConditions(accepted, clock(frame, 0), heightRange(2, 0, radius), heightRange(1, 0, radius)),
                    withConditions(accepted, clock(frame, 0), height(2, 0), heightRange(1, -radius, radius)),
                    withConditions(accepted, clock(frame, 0), height(1, 0), heightRange(2, -radius, radius)),
                    withConditions(unsupported, clock(frame, 0), height(2, 1), height(1, 1)));
            List<SkillInfoObject> updated = new ArrayList<>();
            boolean inserted = false;
            for (CEventChange route : routes) {
                if (hasCondition(route, List.of(2, 3, 3, 1)) || hasCondition(route, List.of(2, 3, 6, 2))) {
                    if (!inserted) updated.addAll(replacement);
                    inserted = true;
                } else updated.add(copyChange(route));
            }
            if (upgraded == null) upgraded = copy(original);
            targetSlot(upgraded, phase).setSkillInfoObjectList(updated);
        }
        return upgraded == null ? original : upgraded;
    }

    private static boolean hasCondition(CEventChange event, List<Integer> types) {
        return event.getBsdxInfoCollectionList1().stream().anyMatch(c -> types.equals(c.getTypeList()));
    }

    private static CEventChange withConditions(CEventChange prototype, BsdxInfoCollection... conditions) {
        CEventChange result = copyChange(prototype);
        result.setFlag(conditions.length);
        result.setBsdxInfoCollectionList1(new ArrayList<>(List.of(conditions)));
        return result;
    }

    private static BsdxInfoCollection heightRange(int object, int low, int high) {
        return term(List.of(2, 3, 3, 6), List.of(low, high), List.of(object, 0), List.of(), 0);
    }

    private static void installCaller(Waz.Skill caller, SamplePlan plan, int group, int helperIndex) {
        CEventChange originalEntry = entry(caller, plan.entry());
        CEventChange oldReentry = reentry(caller);
        if (oldReentry != null) targetSlot(caller, 1).getSkillInfoObjectList().remove(oldReentry);
        CEventChange repeat = change(plan.repeat().start(), plan.repeat().end(), 1,
                scalarCondition(0, 5, 0), objectNull(1, true));
        targetSlot(caller, 1).getSkillInfoObjectList().add(0, repeat);
        scalar(caller.getPhasesInfo().get(0), 0, 0);
        scalar(caller.getPhasesInfo().get(1), 1, -1);
        scalar(caller.getPhasesInfo().get(2), 0, 0);
        endRecovery(caller);
        unit(caller.getPhasesInfo().get(0), 48).getSkillInfoObjectList().add(emitSampler(group, helperIndex));
        List<CEventChange> entries = new ArrayList<>();
        for (int count = 1; count <= plan.frames().size(); count++) {
            Waz.Skill.SkillPhase first = copyPhase(caller.getPhasesInfo().get(1));
            scalar(first, 0, count - 1);
            for (var value : unit(first, 71).getSkillInfoObjectList()) {
                CEventChange route = (CEventChange) value;
                if (route.getBsdxInfoCollectionList2().get(0).getTypeList().equals(List.of(0, 0)))
                    route.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(2))));
            }
            int entryIndex = caller.getSkillSuffixList().size();
            appendPhase(caller, first);
            entries.add(change(plan.entry().start(), plan.entry().end(), entryIndex,
                    opponentExists(), objectNull(1, true), scalarCondition(14, 0, count)));
        }
        CEventChange absent = copyChange(originalEntry);
        absent.setFlag(2);
        absent.setBsdxInfoCollectionList1(new ArrayList<>(List.of(opponentExists(), objectNull(14, false))));
        entries.add(absent);
        CEventChange fallback = copyChange(originalEntry);
        fallback.setFlag(2);
        fallback.setBsdxInfoCollectionList1(new ArrayList<>(List.of(opponentExists(), scalarCondition(14, 4, 0))));
        entries.add(fallback);
        var changes = targetSlot(caller, 0).getSkillInfoObjectList();
        int position = changes.indexOf(originalEntry);
        changes.remove(position);
        changes.addAll(position, entries);
    }

    private static boolean isNext(CEventChange change) {
        return change.getBsdxInfoCollectionList2().get(0).getTypeList().equals(List.of(0, 0));
    }

    private static void endRecovery(Waz.Skill caller) {
        // P2 was the last source phase. Its original NEXT must not enter the appended first-slash phases.
        for (CEventChange change : targetChanges(caller, 2)) if (isNext(change))
            change.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(-1))));
    }

    private static CEventEffect emitSampler(int group, int skill) {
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

    private static void effectUnit(CEventEffect effect, int number, SkillInfoObject data) {
        CEventEffect.CEventEffectUnit unit = new CEventEffect.CEventEffectUnit();
        unit.setUnitSlotNum(number); unit.setCeventEffectUnitQuantity(number); unit.setBuffer(1); unit.setData(data);
        effect.getCeventEffectUnitList().add(unit);
    }

    private static Waz.Skill.SkillPhase phase() { return new Waz.Skill.SkillPhase(); }
    private static void appendPhase(Waz.Skill skill, Waz.Skill.SkillPhase phase) {
        Waz.Skill.SkillSuffix suffix = new Waz.Skill.SkillSuffix();
        suffix.setInt1(skill.getPhasesInfo().size()); suffix.setInt2(0);
        skill.getPhasesInfo().add(phase); skill.getSkillSuffixList().add(suffix);
        skill.setPhaseQuantity(skill.getPhasesInfo().size());
    }
    private static SkillUnit unit(Waz.Skill.SkillPhase phase, int number) {
        for (SkillUnit unit : phase.getSkillUnitCollection()) if (Integer.valueOf(number).equals(unit.getUnitQuantity())) return unit;
        SkillUnit unit = new SkillUnit(number, "Sou cursed blade ground sampler");
        phase.getSkillUnitCollection().add(unit);
        phase.getSkillUnitCollection().sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        return unit;
    }
    private static void scalar(Waz.Skill.SkillPhase phase, int operation, int amount) {
        CEventVal value = new CEventVal(0);
        value.setSlotNum(35); value.setStartFrame(0); value.setEndFrame(0);
        value.setInt1(0); value.setInt2(amount); value.setInt3(operation); value.setInt4(amount);
        unit(phase, 35).setSkillInfoObjectList(new ArrayList<>(List.of(value)));
    }
    private static List<SkillInfoObject> lifecycle(Waz.Skill.SkillPhase phase, int end) {
        var changes = unit(phase, 71).getSkillInfoObjectList();
        changes.add(change(0, end, -1, objectNull(2, false)));
        changes.add(change(0, end, -1, term(List.of(2, 8, 9), List.of(), List.of(0, 0), List.of(), 0)));
        return changes;
    }
    private static CEventChange change(int start, int end, int entry, BsdxInfoCollection... conditions) {
        CEventChange change = new CEventChange(34);
        change.setSlotNum(71); change.setStartFrame(start); change.setEndFrame(end);
        change.setFlag(conditions.length); change.setInt1(0);
        change.setBsdxInfoCollectionList1(new ArrayList<>(List.of(conditions)));
        change.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(entry))));
        return change;
    }
    private static BsdxInfoCollection destination(int entry) {
        BsdxInfoCollection route = term(entry < 0 ? List.of(0, 2) : List.of(0, 1),
                entry < 0 ? List.of() : List.of(entry), List.of(), List.of(), 0);
        route.setInt1(16);
        return route;
    }
    private static BsdxInfoCollection unconditional() { return term(List.of(0), List.of(), List.of(), List.of(), 0); }
    private static BsdxInfoCollection clock(int frame, int comparison) {
        return term(List.of(2, 0, 1, comparison), List.of(frame), List.of(2, 0), List.of(), 0);
    }
    private static BsdxInfoCollection height(int object, int comparison) {
        return term(List.of(2, 3, 3, comparison), List.of(0), List.of(object, 0), List.of(), 0);
    }
    private static BsdxInfoCollection scalarCondition(int object, int comparison, int amount) {
        return term(List.of(2, 0, 0, comparison), List.of(amount), List.of(object, 0), List.of(), 0);
    }
    private static BsdxInfoCollection objectNull(int object, boolean invert) {
        return term(List.of(2, 1, 0), List.of(), List.of(object, 0), List.of(), invert ? 1 : 0);
    }
    private static BsdxInfoCollection term(List<Integer> types, List<Integer> params, List<Integer> first, List<Integer> second, int invert) {
        BsdxInfoCollection term = new BsdxInfoCollection();
        term.setInt1(0); term.setTypeList(new ArrayList<>(types)); term.setParamList(new ArrayList<>(params));
        term.setIntList3(new ArrayList<>(first)); term.setIntList4(new ArrayList<>(second)); term.setInt2(invert);
        return term;
    }
    private static Waz.Skill.SkillPhase copyPhase(Waz.Skill.SkillPhase source) { return JSON.convertValue(source, Waz.Skill.SkillPhase.class); }
    private static CEventChange copyChange(CEventChange source) { return JSON.convertValue(source, CEventChange.class); }

    private static com.giga.nexas.dto.bhe.waz.Waz sourceMain(FollowupMekaContext context) {
        if (context.getConvertedBundle() == null || context.getConvertedBundle().getRawSourceBundle() == null)
            throw invalid("変換前Sou WAZがありません");
        Map<String, com.giga.nexas.dto.bhe.waz.Waz> sources = context.getConvertedBundle().getRawSourceBundle().getWazByFileName();
        if (sources == null) throw invalid("変換前WAZ表がありません");
        var matches = sources.entrySet().stream().filter(e -> "sou.waz".equalsIgnoreCase(e.getKey())).toList();
        if (matches.size() != 1 || matches.get(0).getValue() == null) throw invalid("変換前sou.wazが一意ではありません");
        return matches.get(0).getValue();
    }

    private static com.giga.nexas.dto.bhe.waz.Waz.Skill findSource(com.giga.nexas.dto.bhe.waz.Waz source, Signature signature) {
        if (source.getSkillList() == null) throw invalid("変換前技能表がありません");
        var matches = source.getSkillList().stream().filter(s -> s != null
                && signature.japanese().equals(s.getSkillNameJapanese()) && signature.english().equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw invalid("変換前技能双名が一意ではありません: " + signature.english());
        return matches.get(0);
    }

    private static LocatedSkill findTarget(Waz target, Signature signature) {
        if (target.getSkillList() == null) throw invalid("最終技能表がありません");
        LocatedSkill match = null;
        for (int i = 0; i < target.getSkillList().size(); i++) {
            Waz.Skill value = target.getSkillList().get(i);
            if (value == null || !signature.japanese().equals(value.getSkillNameJapanese()) || !signature.english().equals(value.getSkillNameEnglish())) continue;
            if (match != null) throw invalid("最終技能双名が重複しています: " + signature.english());
            match = new LocatedSkill(i, value);
        }
        if (match == null) throw invalid("最終技能双名がありません: " + signature.english());
        return match;
    }

    private static Window sourceEntryWindow(com.giga.nexas.dto.bhe.waz.Waz.Skill skill) {
        var change = sourceMultilockChange(skill, 0);
        return new Window(change.getStartFrame(), change.getEndFrame());
    }

    private static com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange sourceMultilockChange(
            com.giga.nexas.dto.bhe.waz.Waz.Skill skill, int phase) {
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(unit -> Integer.valueOf(82).equals(unit.getUnitQuantity()))
                .flatMap(unit -> unit.getSkillInfoObjectList().stream())
                .filter(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange.class::isInstance)
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange.class::cast)
                .filter(change -> change.getBheInfoCollectionList1().stream()
                        .anyMatch(term -> List.of(2, 9, 8, 5).equals(term.getTypeList())))
                .toList();
        if (matches.size() != 1) throw invalid("Source preparation MULTILOCK entry is ambiguous");
        return matches.get(0);
    }

    private static CEventChange entry(Waz.Skill skill, Window window) {
        var matches = targetChanges(skill, 0).stream()
                .filter(change -> window.start().equals(change.getStartFrame()) && window.end().equals(change.getEndFrame()))
                .toList();
        if (matches.size() != 1) throw invalid("Preparation entry is ambiguous");
        return matches.get(0);
    }

    private static BsdxInfoCollection opponentExists() {
        BsdxInfoCollection condition = new BsdxInfoCollection();
        condition.setInt1(0);
        condition.setTypeList(new ArrayList<>(List.of(2, 1, 0))); // OBJECT/NULL
        // DX 668A30 -> 60CFA0: selector 6 searches the opposing team without selector 7's same-WAZ-group exclusion.
        condition.setIntList3(new ArrayList<>(List.of(6, 0)));
        condition.setInt2(1);
        return condition;
    }

    private static CEventChange reentry(Waz.Skill skill) {
        var matches = targetChanges(skill, 1).stream().filter(change -> change.getBsdxInfoCollectionList2().stream()
                .anyMatch(target -> target != null && Integer.valueOf(16).equals(target.getInt1())
                        && List.of(0, 1).equals(target.getTypeList()) && List.of(1).equals(target.getParamList()))).toList();
        if (matches.size() > 1) throw invalid("Reentry route is ambiguous");
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static SkillUnit targetSlot(Waz.Skill skill, int phase) {
        if (skill.getPhasesInfo() == null || !Integer.valueOf(skill.getPhasesInfo().size()).equals(skill.getPhaseQuantity())
                || phase < 0 || phase >= skill.getPhasesInfo().size()) throw invalid("Phase is missing");
        var data = skill.getPhasesInfo().get(phase);
        if (data == null || data.getSkillUnitCollection() == null) throw invalid("最終slot表がありません");
        SkillUnit changeSlot = null;
        Set<Integer> slots = new HashSet<>();
        for (var unit : data.getSkillUnitCollection()) {
            if (unit == null || unit.getUnitQuantity() == null || !slots.add(unit.getUnitQuantity())
                    || unit.getSkillInfoObjectList() == null || unit.getSkillInfoUnknownList() == null)
                throw invalid("最終slot重複またはnull一覧があります");
            if (Integer.valueOf(71).equals(unit.getUnitQuantity())) changeSlot = unit;
        }
        if (changeSlot == null) throw invalid("Change slot is missing");
        return changeSlot;
    }

    private static List<CEventChange> targetChanges(Waz.Skill skill, int phase) {
        List<CEventChange> events = new ArrayList<>();
        for (var event : targetSlot(skill, phase).getSkillInfoObjectList()) {
            if (!(event instanceof CEventChange change) || change.getBsdxInfoCollectionList1() == null
                    || change.getBsdxInfoCollectionList2() == null) throw invalid("Change event is missing");
            events.add(change);
        }
        return events;
    }

    private static Waz.Skill copy(Waz.Skill source) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), Waz.Skill.class); }
        catch (IOException error) { throw new IllegalStateException("Sou呪装刀の独立コピーに失敗", error); }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Sou呪装刀single-target拒否: " + reason);
    }

    private record Signature(String japanese, String english) { }
    private record Window(Integer start, Integer end) { }
    private record SamplePlan(List<Integer> frames, int radius, Window entry, Window repeat, int end) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
}
