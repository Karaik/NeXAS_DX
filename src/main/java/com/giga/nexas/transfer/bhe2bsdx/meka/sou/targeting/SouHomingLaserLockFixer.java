package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLock;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockSampling.*;

/** Restore the finite volley and alternate its registrations between the current lock and one qualified saved enemy. */
public final class SouHomingLaserLockFixer {
    private static final String LASER = "H_LASER03";
    private static final String SAMPLER = "DX_SOU_HOMING_LASER_LOCKS";
    private static final String ASSIGNED_BEAM = "DX_SOU_HOMING_BEAM_SECOND";
    private static final int MINE = 0, ROCK = 1, PARENT = 2, ENEMY = 7, POS = 10, LAST = 14;
    private static final int LIFE = 160;
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouHomingLaserLockFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        var source = context.getConvertedBundle().getRawSourceBundle().getWazByFileName().entrySet().stream()
                .filter(e -> "sou.waz".equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue();
        int group = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        Waz target = context.getReboundWaz();
        var publicBeam = resolvePublicBeam(context);
        install(target, source, group);
        installAssignedTarget(target, group, publicBeam);
        int count = target.getSkillList().size();
        context.getBaseline().getWazaGroupGrp().getWazaList().get(group).setParam(count);
        context.getGrpAppendPlan().getTargetWazSkillCountByGroupIndex().put(group, count);
    }

    static void install(Waz target, com.giga.nexas.dto.bhe.waz.Waz source, int group) {
        var skills = target.getSkillList();
        var original = skills.stream().filter(Objects::nonNull).filter(s -> LASER.equals(s.getSkillNameEnglish()))
                .findFirst().orElseThrow();
        var installed = skills.stream().filter(Objects::nonNull).filter(s -> SAMPLER.equals(s.getSkillNameEnglish())).toList();
        if (!installed.isEmpty()) {
            int index = skills.indexOf(installed.get(0));
            boolean bound = unit(original.getPhasesInfo().get(0), 48).getSkillInfoObjectList().stream()
                    .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                    .flatMap(e -> e.getCeventEffectUnitList().stream())
                    .anyMatch(u -> u.getData() instanceof CEventWazaSelect ref
                            && Objects.equals(ref.getWazFileNo(), group) && Objects.equals(ref.getWazSequenceNo(), index));
            if (installed.size() != 1 || !bound) throw new IllegalStateException("Sou homing laser sampler reference is incomplete");
            return;
        }

        var sourceSkill = source.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> LASER.equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var caller = JSON.convertValue(original, Waz.Skill.class);
        var charge = caller.getPhasesInfo().get(0);
        var release = routes(charge);
        var keyRelease = release.stream().filter(c -> c.getBsdxInfoCollectionList1().stream()
                .anyMatch(t -> List.of(2, 4, 3).equals(t.getTypeList()))).findFirst().orElseThrow();
        var automaticRelease = release.stream().filter(c -> c != keyRelease && isNext(c)).findFirst().orElseThrow();
        var timeout = release.stream().filter(c -> List.of(0, 2).equals(transition(c))).findFirst().orElseThrow();
        var samples = samples(sourceSkill, automaticRelease.getStartFrame());

        var updated = new ArrayList<>(skills);
        unit(charge, 48).getSkillInfoObjectList().add(emitSampler(group, updated.size()));
        scalar(charge, 0, 0);
        restoreVolley(caller, samples.size(), keyRelease, automaticRelease, timeout);
        updated.set(skills.indexOf(original), caller);
        updated.add(sampler(samples, timeout.getEndFrame() + 1));
        target.setSkillList(updated);
    }

    private record Sample(int frame, int radius) { }

