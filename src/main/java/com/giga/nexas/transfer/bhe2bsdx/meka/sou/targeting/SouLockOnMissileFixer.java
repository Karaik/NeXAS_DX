package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLock;
import com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockSampling.*;

/** Rebuild the three lock-on sights from their BHE acquisition events and the already rebound missile. */
public final class SouLockOnMissileFixer {
    private static final String PREFIX = "DX_SOU_LMISSILE_";
    private static final String SHOT = PREFIX + "SHOT", MARK = PREFIX + "MARK";
    private static final int SELF = 0, ROCK = 1, PARENT = 2, ROOT = 3, ENEMY = 7, POS = 10, LAST = 14;
    // Allow the collector and its ticket markers to receive the release signal on subsequent native updates.
    private static final int RELEASE_GRACE = 5, SHOT_LIFE = 185;
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouLockOnMissileFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        var bundle = context.getConvertedBundle();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama02.waz");
        var plan = bundle.getCommonProjectileAppendPlan();
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        Waz host = file(context.getBaseline().getWazByFileName(), plan.getSourceWazIndexToTargetFileName().get(sourceGroup));
        var raw = file(bundle.getRawSourceBundle().getCommonProjectileWazByFileName(), "tama02.waz");
        int mainGroup = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        install(context.getReboundWaz(), mainGroup, host, hostGroup, raw);
        int count = context.getReboundWaz().getSkillList().size();
        context.getBaseline().getWazaGroupGrp().getWazaList().get(mainGroup).setParam(count);
        context.getGrpAppendPlan().getTargetWazSkillCountByGroupIndex().put(mainGroup, count);
    }

    private static <T> T file(Map<String, T> files, String name) {
        return files.entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElseThrow();
    }

    record Sample(int frame, int radius) { }

    private static List<Sample> samples(com.giga.nexas.dto.bhe.waz.Waz.Skill source, int cutoff) {
        var units = source.getPhasesInfo().get(0).getSkillUnitCollection();
        var area = (CEventMultiLockStartEnd) units.stream().filter(u -> u.getUnitQuantity() == 66)
                .findFirst().orElseThrow().getSkillInfoObjectList().get(0);
        var locks = units.stream().filter(u -> u.getUnitQuantity() == 67).findFirst().orElseThrow();
        var first = (CEventMultiLock) locks.getSkillInfoObjectList().get(0);
        var repeat = locks.getSkillInfoUnknownList().get(0);
        int interval = repeat.getEndFrame() - repeat.getStartFrame() + 1;
        if (area.getInt1() != 0 || first.getInt2() != 2 || first.getInt3() != 1
                || interval < 3 || !Objects.equals(repeat.getStartFrame(), first.getStartFrame()))
            throw new IllegalStateException("Unsupported lock-on missile sampling data");
        List<Sample> result = new ArrayList<>();
        for (int frame = first.getStartFrame(); frame <= cutoff; frame += interval) {
            int radius = area.getInt3() + (frame - area.getStartFrame()) * area.getInt2() / 10;
            result.add(new Sample(frame, Math.min(radius, area.getInt4())));
        }
        return result;
    }

    static void install(Waz main, int mainGroup, Waz host, int hostGroup, com.giga.nexas.dto.bhe.waz.Waz raw) {
        var originals = main.getSkillList();
        var callers = List.of(named(main, "L_MISSILE01"), named(main, "L_MISSILE02"), named(main, "L_MISSILE03"));
        var installed = originals.stream().filter(Objects::nonNull).filter(s -> s.getSkillNameEnglish() != null
                && s.getSkillNameEnglish().startsWith(PREFIX)).toList();
        if (!installed.isEmpty()) {
            if (installed.size() != 8) throw new IllegalStateException("Incomplete Sou lock-on missile helpers");
            int marker = originals.indexOf(named(main, MARK)), shot = originals.indexOf(named(main, SHOT));
            var upgraded = new ArrayList<>(originals);
            for (int i = 0; i < callers.size(); i++) {
                var sight = named(main, PREFIX + "SIGHT" + (i + 1));
                var collector = named(main, PREFIX + "COUNT" + (i + 1));
                requireBinding(effect(callers.get(i), 0), mainGroup, originals.indexOf(sight));
                requireBinding(effect(sight, 0), mainGroup, originals.indexOf(collector));
                requireBinding(effect(collector, 1), mainGroup, marker);
                var acquisition = collector.getPhasesInfo().get(0);
                if (acquisition.getSkillUnitCollection().stream().noneMatch(u -> u.getUnitQuantity() == 11)) {
                    var newSight = copy(sight, Waz.Skill.class);
                    var offsets = effect(newSight, 0).getCeventEffectUnitList();
                    int before = offsets.size();
                    offsets.removeIf(u -> List.of(8, 9, 10).contains(u.getUnitSlotNum()));
                    if (before - offsets.size() != 3) throw new IllegalStateException("Unknown installed sight origin");
                    var newCollector = copy(collector, Waz.Skill.class);
                    followSight(newCollector, releaseLifetime(newSight));
                    upgraded.set(originals.indexOf(sight), newSight);
                    upgraded.set(originals.indexOf(collector), newCollector);
                }
            }
            requireBinding(effect(named(main, MARK), named(main, MARK).getPhasesInfo().size() - 2), mainGroup, shot);
            if (!originals.equals(upgraded)) main.setSkillList(upgraded);
            return;
        }

        var updated = new ArrayList<>(originals);
        var helpers = new ArrayList<Waz.Skill>();
        var schedules = new ArrayList<List<Sample>>();
        int longestSightLife = 0;
        CEventEffect launchTemplate = null;
        Waz.Skill publicMissile = null;
        int first = originals.size(), markerId = first + 6, missileId = first + 7;
        for (int i = 0; i < callers.size(); i++) {
            int level = i + 1;
            var oldCaller = callers.get(i);
            var caller = copy(oldCaller, Waz.Skill.class);
            var sightRef = reference(effect(caller, 0));
            var publicSight = host.getSkillList().get(sightRef.getWazSequenceNo());
            String label = "◆蒼：ロックオン照準Lv" + level;
            if (sightRef.getWazFileNo() != hostGroup || !label.equals(publicSight.getSkillNameJapanese()))
                throw new IllegalStateException("Sou missile does not select its rebound level " + level + " sight");
            var sourceSight = raw.getSkillList().stream().filter(s -> label.equals(s.getSkillNameJapanese())).findFirst().orElseThrow();
            var sight = copy(publicSight, Waz.Skill.class);
            var sightRules = rules(sight.getPhasesInfo().get(0));
            // Conversion erased BHE's empty-lock predicate. Identify that END and the normal NEXT
            // by their operands, so additional conditional cancels and authored timings survive.
            var noLocks = unconditionalRoute(sightRules, List.of(0, 2));
            var startFire = unconditionalRoute(sightRules, List.of(0, 0));
            if (startFire.getStartFrame() < noLocks.getStartFrame()
                    || (startFire.getStartFrame().equals(noLocks.getStartFrame())
                        && sightRules.indexOf(startFire) < sightRules.indexOf(noLocks)))
                throw new IllegalStateException("Sou missile fire precedes the empty-lock decision");
            int sightLife = Math.addExact(startFire.getStartFrame(), RELEASE_GRACE);
            longestSightLife = Math.max(longestSightLife, sightLife);
            var schedule = samples(sourceSight, noLocks.getStartFrame());
            schedules.add(schedule);
            var shot = effect(publicSight, 1);
            var shotRef = reference(shot);
            var actual = host.getSkillList().get(shotRef.getWazSequenceNo());
            if (shotRef.getWazFileNo() != hostGroup || !"◆蒼：ロックオンミサイル".equals(actual.getSkillNameJapanese())
                    || (publicMissile != null && publicMissile != actual))
                throw new IllegalStateException("Sou sight lost its rebound missile");
            publicMissile = actual;
            launchTemplate = shot;
            int sightId = first + 2 * i;
            sightRef.setWazFileNo(mainGroup);
            sightRef.setWazSequenceNo(sightId);
            updated.set(originals.indexOf(oldCaller), caller);
            sight.setSkillNameEnglish(PREFIX + "SIGHT" + level);
            var counter = emitSampler(mainGroup, sightId + 1);
            effectUnit(counter, 7, position(SELF, 0, 0));
            unit(sight.getPhasesInfo().get(0), 48).getSkillInfoObjectList().add(counter);
            noLocks.setBsdxInfoCollectionList1(new ArrayList<>(List.of(scalarCondition(LAST, 2, 0))));
            var fire = sight.getPhasesInfo().get(1);
            scalar(fire, 0, -1);
            // Registrations independently retain their target until this release signal and their own missile's end.
            unit(fire, 48).getSkillInfoObjectList().clear();
            unit(fire, 48).getSkillInfoUnknownList().clear();
            rules(fire).clear();
            rules(fire).add(change(schedule.size() + 6, schedule.size() + 6, -1, unconditional()));
            helpers.add(sight);
            helpers.add(collector(level, schedule, mainGroup, markerId, sightLife));
        }
        int maxShots = schedules.stream().mapToInt(List::size).max().orElseThrow();
        helpers.add(marker(mainGroup, missileId, launchTemplate, maxShots, longestSightLife));
        helpers.add(assignedMissile(publicMissile));
        updated.addAll(helpers);
        main.setSkillList(updated);
    }

    private static CEventChange unconditionalRoute(List<SkillInfoObject> changes, List<Integer> destination) {
        var matches = changes.stream().filter(CEventChange.class::isInstance).map(CEventChange.class::cast)
                .filter(route -> route.getBsdxInfoCollectionList1().size() == 1
                        && route.getBsdxInfoCollectionList1().get(0).getTypeList().equals(List.of(0))
                        && route.getBsdxInfoCollectionList1().get(0).getInt2() == 0
                        && route.getBsdxInfoCollectionList2().size() == 1
                        && route.getBsdxInfoCollectionList2().get(0).getTypeList().equals(destination)).toList();
        if (matches.size() != 1) throw new IllegalStateException("Ambiguous lock-on sight route: " + destination);
        return matches.get(0);
    }

    private static int releaseLifetime(Waz.Skill sight) {
        var fire = unconditionalRoute(rules(sight.getPhasesInfo().get(0)), List.of(0, 0));
        return Math.addExact(fire.getStartFrame(), RELEASE_GRACE);
    }

    private static Waz.Skill collector(int level, List<Sample> samples, int group, int markerId, int sightLife) {
        Waz.Skill skill = new Waz.Skill();
        skill.setSkillNameEnglish(PREFIX + "COUNT" + level);
        skill.setSkillNameJapanese("蒼：ミサイル照準記録" + level);
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            int waiting = i * 3, next = waiting + 3;
            var watch = phase(skill);
            if (i == 0) scalar(watch, 0, 0);
            var routes = rules(watch);
            routes.add(change(0, sightLife, -1, objectNull(PARENT, false)));
            routes.add(change(0, sightLife, samples.size() * 3 + 1, scalarCondition(PARENT, 4, 0)));
            int first = i % 2 == 0 ? ROCK : ENEMY;
            int second = first == ROCK ? ENEMY : ROCK;
            register(routes, sample.frame(), sample.radius(), first, waiting + 1, sightLife);
            register(routes, sample.frame() + 1, sample.radius(), second, waiting + 2, sightLife);
            routes.add(change(0, sightLife, next, clock(sample.frame() + 1, 5)));
            for (int victim : List.of(first, second)) {
                var record = phase(skill);
                scalar(record, 1, 1);
                var shot = emitSampler(group, markerId);
                effectUnit(shot, 7, position(victim, 0, 0));
                unit(record, 48).getSkillInfoObjectList().add(shot);
                rules(record).add(change(1, 1, next, unconditional()));
            }
        }
        var untilRelease = phase(skill);
        int release = skill.getPhasesInfo().size();
        rules(untilRelease).add(change(0, sightLife, -1, objectNull(PARENT, false)));
        rules(untilRelease).add(change(0, sightLife, release, scalarCondition(PARENT, 4, 0)));
        rules(untilRelease).add(change(sightLife, sightLife, -1, unconditional()));
        var released = phase(skill);
        scalar(released, 0, -1);
        rules(released).add(change(samples.size() + 4, samples.size() + 4, -1, unconditional()));
        followSight(skill, sightLife);
        return skill;
    }

    private static void followSight(Waz.Skill collector, int sightLife) {
        // The sight travels 500 units before the first registration. ENEMY resolves from the collecting object.
        for (var phase : collector.getPhasesInfo()) {
            unit(phase, 11).getSkillInfoObjectList().add(position(PARENT, 0, sightLife));
        }
    }

    private static void register(List<SkillInfoObject> routes, int frame, int radius, int object, int entry, int sightLife) {
        var distance = term(List.of(2, 3, 6, 2), List.of(radius), List.of(PARENT, 0), List.of(object, 0), 0);
        for (var heights : List.of(
                List.of(heightRange(PARENT, 0, radius), heightRange(object, 0, radius)),
                List.of(heightRange(PARENT, 0, 0), heightRange(object, -radius, radius)),
                List.of(heightRange(object, 0, 0), heightRange(PARENT, -radius, radius)))) {
            routes.add(change(0, sightLife, entry, clock(frame, 0), objectNull(object, true), distance,
                    heights.get(0), heights.get(1)));
        }
    }

    private static Waz.Skill marker(int group, int missile, CEventEffect sourceShot, int maximum, int sightLife) {
        Waz.Skill skill = new Waz.Skill();
        skill.setSkillNameEnglish(MARK);
        skill.setSkillNameJapanese("蒼：ミサイル標的");
        var capture = phase(skill);
        unit(capture, 11).getSkillInfoObjectList().add(position(ENEMY, 0, 0));
        int launch = maximum * 2 + 1;
        for (int rank = 1; rank <= maximum; rank++) {
            int wait = rank * 2 - 1;
            rules(capture).add(change(1, 3, wait, scalarCondition(PARENT, 0, rank), objectNull(POS, true)));
            var pending = phase(skill);
            follow(pending, Math.max(sightLife, SHOT_LIFE));
            rules(pending).add(change(0, sightLife, -1, objectNull(PARENT, false)));
            rules(pending).add(change(0, sightLife, -1, objectNull(POS, false)));
            rules(pending).add(change(0, sightLife, wait + 1, scalarCondition(PARENT, 4, 0)));
            rules(pending).add(change(sightLife, sightLife, -1, unconditional()));
            var delay = phase(skill);
            follow(delay, Math.max(rank, SHOT_LIFE));
            rules(delay).add(change(rank - 1, rank - 1, launch, objectNull(POS, true)));
            rules(delay).add(change(rank, rank, -1, unconditional()));
        }
        rules(capture).add(change(4, 4, -1, unconditional()));
        var firing = phase(skill);
        follow(firing, SHOT_LIFE);
        var shot = copy(sourceShot, CEventEffect.class);
        shot.setInt3(shot.getInt3() & ~32); // native DX has no BHE multi-lock queue to consume
        reference(shot).setWazFileNo(group);
        reference(shot).setWazSequenceNo(missile);
        for (int index : List.of(22, 28)) {
            var direction = ((CEventTerm) shot.getCeventEffectUnitList().stream()
                    .filter(u -> u.getUnitSlotNum() == index).findFirst().orElseThrow().getData()).getBsdxInfoCollectionList().get(0);
            direction.setIntList3(new ArrayList<>(List.of(ROOT, 0)));
            direction.setIntList4(new ArrayList<>(List.of(SELF, 0)));
        }
        unit(firing, 48).getSkillInfoObjectList().add(shot);
        rules(firing).add(change(1, 1, launch + 1, unconditional()));
        var tail = phase(skill);
        follow(tail, SHOT_LIFE);
        rules(tail).add(change(0, SHOT_LIFE, -1, objectNull(LAST, false)));
        rules(tail).add(change(SHOT_LIFE, SHOT_LIFE, -1, unconditional()));
        return skill;
    }

    /** 复用已重绑的三级照准入口，不能把 BHE 的源弹体组号带进 DX。 */
    static CEventEffect copySight(Waz main, int group, int frame) {
        var sight = named(main, PREFIX + "SIGHT3");
        var launch = effect(named(main, "L_MISSILE03"), 0);
        requireBinding(launch, group, main.getSkillList().indexOf(sight));
        var result = copy(launch, CEventEffect.class);
        result.setStartFrame(frame);
        result.setEndFrame(frame);
        return result;
    }

    static boolean sameSight(SkillInfoObject actual, CEventEffect expected) {
        if (!(actual instanceof CEventEffect effect)) return false;
        var a = reference(effect);
        var b = reference(expected);
        return effect.getStartFrame().equals(expected.getStartFrame())
                && effect.getEndFrame().equals(expected.getEndFrame())
                && a.getWazFileNo().equals(b.getWazFileNo()) && a.getWazSequenceNo().equals(b.getWazSequenceNo());
    }

    private static Waz.Skill assignedMissile(Waz.Skill original) {
        var result = copy(original, Waz.Skill.class);
        result.setSkillNameEnglish(SHOT);
        result.setSkillNameJapanese("蒼：ロックオンミサイル・追尾");
        for (int block : List.of(0, 1, 2)) {
            var phase = result.getPhasesInfo().get(block);
            for (var event : unit(phase, 20).getSkillInfoObjectList()) ((CEventHeight) event).setInt1(1);
            for (var event : unit(phase, 15).getSkillInfoObjectList()) {
                var aim = ((CEventTerm) event).getBsdxInfoCollectionList().get(0);
                if (!aim.getIntList4().equals(List.of(ROCK, 0))) throw new IllegalStateException("Unknown missile steering");
                aim.setIntList4(new ArrayList<>(List.of(PARENT, 0)));
            }
            rules(phase).stream().map(CEventChange.class::cast).flatMap(e -> e.getBsdxInfoCollectionList1().stream())
                    .filter(t -> t.getTypeList().equals(List.of(2, 3, 7, 2)) && t.getIntList4().equals(List.of(ROCK, 0)))
                    .forEach(t -> t.setIntList4(new ArrayList<>(List.of(PARENT, 0))));
        }
        return result;
    }

    private static void follow(Waz.Skill.SkillPhase phase, int throughFrame) {
        unit(phase, 11).getSkillInfoObjectList().add(position(-1, 0, throughFrame));
    }

    private static CEventTerm position(int selector, int start, int end) {
        var event = new CEventTerm(5);
        event.setStartFrame(start);
        event.setEndFrame(end);
        var operand = selector < 0 ? term(List.of(0), List.of(), List.of(), List.of(), 0)
                : term(List.of(1), List.of(), List.of(selector, 0), List.of(), 0);
        operand.setInt1(20);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(operand)));
        return event;
    }

    private static Waz.Skill named(Waz file, String name) {
        var matches = file.getSkillList().stream().filter(Objects::nonNull).filter(s -> name.equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw new IllegalStateException("Expected one " + name);
        return matches.get(0);
    }

    private static Waz.Skill.SkillPhase phase(Waz.Skill skill) {
        var phase = new Waz.Skill.SkillPhase();
        appendPhase(skill, phase);
        return phase;
    }

    private static List<SkillInfoObject> rules(Waz.Skill.SkillPhase phase) {
        return unit(phase, 71).getSkillInfoObjectList();
    }

    private static CEventEffect effect(Waz.Skill skill, int phase) {
        return (CEventEffect) unit(skill.getPhasesInfo().get(phase), 48).getSkillInfoObjectList().get(0);
    }

    private static CEventWazaSelect reference(CEventEffect effect) {
        return (CEventWazaSelect) effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .findFirst().orElseThrow().getData();
    }

    private static void requireBinding(CEventEffect effect, int group, int skill) {
        var binding = reference(effect);
        if (binding.getWazFileNo() != group || binding.getWazSequenceNo() != skill)
            throw new IllegalStateException("Misbound Sou lock-on missile helper");
    }

    private static <T> T copy(T value, Class<T> type) {
        return JSON.convertValue(value, type);
    }
}
