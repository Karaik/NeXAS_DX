package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockSampling.*;

/** Preserve sampled Lv3 target order while retaining the installed last-target graph as an upgrade basis. */
public final class SouCursedBladeSecondTargetFixer {
    private static final int MINE = 0, ROCK = 1, PARENT = 2, ENEMY = 7, POS = 10, LAST = 14;
    private static final int LAST_POSITION = 19;
    private static final int MARK_LIFETIME = 200;
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouCursedBladeSecondTargetFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        install(context.getReboundWaz(), context.getReboundMek().getMekBasicInfo().getWazFileSequence());
    }

    static void install(Waz waz, int group) {
        if (SouCursedBladeRegistrationHistory.installed(waz)) {
            SouCursedBladeRegistrationHistory.install(waz, group);
            return;
        }
        // Both builders copy their owned skills; publish only after the whole upgrade succeeds.
        Waz staged = new Waz("sou");
        staged.setSkillList(new ArrayList<>(waz.getSkillList()));
        installLegacyLastSample(staged, group);
        SouCursedBladeRegistrationHistory.install(staged, group);
        waz.setSkillList(staged.getSkillList());
    }

    static void installLegacyLastSample(Waz waz, int group) {
        var skills = waz.getSkillList();
        var primary = named(skills, "JUSOUTOU03");
        var sampler = named(skills, "DX_SOU_CURSED_GROUND_JUSOUTOU03");
        if (primary.getPhasesInfo().stream().anyMatch(SouCursedBladeSecondTargetFixer::aimsAtMark)) return;

        int callerIndex = skills.indexOf(primary);
        var caller = JSON.convertValue(primary, Waz.Skill.class);
        var collector = JSON.convertValue(sampler, Waz.Skill.class);
        var charge = caller.getPhasesInfo().get(0);
        List<CEventChange> registrations = events(charge, 71, CEventChange.class).stream()
                .filter(route -> capturedCount(route) > 0).sorted(Comparator.comparingInt(SouCursedBladeSecondTargetFixer::capturedCount)).toList();
        int maxCount = registrations.stream().mapToInt(SouCursedBladeSecondTargetFixer::capturedCount).max().orElseThrow();
        int markerBit = Integer.highestOneBit(maxCount) << 1;
        var lastCheck = collector.getPhasesInfo().get((maxCount - 1) * 2);
        var sampleTerms = events(lastCheck, 71, CEventChange.class).stream()
                .flatMap(e -> e.getBsdxInfoCollectionList1().stream()).toList();
        int frame = sampleTerms.stream().filter(t -> t.getTypeList().equals(List.of(2, 0, 1, 0)))
                .findFirst().orElseThrow().getParamList().get(0);
        int radius = sampleTerms.stream().filter(t -> t.getTypeList().equals(List.of(2, 3, 6, 5)))
                .findFirst().orElseThrow().getParamList().get(0);
        var emitter = events(charge, 48, CEventEffect.class).get(0);
        addSearchOffset(emitter, radius);
        reserveLastSample(collector, lastCheck, group, callerIndex, frame, radius, markerBit);
        addMarkedRoutes(caller, registrations, markerBit, radius);

        var updated = new ArrayList<>(skills);
        updated.set(callerIndex, caller);
        updated.set(skills.indexOf(sampler), collector);
        waz.setSkillList(updated);
    }

    private static Waz.Skill named(List<Waz.Skill> skills, String identity) {
        return skills.stream().filter(Objects::nonNull).filter(s -> identity.equals(s.getSkillNameEnglish()))
                .filter(s -> !"JUSOUTOU03".equals(identity) || "呪装刀Lv3".equals(s.getSkillNameJapanese()))
                .findFirst().orElseThrow();
    }

    private static <T> List<T> events(Waz.Skill.SkillPhase phase, int slot, Class<T> type) {
        return phase.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == slot)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(type::cast).toList();
    }

    private static boolean aimsAtMark(Waz.Skill.SkillPhase phase) {
        return events(phase, 8, CEventTerm.class).stream().flatMap(e -> e.getBsdxInfoCollectionList().stream())
                .anyMatch(t -> t.getInt1() == 18 && t.getTypeList().equals(List.of(1)) && t.getIntList4().equals(List.of(LAST_POSITION, 0)));
    }

    private static int capturedCount(CEventChange route) {
        return route.getBsdxInfoCollectionList1().stream()
                .filter(t -> t.getTypeList().equals(List.of(2, 0, 0, 0)) && t.getIntList3().equals(List.of(LAST, 0)))
                .mapToInt(t -> t.getParamList().get(0)).findFirst().orElse(-1);
    }

    private static CEventTerm position(int selector, int from, int to) {
        var event = new CEventTerm(5);
        event.setStartFrame(from); event.setEndFrame(to);
        var t = term(selector < 0 ? List.of(0) : List.of(1), List.of(),
                selector < 0 ? List.of() : List.of(selector, 0), List.of(), 0);
        t.setInt1(20);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(t)));
        return event;
    }

    private static CEventTerm angle(int type, int origin, int target, int from, int to) {
        var event = new CEventTerm(type);
        event.setStartFrame(from); event.setEndFrame(to);
        var t = term(List.of(1), List.of(), List.of(origin, 0), List.of(target, 0), 0);
        t.setInt1(18);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(t)));
        return event;
    }

    private static CEventValRandom fixedOffset(int value) {
        var event = new CEventValRandom(3);
        event.setStartFrame(0); event.setEndFrame(0);
        event.setInt1(0); event.setInt2(value); event.setInt3(0);
        event.setInt4(0); event.setInt5(value); event.setInt6(0);
        return event;
    }

    private static void addSearchOffset(CEventEffect emitter, int radius) {
        // ENEMY resolves nearest to the querying object. Search behind the player and test range from the player.
        effectUnit(emitter, 7, position(MINE, 0, 0));
        effectUnit(emitter, 8, angle(9, ROCK, MINE, 0, 0));
        effectUnit(emitter, 9, fixedOffset(0));
        effectUnit(emitter, 10, fixedOffset(radius * 2 / 3));
    }

    private static BsdxInfoCollection distance(int a, int b, int comparison, int value) {
        return term(List.of(2, 3, 6, comparison), List.of(value), List.of(a, 0), List.of(b, 0), 0);
    }

    private static void withinHeight(List<SkillInfoObject> output, int start, int end, int entry,
                                     List<BsdxInfoCollection> conditions, int a, int b, int radius) {
        for (var heights : List.of(List.of(heightRange(a, 0, radius), heightRange(b, 0, radius)),
                List.of(heightRange(a, 0, 0), heightRange(b, -radius, radius)),
                List.of(heightRange(b, 0, 0), heightRange(a, -radius, radius)))) {
            var combined = new ArrayList<>(conditions);
            combined.addAll(heights);
            output.add(change(start, end, entry, combined.toArray(BsdxInfoCollection[]::new)));
        }
    }

    private static void reserveLastSample(Waz.Skill collector, Waz.Skill.SkillPhase lastCheck,
                                          int group, int caller, int frame, int radius, int markerBit) {
        unit(lastCheck, 11).setSkillInfoObjectList(new ArrayList<>(List.of(position(ENEMY, 0, 0), position(-1, 1, MARK_LIFETIME))));
        int markedEntry = collector.getSkillSuffixList().size();
        var marked = new Waz.Skill.SkillPhase();
        // One accepted registration plus an out-of-band bit identifying which enemy owns the last slash.
        scalar(marked, 1, markerBit + 1);
        unit(marked, 11).setSkillInfoObjectList(new ArrayList<>(List.of(position(-1, 0, MARK_LIFETIME))));
        var lifetime = unit(marked, 71).getSkillInfoObjectList();
        lifetime.add(change(0, MARK_LIFETIME, -1, objectNull(PARENT, false)));
        lifetime.add(change(0, MARK_LIFETIME, -1, term(List.of(2, 1, 13), List.of(group, caller), List.of(PARENT, 0), List.of(), 1)));
        lifetime.add(change(0, MARK_LIFETIME, -1, objectNull(POS, false)));
        lifetime.add(change(MARK_LIFETIME, MARK_LIFETIME, -1, unconditional()));
        appendPhase(collector, marked);
        var registrations = new ArrayList<SkillInfoObject>();
        withinHeight(registrations, 0, MARK_LIFETIME, markedEntry,
                List.of(clock(frame, 0), scalarCondition(MINE, 5, 0), objectNull(POS, true), objectNull(ROCK, true),
                        distance(POS, ROCK, 5, 0), distance(POS, PARENT, 2, radius)), PARENT, POS, radius);
        var rules = unit(lastCheck, 71).getSkillInfoObjectList();
        // PARENT-null, parent-change and skipped-clock exits precede any acceptance at this sampling tick.
        int firstAtFrame = events(lastCheck, 71, CEventChange.class).stream()
                .filter(c -> c.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 0, 1, 0))))
                .mapToInt(rules::indexOf).findFirst().orElseThrow();
        rules.addAll(firstAtFrame, registrations);
    }

    private static void addMarkedRoutes(Waz.Skill caller, List<CEventChange> registrations, int markerBit, int radius) {
        var originalSlash = caller.getPhasesInfo().get(1);
        var finalSlash = JSON.convertValue(originalSlash, Waz.Skill.SkillPhase.class);
        var originalDirection = events(finalSlash, 15, CEventTerm.class).get(0);
        var hit = events(finalSlash, 41, CEventHit.class).get(0);
        unit(finalSlash, 8).setSkillInfoObjectList(new ArrayList<>(List.of(angle(9, MINE, LAST_POSITION, 0, hit.getEndFrame()))));
        unit(finalSlash, 15).setSkillInfoObjectList(new ArrayList<>(List.of(
                angle(10, MINE, LAST_POSITION, originalDirection.getStartFrame(), originalDirection.getEndFrame()))));
        int finalEntry = caller.getSkillSuffixList().size();
        recoverAfterCopy(finalSlash);
        appendPhase(caller, finalSlash);
        int remainingEntry = caller.getSkillSuffixList().size();
        var remaining = JSON.convertValue(originalSlash, Waz.Skill.SkillPhase.class);
        recoverAfterCopy(remaining);
        repeatWithMark(remaining, finalEntry, remainingEntry, markerBit, radius);
        appendPhase(caller, remaining);

        var markedStarts = new ArrayList<SkillInfoObject>();
        for (var registration : registrations) {
            int count = capturedCount(registration);
            if (count < 2) continue;
            int originalFirst = registration.getBsdxInfoCollectionList2().get(0).getParamList().get(0);
            var first = JSON.convertValue(caller.getPhasesInfo().get(originalFirst), Waz.Skill.SkillPhase.class);
            repeatWithMark(first, finalEntry, remainingEntry, markerBit, radius);
            var route = JSON.convertValue(registration, CEventChange.class);
            route.getBsdxInfoCollectionList1().stream().filter(t -> t.getTypeList().equals(List.of(2, 0, 0, 0)))
                    .findFirst().orElseThrow().setParamList(new ArrayList<>(List.of(count + markerBit)));
            route.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(caller.getSkillSuffixList().size()))));
            markedStarts.add(route);
            appendPhase(caller, first);
        }
        var original = unit(caller.getPhasesInfo().get(0), 71).getSkillInfoObjectList();
        original.addAll(original.indexOf(registrations.get(0)), markedStarts);
    }

    private static void recoverAfterCopy(Waz.Skill.SkillPhase phase) {
        events(phase, 71, CEventChange.class).stream().filter(e -> e.getBsdxInfoCollectionList2().get(0).getTypeList().equals(List.of(0, 0)))
                .forEach(e -> e.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(2)))));
    }

    private static void repeatWithMark(Waz.Skill.SkillPhase phase, int finalEntry, int remainingEntry, int markerBit, int radius) {
        var original = unit(phase, 71).getSkillInfoObjectList();
        var repeat = (CEventChange)original.get(0);
        int start = repeat.getStartFrame(), end = repeat.getEndFrame();
        var routes = new ArrayList<SkillInfoObject>();
        withinHeight(routes, start, end, finalEntry,
                List.of(scalarCondition(MINE, 0, 1), objectNull(LAST, true), scalarCondition(LAST, 3, markerBit),
                        distance(LAST, ROCK, 5, 0), distance(MINE, LAST, 2, radius)), MINE, LAST, radius);
        routes.add(change(start, end, 1, scalarCondition(MINE, 0, 1)));
        routes.add(change(start, end, remainingEntry, scalarCondition(MINE, 5, 1), objectNull(ROCK, true)));
        routes.addAll(original.subList(1, original.size()));
        unit(phase, 71).setSkillInfoObjectList(routes);
    }
}