    private static List<Sample> samples(com.giga.nexas.dto.bhe.waz.Waz.Skill source, int lastFrame) {
        var units = source.getPhasesInfo().get(0).getSkillUnitCollection();
        var area = units.stream().filter(u -> u.getUnitQuantity() == 66).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventMultiLockStartEnd.class::cast).filter(e -> e.getInt1() == 0).findFirst().orElseThrow();
        var locks = units.stream().filter(u -> u.getUnitQuantity() == 67).findFirst().orElseThrow();
        var first = (CEventMultiLock)locks.getSkillInfoObjectList().get(0);
        var repeat = locks.getSkillInfoUnknownList().get(0);
        int interval = repeat.getEndFrame() - repeat.getStartFrame() + 1;
        if (interval <= 0 || first.getInt3() != 1) throw new IllegalStateException("Unsupported homing laser sampling interval or per-frame lock count");
        List<Sample> result = new ArrayList<>();
        for (int frame = first.getStartFrame(); frame <= lastFrame; frame += interval) {
            int radius = area.getInt3() + (frame - area.getStartFrame()) * area.getInt2() / 10;
            result.add(new Sample(frame, Math.min(radius, area.getInt4())));
        }
        return result;
    }

    private static Waz.Skill sampler(List<Sample> samples, int end) {
        var helper = new Waz.Skill();
        helper.setSkillNameEnglish(SAMPLER);
        helper.setSkillNameJapanese("★蒼：ホーミングレーザー・照準");
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            int next = (i + 1) * 2;
            int accept = i * 2 + 1;
            var waiting = new Waz.Skill.SkillPhase();
            if (i == 0) scalar(waiting, 0, 0);
            var events = lifecycle(waiting, end);
            int frame = sample.frame(), radius = sample.radius();
            var at = clock(frame, 0);
            events.add(change(0, end, next, clock(frame, 5)));
            events.add(change(0, end, next, at, objectNull(1, false)));
            events.add(change(0, end, next, at, term(List.of(2, 3, 6, 5), List.of(radius), List.of(2, 0), List.of(1, 0), 0)));
            // Each accepted height pair proves the original absolute base-height difference is within radius.
            events.add(change(0, end, accept, at, heightRange(2, 0, radius), heightRange(1, 0, radius)));
            events.add(change(0, end, accept, at, heightRange(2, 0, 0), heightRange(1, -radius, radius)));
            events.add(change(0, end, accept, at, heightRange(1, 0, 0), heightRange(2, -radius, radius)));
            events.add(change(0, end, next, at));
            appendPhase(helper, waiting);

            var accepted = new Waz.Skill.SkillPhase();
            scalar(accepted, 1, 1);
            lifecycle(accepted, end).add(change(0, end, next, unconditional()));
            appendPhase(helper, accepted);
        }
        var hold = new Waz.Skill.SkillPhase();
        lifecycle(hold, end);
        appendPhase(helper, hold);
        return helper;
    }

    private static void restoreVolley(Waz.Skill caller, int maxCount, CEventChange keyRelease,
                                      CEventChange automaticRelease, CEventChange timeout) {
        var charge = caller.getPhasesInfo().get(0);
        var preparation = caller.getPhasesInfo().get(1);
        var fire = caller.getPhasesInfo().get(2);
        var recovery = caller.getPhasesInfo().get(3);
        scalar(fire, 1, -1);
        scalar(recovery, 0, 0);
        for (var event : unit(fire, 48).getSkillInfoObjectList()) {
            if (event instanceof CEventEffect effect && effect.getInt1() == 1) effect.setInt3(effect.getInt3() & ~32);
        }
        var more = routes(fire).stream().filter(e -> List.of(0, 1).equals(transition(e))).findFirst().orElseThrow();
        more.setBsdxInfoCollectionList1(new ArrayList<>(List.of(scalarCondition(0, 5, 0), objectNull(1, true))));
        more.setFlag(2);
        routes(recovery).stream().filter(SouHomingLaserLockFixer::isNext)
                .forEach(e -> e.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(-1)))));

        List<SkillInfoObject> releases = new ArrayList<>();
        for (int count = 1; count <= maxCount; count++) {
            // Snapshot LASTTAMA's count before leaving the charge phase. Each firing phase consumes one shot.
            var startVolley = JSON.convertValue(preparation, Waz.Skill.SkillPhase.class);
            scalar(startVolley, 0, count);
            var gates = unit(startVolley, 71).getSkillInfoObjectList();
            var empty = (CEventChange)gates.get(0);
            gates.set(0, change(empty.getStartFrame(), empty.getEndFrame(), 3, objectNull(1, false)));
            ((CEventChange)gates.get(1)).setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(2))));
            int entry = caller.getSkillSuffixList().size();
            appendPhase(caller, startVolley);

            var key = JSON.convertValue(keyRelease, CEventChange.class);
            key.getBsdxInfoCollectionList1().add(scalarCondition(14, 0, count));
            key.getBsdxInfoCollectionList1().add(objectNull(1, true));
            key.setFlag(key.getBsdxInfoCollectionList1().size());
            key.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(entry))));
            releases.add(key);
            releases.add(change(automaticRelease.getStartFrame(), automaticRelease.getEndFrame(), entry,
                    scalarCondition(14, 0, count), objectNull(1, true)));
        }
        releases.add(keyRelease);
        releases.add(timeout);
        unit(charge, 71).setSkillInfoObjectList(releases);
    }

    private static List<CEventChange> routes(Waz.Skill.SkillPhase phase) {
        return unit(phase, 71).getSkillInfoObjectList().stream().map(CEventChange.class::cast).toList();
    }

    private static List<Integer> transition(CEventChange route) {
        return route.getBsdxInfoCollectionList2().get(0).getTypeList();
    }

    private static boolean isNext(CEventChange route) {
        return List.of(0, 0).equals(transition(route));
    }

    private static Waz.Skill named(Waz target, String name) {
        var matches = target.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> name.equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw new IllegalStateException("Expected exactly one Sou homing skill: " + name);
        return matches.get(0);
    }

    private static CEventWazaSelect reference(CEventEffect effect) {
        var refs = effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect)u.getData()).toList();
        if (refs.size() != 1) throw new IllegalStateException("Sou homing projectile reference is incomplete");
        return refs.get(0);
    }

    private static CEventEffect beamEffect(Waz.Skill caller) {
        return unit(caller.getPhasesInfo().get(2), 48).getSkillInfoObjectList().stream()
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
    }

    private static Waz.Skill resolvePublicBeam(FollowupMekaContext context) {
        var ref = reference(beamEffect(named(context.getReboundWaz(), LASER)));
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        int group = ref.getWazFileNo(), skill = ref.getWazSequenceNo();
        if (group < 0 || group >= groups.size() || groups.get(group) == null)
            throw new IllegalStateException("Sou homing public beam group is missing");
        var row = groups.get(group);
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> {
            String stem = e.getKey().replaceAll("(?i)\\.waz$", "");
            return stem.equalsIgnoreCase(row.getWazaCodeName()) || stem.equalsIgnoreCase(row.getWazaDisplayName());
        }).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || skill < 0
                || skill >= hosts.get(0).getValue().getSkillList().size())
            throw new IllegalStateException("Sou homing public beam resource is missing or ambiguous");
        return hosts.get(0).getValue().getSkillList().get(skill);
    }

    /** Keep the existing count collector and append one assigned beam without touching its common source. */
    static void installAssignedTarget(Waz target, int group, Waz.Skill publicBeam) {
        var originalCaller = named(target, LASER);
        var originalSampler = named(target, SAMPLER);
        int callerIndex = target.getSkillList().indexOf(originalCaller);
        int samplerIndex = target.getSkillList().indexOf(originalSampler);
        int installedBeamIndex = -1;
        var installed = target.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> ASSIGNED_BEAM.equals(s.getSkillNameEnglish())).toList();
        if (!installed.isEmpty()) {
            if (installed.size() != 1) throw new IllegalStateException("Duplicate Sou homing assigned beam");
            var aim = (CEventTerm)unit(installed.get(0).getPhasesInfo().get(0), 15).getSkillInfoObjectList().get(0);
            var endpoint = aim.getBsdxInfoCollectionList().get(0);
            if (!endpoint.getTypeList().equals(List.of(2)) || !endpoint.getIntList4().equals(List.of(PARENT, 0)))
                throw new IllegalStateException("Installed Sou homing beam no longer follows its assigned marker");
            installedBeamIndex = target.getSkillList().indexOf(installed.get(0));
            int maximumTaggedCount = routes(originalCaller.getPhasesInfo().get(0)).stream()
                    .mapToInt(SouHomingLaserLockFixer::tagCount).max().orElseThrow();
            int markerBit = Integer.highestOneBit(maximumTaggedCount);
            int samples = maximumTaggedCount - markerBit;
            if (originalSampler.getPhasesInfo().size() == samples * 2 + 7) {
                retainLaunchFrame(target, originalSampler, group, installedBeamIndex, reference(beamEffect(originalCaller)));
                return;
            }
            var basis = restoreOneShotBasis(originalCaller, originalSampler, group, installedBeamIndex, samples, markerBit);
            originalCaller = basis.caller();
            originalSampler = basis.sampler();
        }
        // The shipped sampler has one wait/accept pair for every sampled registration and one final hold.
        int samples = routes(originalCaller.getPhasesInfo().get(0)).stream().mapToInt(SouHomingLaserLockFixer::tagCount).max().orElseThrow();
        if (originalSampler.getPhasesInfo().size() != samples * 2 + 1)
            throw new IllegalStateException("Sou homing assigned graph is incomplete");
        var caller = copy(originalCaller, Waz.Skill.class);
        var sampler = copy(originalSampler, Waz.Skill.class);
        int id = callerIndex;
        int samplerId = samplerIndex;
        int privateBeam = installedBeamIndex < 0 ? target.getSkillList().size() : installedBeamIndex;
        int markerBit = Integer.highestOneBit(samples) << 1;
        var registering = sampler.getPhasesInfo().get(4);
        var sampleTerms = routes(registering).stream().flatMap(c -> c.getBsdxInfoCollectionList1().stream()).toList();
        int sampleFrame = sampleTerms.stream().filter(t -> t.getTypeList().equals(List.of(2, 0, 1, 0)))
                .findFirst().orElseThrow().getParamList().get(0);
        int radius = sampleTerms.stream().filter(t -> t.getTypeList().equals(List.of(2, 3, 6, 5)))
                .findFirst().orElseThrow().getParamList().get(0);
        var charge = caller.getPhasesInfo().get(0);
        var fire = caller.getPhasesInfo().get(2);
        var beamShot = beamEffect(caller);
        var beam = copy(publicBeam, Waz.Skill.class);
        var steering = (CEventTerm)unit(beam.getPhasesInfo().get(0), 15).getSkillInfoObjectList().get(0);
        var endpoint = steering.getBsdxInfoCollectionList().get(0);
        if (!endpoint.getTypeList().equals(List.of(2)) || !endpoint.getIntList4().equals(List.of(ROCK, 0)))
            throw new IllegalStateException("Unsupported beam steering");
        endpoint.setIntList4(new ArrayList<>(List.of(PARENT, 0)));
        beam.setSkillNameEnglish(ASSIGNED_BEAM);
        beam.setSkillNameJapanese("★蒼：追尾レーザー・第二照準");

        var emit = (CEventEffect)unit(charge, 48).getSkillInfoObjectList().get(0);
        effectUnit(emit, 7, pos(MINE, 0, 0));
        effectUnit(emit, 8, angle(ROCK, MINE));
        effectUnit(emit, 9, offset(0));
        effectUnit(emit, 10, offset(radius * 2 / 3));
        int normalSamplerPhases = sampler.getSkillSuffixList().size();
        int tag = normalSamplerPhases, wait = tag + 1, shoot = tag + 2, fallback = tag + 3, holding = tag + 4;
        unit(registering, 11).setSkillInfoObjectList(new ArrayList<>(List.of(
                pos(ENEMY, 0, 0), pos(-1, 1, LIFE))));
        var tagged = new ArrayList<SkillInfoObject>();
        taggedRules(tagged, tag, radius, List.of(clock(sampleFrame, 0), scalarCondition(MINE, 5, 0),
                objectNull(POS, true), objectNull(ROCK, true), distance(POS, ROCK, 5, 0),
                distance(PARENT, POS, 2, radius)));
        rules(registering).addAll(2, tagged);
        var tagPhase = new Waz.Skill.SkillPhase();
        scalar(tagPhase, 1, markerBit + 1);
        follow(tagPhase);
        rules(tagPhase).add(change(0, LIFE, 6, unconditional()));
        appendPhase(sampler, tagPhase);

        var turn = term(List.of(2, 8, 9), List.of(), List.of(MINE, 0), List.of(), 0);
        var stillLaser = term(List.of(2, 1, 13), List.of(group, id), List.of(PARENT, 0), List.of(), 0);
        var leftLaser = copy(stillLaser, BsdxInfoCollection.class);
        leftLaser.setInt2(1);
        for (int phaseIndex = 5; phaseIndex < normalSamplerPhases; phaseIndex++) {
            var phase = sampler.getPhasesInfo().get(phaseIndex);
            follow(phase);
            rules(phase).add(1, change(0, LIFE, wait, turn, scalarCondition(MINE, 3, markerBit), stillLaser));
        }
        var waiting = new Waz.Skill.SkillPhase();
        follow(waiting);
        var receive = rules(waiting);
        receive.add(change(0, LIFE, -1, objectNull(PARENT, false)));
        receive.add(change(0, LIFE, holding + 1, leftLaser));
        receive.add(change(0, LIFE, shoot, scalarCondition(PARENT, 4, -1), objectNull(POS, true)));
        receive.add(change(0, LIFE, fallback, scalarCondition(PARENT, 4, -1)));
        receive.add(change(LIFE, LIFE, -1, unconditional()));
        appendPhase(sampler, waiting);
        for (boolean valid : List.of(true, false)) {
            var launch = new Waz.Skill.SkillPhase();
            follow(launch);
            unit(launch, 48).getSkillInfoObjectList().add(rootShot(beamShot, group, privateBeam, valid));
            // Native DX can take a 0f transition before updating its only 0f Effect.
            rules(launch).add(change(1, 1, holding, unconditional()));
            appendPhase(sampler, launch);
        }
        var held = new Waz.Skill.SkillPhase();
        follow(held);
        rules(held).add(change(0, LIFE, -1, objectNull(PARENT, false)));
        rules(held).add(change(0, LIFE, holding + 1, leftLaser));
        rules(held).add(change(0, LIFE, wait, scalarCondition(PARENT, 3, 0)));
        rules(held).add(change(LIFE, LIFE, -1, unconditional()));
        appendPhase(sampler, held);
        // Several assigned beams may still be flying. Keep their common target marker through the 57f steering window.
        var tail = new Waz.Skill.SkillPhase();
        follow(tail);
        rules(tail).add(change(0, 58, -1, objectNull(PARENT, false)));
        rules(tail).add(change(58, 58, -1, unconditional()));
        appendPhase(sampler, tail);

        int firstEntry = caller.getSkillSuffixList().size(), secondEntry = firstEntry + 1, repeatEntry = firstEntry + 2;
        var first = copy(fire, Waz.Skill.SkillPhase.class);
        dest(at(rules(first), 0), secondEntry);
        dest(at(rules(first), 1), 3);
        appendPhase(caller, first);
        var second = copy(fire, Waz.Skill.SkillPhase.class);
        unit(second, 48).getSkillInfoObjectList().removeIf(x -> x instanceof CEventEffect e && e.getInt1() == 1);
        // Each negative-counter phase requests one shot from the existing marker; the next ordinary phase resets it.
        scalar(second, 1, -markerBit);
        var repeat = at(rules(second), 0);
        repeat.setFlag(2);
        repeat.setBsdxInfoCollectionList1(new ArrayList<>(List.of(
                scalarCondition(MINE, 5, 1 - markerBit), objectNull(ROCK, true))));
        dest(repeat, repeatEntry);
        rules(second).add(1, change(1, 1, 3, scalarCondition(MINE, 0, 1 - markerBit)));
        dest(at(rules(second), 2), 3);
        appendPhase(caller, second);
        var repeated = copy(fire, Waz.Skill.SkillPhase.class);
        scalar(repeated, 1, markerBit - 2);
        dest(at(rules(repeated), 0), secondEntry);
        dest(at(rules(repeated), 1), 3);
        appendPhase(caller, repeated);

        var release = rules(charge);
        var alternative = new ArrayList<SkillInfoObject>();
        Map<Integer, Integer> entries = new HashMap<>();
        for (var event : release) {
            var route = (CEventChange)event;
            int count = tagCount(route);
            if (count < 2) continue;
            int normalEntry = route.getBsdxInfoCollectionList2().get(0).getParamList().get(0);
            Integer entry = entries.get(count);
            if (entry == null) {
                var preparation = copy(caller.getPhasesInfo().get(normalEntry), Waz.Skill.SkillPhase.class);
                dest(at(rules(preparation), 1), firstEntry);
                entry = caller.getSkillSuffixList().size();
                appendPhase(caller, preparation);
                entries.put(count, entry);
            }
            var markedRoute = copy(route, CEventChange.class);
            markedRoute.getBsdxInfoCollectionList1().stream()
                    .filter(t -> t.getTypeList().equals(List.of(2, 0, 0, 0)) && t.getIntList3().equals(List.of(LAST, 0)))
                    .findFirst().orElseThrow().setParamList(new ArrayList<>(List.of(markerBit + count)));
            dest(markedRoute, entry);
            alternative.add(markedRoute);
        }
        release.addAll(0, alternative);
        var updated = new ArrayList<>(target.getSkillList());
        updated.set(id, caller);
        updated.set(samplerId, sampler);
        if (installedBeamIndex < 0) updated.add(beam);
        else updated.set(installedBeamIndex, beam);
        target.setSkillList(updated);
    }

    private record CollectorBasis(Waz.Skill caller, Waz.Skill sampler) { }

    /** Undo only the known one-secondary additions, preserving every external skill index. */
    private static CollectorBasis restoreOneShotBasis(Waz.Skill oldCaller, Waz.Skill oldSampler,
                                                       int group, int beam, int samples, int markerBit) {
        if (samples < 3 || oldSampler.getPhasesInfo().size() != samples * 2 + 6
                || oldCaller.getPhasesInfo().size() != samples * 2 + 5)
            throw new IllegalStateException("Unsupported installed Sou homing target graph");
        long bindings = oldSampler.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .filter(u -> u.getUnitQuantity() == 48).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventEffect.class::cast).map(SouHomingLaserLockFixer::reference)
                .filter(ref -> ref.getWazFileNo() == group && ref.getWazSequenceNo() == beam).count();
        if (bindings != 1) throw new IllegalStateException("The installed homing relay has lost its assigned beam");
        var caller = copy(oldCaller, Waz.Skill.class);
        var sampler = copy(oldSampler, Waz.Skill.class);
        var charge = caller.getPhasesInfo().get(0);
        rules(charge).removeIf(e -> tagCount((CEventChange)e) >= markerBit);
        var emitter = (CEventEffect)unit(charge, 48).getSkillInfoObjectList().get(0);
        int effects = emitter.getCeventEffectUnitList().size();
        emitter.getCeventEffectUnitList().removeIf(u -> List.of(7, 8, 9, 10).contains(u.getUnitSlotNum()));
        if (effects - emitter.getCeventEffectUnitList().size() != 4)
            throw new IllegalStateException("The installed homing collector offset is incomplete");
        int samplerPhases = samples * 2 + 1;
        for (int phase = 0; phase < samplerPhases; phase++) {
            var current = sampler.getPhasesInfo().get(phase);
            current.getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 11);
            if (phase == 4 || phase >= 5) {
                int destination = phase == 4 ? samplerPhases : samplerPhases + 1;
                var rules = rules(current);
                int before = rules.size();
                rules.removeIf(e -> {
                    var route = ((CEventChange)e).getBsdxInfoCollectionList2().get(0);
                    return route.getTypeList().equals(List.of(0, 1)) && route.getParamList().equals(List.of(destination));
                });
                if (before - rules.size() != (phase == 4 ? 3 : 1))
                    throw new IllegalStateException("The installed homing collector routes are incomplete");
            }
        }
        truncate(caller, samples + 4);
        truncate(sampler, samplerPhases);
        return new CollectorBasis(caller, sampler);
    }

    private static void truncate(Waz.Skill skill, int phases) {
        skill.setPhasesInfo(new ArrayList<>(skill.getPhasesInfo().subList(0, phases)));
        skill.setSkillSuffixList(new ArrayList<>(skill.getSkillSuffixList().subList(0, phases)));
        skill.setPhaseQuantity(phases);
    }

    private static void retainLaunchFrame(Waz target, Waz.Skill installedSampler, int group, int beam,
                                          CEventWazaSelect publicBeam) {
        var copy = copy(installedSampler, Waz.Skill.class);
        // The installed rotation ends with the assigned relay, fallback relay, marker hold, and cleanup.
        int firstRelay = copy.getPhasesInfo().size() - 4;
        int hold = firstRelay + 2;
        boolean changed = false;
        for (int index = firstRelay; index < hold; index++) {
            var phase = copy.getPhasesInfo().get(index);
            int expectedGroup = index == firstRelay ? group : publicBeam.getWazFileNo();
            int expectedSkill = index == firstRelay ? beam : publicBeam.getWazSequenceNo();
            var launches = unit(phase, 48).getSkillInfoObjectList().stream()
                    .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                    .filter(effect -> effect.getInt1() == 1)
                    .filter(effect -> {
                        var ref = reference(effect);
                        return ref.getWazFileNo() == expectedGroup && ref.getWazSequenceNo() == expectedSkill;
                    }).toList();
            if (launches.size() != 1) throw new IllegalStateException("Expected one bound beam in each homing relay");
            var effect = launches.get(0);
            var exits = routes(phase).stream()
                    .filter(exit -> exit.getBsdxInfoCollectionList1().size() == 1
                            && exit.getBsdxInfoCollectionList1().get(0).getTypeList().equals(List.of(0))).toList();
            if (exits.size() != 1) throw new IllegalStateException("Expected one unconditional exit from the homing relay");
            var exit = exits.get(0);
            // DX can leave the phase before processing that frame's emission. Preserve the authored firing window.
            if (exit.getStartFrame() <= effect.getEndFrame()) {
                int firstExitFrame = Math.addExact(effect.getEndFrame(), 1);
                exit.setStartFrame(firstExitFrame);
                exit.setEndFrame(Math.max(exit.getEndFrame(), firstExitFrame));
                changed = true;
            }
        }
        if (changed) {
            var updated = new ArrayList<>(target.getSkillList());
            updated.set(updated.indexOf(installedSampler), copy);
            target.setSkillList(updated);
        }
    }
    private static <T> T copy(T value, Class<T> type) {
        return JSON.convertValue(value, type);
    }

    private static CEventTerm pos(int selector, int start, int end) {
        var event = new CEventTerm(5);
        event.setStartFrame(start); event.setEndFrame(end);
        var value = term(selector < 0 ? List.of(0) : List.of(1), List.of(),
                selector < 0 ? List.of() : List.of(selector, 0), List.of(), 0);
        value.setInt1(20);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(value)));
        return event;
    }

    private static CEventTerm angle(int from, int to) {
        var event = new CEventTerm(9);
        event.setStartFrame(0); event.setEndFrame(0);
        var value = term(List.of(1), List.of(), List.of(from, 0), List.of(to, 0), 0);
        value.setInt1(18);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(value)));
        return event;
    }

    private static CEventValRandom offset(int value) {
        var event = new CEventValRandom(3);
        event.setStartFrame(0); event.setEndFrame(0);
        event.setInt1(0); event.setInt2(value); event.setInt3(0);
        event.setInt4(0); event.setInt5(value); event.setInt6(0);
        return event;
    }

    private static BsdxInfoCollection distance(int from, int to, int comparison, int value) {
        return term(List.of(2, 3, 6, comparison), List.of(value), List.of(from, 0), List.of(to, 0), 0);
    }

    private static void taggedRules(List<SkillInfoObject> output, int entry, int radius,
                                    List<BsdxInfoCollection> prefix) {
        for (var heights : List.of(
                List.of(heightRange(PARENT, 0, radius), heightRange(POS, 0, radius)),
                List.of(heightRange(PARENT, 0, 0), heightRange(POS, -radius, radius)),
                List.of(heightRange(POS, 0, 0), heightRange(PARENT, -radius, radius)))) {
            var conditions = new ArrayList<>(prefix);
            conditions.addAll(heights);
            output.add(change(0, LIFE, entry, conditions.toArray(BsdxInfoCollection[]::new)));
        }
    }

    private static List<SkillInfoObject> rules(Waz.Skill.SkillPhase phase) {
        return unit(phase, 71).getSkillInfoObjectList();
    }

    private static CEventChange at(List<SkillInfoObject> rules, int index) {
        return (CEventChange)rules.get(index);
    }

    private static void dest(CEventChange event, int entry) {
        event.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(entry))));
    }

    private static void follow(Waz.Skill.SkillPhase phase) {
        unit(phase, 11).setSkillInfoObjectList(new ArrayList<>(List.of(pos(-1, 0, LIFE))));
    }

    private static CEventEffect rootShot(CEventEffect original, int group, int skill, boolean marked) {
        var shot = copy(original, CEventEffect.class);
        // The marker follows the enemy; the shot keeps Sou's original launch origin and sprite arc.
        for (var sub : shot.getCeventEffectUnitList()) {
            if (sub.getUnitSlotNum() == 7 || sub.getUnitSlotNum() == 28) {
                var value = ((CEventTerm)sub.getData()).getBsdxInfoCollectionList().get(0);
                value.getIntList3().set(0, PARENT);
            }
            if (marked && sub.getUnitSlotNum() == 3) {
                var ref = (CEventWazaSelect)sub.getData();
                ref.setWazFileNo(group); ref.setWazSequenceNo(skill);
            }
        }
        return shot;
    }

    private static int tagCount(CEventChange event) {
        return event.getBsdxInfoCollectionList1().stream()
                .filter(t -> t.getTypeList().equals(List.of(2, 0, 0, 0)) && t.getIntList3().equals(List.of(LAST, 0)))
                .mapToInt(t -> t.getParamList().get(0)).findFirst().orElse(-1);
    }
}
