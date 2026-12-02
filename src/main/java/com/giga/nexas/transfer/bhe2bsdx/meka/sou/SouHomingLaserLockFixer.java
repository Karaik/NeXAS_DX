package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLock;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouLockSampling.*;

/** Restore the equipped Homing Laser's finite volley for a selected enemy inside the growing lock area. */
final class SouHomingLaserLockFixer {
    private static final String LASER = "H_LASER03";
    private static final String SAMPLER = "DX_SOU_HOMING_LASER_LOCKS";
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouHomingLaserLockFixer() { }

    static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        var source = context.getConvertedBundle().getRawSourceBundle().getWazByFileName().entrySet().stream()
                .filter(e -> "sou.waz".equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue();
        int group = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        Waz target = context.getReboundWaz();
        install(target, source, group);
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
}
