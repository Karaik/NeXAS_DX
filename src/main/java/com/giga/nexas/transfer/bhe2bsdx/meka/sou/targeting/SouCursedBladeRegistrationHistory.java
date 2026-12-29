package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockSampling.*;

/** Retain the equipped Lv3's six sampled registrations for its saved primary and one secondary identity. */
final class SouCursedBladeRegistrationHistory {
    private static final String CALLER = "JUSOUTOU03";
    private static final String CALLER_JAPANESE = "呪装刀Lv3";
    private static final String SAMPLER = "DX_SOU_CURSED_GROUND_JUSOUTOU03";
    private static final int CAPACITY = 6;

    // Term.grp OBJECT selectors. Position expressions use OBJECTPOS, whose LASTTAMA index is 19.
    private static final int SELF = 0, ROCK = 1, PARENT = 2, SAVED_POSITION = 10, LAST_TAMA = 14;
    private static final int NEAREST_ENEMY_POSITION = 7, LAST_TAMA_POSITION = 19;
    private static final int PRIMARY = 0, SECONDARY = 1;

    private static final int POSITION = 11, MOVE = 14, SCALAR = 35, HIT = 41, EFFECT = 48, CHANGE = 71;
    private static final int CHARGE = 0, SLASH = 1, RECOVERY = 2;

    // One placement update precedes capture. Accepted records route on the next parent update.
    private static final int PLACEMENT_DELAY = 1, CARRY_DELAY = 1;
    private static final int FIRST_WAIT = 1;
    private static final int HOLD = FIRST_WAIT + CAPACITY;
    private static final int UNSUPPORTED = HOLD + 1;
    private static final int PRIMARY_A = UNSUPPORTED + 1;
    private static final int PRIMARY_B = PRIMARY_A + 1;
    private static final int SECONDARY_ANCHOR = PRIMARY_B + 1;
    private static final int FIRST_ACCEPTED = SECONDARY_ANCHOR + 1;

    // A leading one carries queue length; following bits are primary=0 and secondary=1. Zero is empty.
    private static final int LAST_CODE = (1 << (CAPACITY + 1)) - 1;
    private static final int QUEUE_COUNT = LAST_CODE - 1;
    private static final int HISTORY_PHASES = FIRST_ACCEPTED + QUEUE_COUNT;
    // The published last-target graph retains 3 original, 6 first-slash, 2 shared and 5 marked-start entries.
    private static final int LEGACY_CALLER_PHASES = 3 + CAPACITY + 2 + CAPACITY - 1;

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private record Sample(int frame, int radius) { }

    private SouCursedBladeRegistrationHistory() { }

    static boolean installed(Waz waz) {
        return named(waz, SAMPLER).getPhasesInfo().size() == HISTORY_PHASES;
    }

    static void install(Waz waz, int group) {
        Waz.Skill originalCaller = named(waz, CALLER);
        Waz.Skill originalSampler = named(waz, SAMPLER);
        int callerIndex = waz.getSkillList().indexOf(originalCaller);
        int samplerIndex = waz.getSkillList().indexOf(originalSampler);
        requireSamplerBinding(originalCaller, group, samplerIndex);

        if (installed(waz)) {
            validateHistory(originalCaller, originalSampler, group, callerIndex);
            return;
        }
        if (originalCaller.getPhasesInfo().size() != LEGACY_CALLER_PHASES
                || originalSampler.getPhasesInfo().size() != CAPACITY * 2 + 3) {
            throw new IllegalStateException("Sou63 last-target upgrade basis is incomplete");
        }

        Map<Integer, CEventChange> ordinary = ordinaryEntries(originalCaller);
        List<Sample> samples = readSourceSamples(originalSampler);
        int entryFrame = ordinary.values().stream().mapToInt(CEventChange::getStartFrame).min().orElseThrow();
        validateSamples(samples, entryFrame);
        int limit = Math.max(phaseLimit(originalSampler), Math.addExact(samples.get(CAPACITY - 1).frame(), 2));
        Waz.Skill sampler = buildSampler(originalSampler, samples, group, callerIndex, limit);
        int searchOffset = Math.toIntExact(samples.get(CAPACITY - 1).radius() * 2L / 3);

        Waz.Skill caller = copy(originalCaller, Waz.Skill.class);
        setSearchOffset(caller, searchOffset);
        Map<Integer, Integer> slashEntries = appendSlashQueues(caller);
        rewriteChargeEntries(caller, ordinary, slashEntries);
        var updated = new ArrayList<>(waz.getSkillList());
        updated.set(callerIndex, caller);
        updated.set(samplerIndex, sampler);
        waz.setSkillList(updated);
    }

    private static List<Sample> readSourceSamples(Waz.Skill sampler) {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < CAPACITY; i++) {
            int phase = i * 2;
            // The published graph's primary-range rejection carries this sample's actual clock and radius.
            var gate = changes(sampler.getPhasesInfo().get(phase)).stream()
                    .filter(e -> e.getBsdxInfoCollectionList1().stream()
                            .anyMatch(t -> primaryRange(t, 5)))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Sou63 sampling gate is missing"));
            var clock = gate.getBsdxInfoCollectionList1().stream()
                    .filter(t -> t.getTypeList().equals(List.of(2, 0, 1, 0))
                            && t.getIntList3().equals(List.of(PARENT, 0)))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Sou63 parent sampling clock is missing"));
            var radius = gate.getBsdxInfoCollectionList1().stream()
                    .filter(t -> primaryRange(t, 5)).findFirst().orElseThrow();
            if (clock.getParamList().size() != 1 || radius.getParamList().size() != 1)
                throw new IllegalStateException("Sou63 sampling parameters are incomplete");
            samples.add(new Sample(clock.getParamList().get(0), radius.getParamList().get(0)));
        }
        return samples;
    }

    private static boolean primaryRange(BsdxInfoCollection term, int comparison) {
        return term.getTypeList().equals(List.of(2, 3, 6, comparison))
                && term.getIntList3().equals(List.of(PARENT, 0))
                && term.getIntList4().equals(List.of(ROCK, 0));
    }

    private static void validateSamples(List<Sample> samples, int entryFrame) {
        int earliest = PLACEMENT_DELAY + CARRY_DELAY + 1;
        for (Sample sample : samples) {
            if (sample.radius() < 0 || sample.frame() < earliest || sample.frame() >= entryFrame)
                throw new IllegalStateException("Sou63 samples must follow placement/carry and finish before release");
            earliest = Math.addExact(sample.frame(), CARRY_DELAY + 1);
        }
    }

    private static int phaseLimit(Waz.Skill sampler) {
        return sampler.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .flatMap(u -> u.getSkillInfoObjectList().stream()).mapToInt(SkillInfoObject::getEndFrame)
                .max().orElseThrow();
    }

    private static Waz.Skill buildSampler(Waz.Skill previous, List<Sample> samples,
                                          int group, int caller, int limit) {
        Waz.Skill result = new Waz.Skill();
        result.setSkillNameEnglish(previous.getSkillNameEnglish());
        result.setSkillNameJapanese(previous.getSkillNameJapanese());

        var placement = new Waz.Skill.SkillPhase();
        scalar(placement, 0, 0);
        lifecycle(placement, group, caller, limit, true);
        rules(placement).add(change(PLACEMENT_DELAY, PLACEMENT_DELAY, FIRST_WAIT, unconditional()));
        appendPhase(result, placement);

        for (int i = 0; i < samples.size(); i++) {
            Sample sample = samples.get(i);
            var waiting = new Waz.Skill.SkillPhase();
            if (i == 0) {
                unit(waiting, POSITION).setSkillInfoObjectList(new ArrayList<>(List.of(
                        position(NEAREST_ENEMY_POSITION, 0, 0), position(-1, 1, limit))));
            } else follow(waiting, limit);
            lifecycle(waiting, group, caller, limit, true);
            rules(waiting).add(change(0, limit, UNSUPPORTED, clock(sample.frame() + CARRY_DELAY, 5)));
            for (int code : possibleHistories(i)) {
                int preferred = preferredTarget(code);
                addAdmission(waiting, sample, code, preferred, limit);
                addAdmission(waiting, sample, code, 1 - preferred, limit);
            }
            rules(waiting).add(change(0, limit, UNSUPPORTED, clock(sample.frame(), 0),
                    objectNull(ROCK, true), distance(PARENT, ROCK, 2, sample.radius()),
                    term(List.of(2, 3, 3, 1), List.of(0), List.of(PARENT, 0), List.of(), 0),
                    term(List.of(2, 3, 3, 1), List.of(0), List.of(ROCK, 0), List.of(), 0)));
            // Empty samples advance without appending: a later arrival cannot fill an earlier ticket.
            rules(waiting).add(change(0, limit, nextWait(i), clock(sample.frame() + CARRY_DELAY, 0)));
            appendPhase(result, waiting);
        }

        var held = new Waz.Skill.SkillPhase();
        follow(held, limit);
        lifecycle(held, group, caller, limit, true);
        rules(held).add(change(limit, limit, -1, unconditional()));
        appendPhase(result, held);

        var unsupported = new Waz.Skill.SkillPhase();
        scalar(unsupported, 0, -1);
        follow(unsupported, limit);
        lifecycle(unsupported, group, caller, limit, true);
        rules(unsupported).add(change(0, limit, HOLD, unconditional()));
        appendPhase(result, unsupported);

        for (int entry : List.of(PRIMARY_A, PRIMARY_B)) {
            var primary = new Waz.Skill.SkillPhase();
            // With no Pos event, Move directly supplies coordinates without replacing saved POS.
            unit(primary, MOVE).getSkillInfoObjectList().add(move(ROCK));
            lifecycle(primary, group, caller, limit, false);
            rules(primary).add(change(0, limit, SECONDARY_ANCHOR, scalarCondition(PARENT, 4, 0)));
            rules(primary).add(change(1, 1, entry == PRIMARY_A ? PRIMARY_B : PRIMARY_A, unconditional()));
            appendPhase(result, primary);
        }
        var secondary = new Waz.Skill.SkillPhase();
        follow(secondary, limit);
        unit(secondary, MOVE).getSkillInfoObjectList().add(move(-1));
        lifecycle(secondary, group, caller, limit, false);
        rules(secondary).add(change(0, limit, PRIMARY_A, scalarCondition(PARENT, 3, 0)));
        rules(secondary).add(change(limit, limit, -1, unconditional()));
        appendPhase(result, secondary);

        for (int code = 2; code <= LAST_CODE; code++) {
            var accepted = new Waz.Skill.SkillPhase();
            scalar(accepted, 0, code);
            follow(accepted, limit);
            lifecycle(accepted, group, caller, limit, true);
            for (int i = 0; i < samples.size(); i++) {
                rules(accepted).add(change(0, limit, nextWait(i), clock(samples.get(i).frame() + CARRY_DELAY, 0)));
            }
            // The entry writes its scalar now; native Change evaluates the carry on the following update.
            rules(accepted).add(change(CARRY_DELAY + 1, limit, UNSUPPORTED, unconditional()));
            appendPhase(result, accepted);
        }
        return result;
    }

    private static void addAdmission(Waz.Skill.SkillPhase phase, Sample sample, int code, int side, int limit) {
        int target = side == PRIMARY ? ROCK : SAVED_POSITION;
        int appended = code == 0 ? 2 + side : code * 2 + side;
        int entry = FIRST_ACCEPTED + appended - 2;
        var prefix = new ArrayList<>(List.of(clock(sample.frame(), 0), scalarCondition(SELF, 0, code),
                objectNull(target, true), distance(PARENT, target, 2, sample.radius())));
        if (side == SECONDARY) {
            prefix.add(objectNull(ROCK, true));
            // Native distance is the established deduplication approximation; coincident actors remain a limit.
            prefix.add(distance(SAVED_POSITION, ROCK, 5, 0));
        }
        int radius = sample.radius();
        for (var heights : List.of(
                List.of(heightRange(PARENT, 0, radius), heightRange(target, 0, radius)),
                List.of(heightRange(PARENT, 0, 0), heightRange(target, -radius, radius)),
                List.of(heightRange(target, 0, 0), heightRange(PARENT, -radius, radius)))) {
            var conditions = new ArrayList<>(prefix);
            conditions.addAll(heights);
            rules(phase).add(change(0, limit, entry, conditions.toArray(BsdxInfoCollection[]::new)));
        }
    }

    private static void lifecycle(Waz.Skill.SkillPhase phase, int group, int caller, int limit, boolean charging) {
        var active = term(List.of(2, 1, 13), List.of(group, caller), List.of(PARENT, 0), List.of(), 0);
        var left = copy(active, BsdxInfoCollection.class);
        left.setInt2(1);
        rules(phase).add(change(0, limit, -1, objectNull(PARENT, false)));
        rules(phase).add(change(0, limit, -1, left));
        if (charging) {
            var parentChanged = term(List.of(2, 8, 9), List.of(), List.of(SELF, 0), List.of(), 0);
            rules(phase).add(change(0, limit, SECONDARY_ANCHOR, parentChanged, scalarCondition(PARENT, 4, 0)));
            rules(phase).add(change(0, limit, PRIMARY_A, parentChanged, scalarCondition(PARENT, 3, 0)));
        }
    }

    private static Map<Integer, Integer> appendSlashQueues(Waz.Skill caller) {
        var original = caller.getPhasesInfo().get(SLASH);
        var hit = (CEventHit)requiredUnit(original, HIT).getSkillInfoObjectList().get(0);
        var direction = (CEventTerm)requiredUnit(original, 15).getSkillInfoObjectList().get(0);
        var repeat = changes(original).get(0); // SingleTargetFixer installs its finite-repeat gate first.
        int first = caller.getSkillSuffixList().size();
        Map<Integer, Integer> entries = new LinkedHashMap<>();
        for (int code = 2; code <= LAST_CODE; code++) entries.put(code, first + code - 2);

        for (int code = 2; code <= LAST_CODE; code++) {
            int count = historyLength(code);
            int side = (code >> (count - 1)) & 1;
            int tailBits = code & ((1 << (count - 1)) - 1);
            int tail = count == 1 ? 0 : (1 << (count - 1)) + tailBits;
            var slash = copy(original, Waz.Skill.SkillPhase.class);
            scalar(slash, 0, side == PRIMARY ? count - 1 : -count);
            unit(slash, 8).setSkillInfoObjectList(new ArrayList<>(List.of(angle(9, 0, hit.getEndFrame()))));
            unit(slash, 15).setSkillInfoObjectList(new ArrayList<>(List.of(
                    angle(10, direction.getStartFrame(), direction.getEndFrame()))));
            var routes = rules(slash);
            routes.remove(0);
            if (tail != 0) {
                routes.add(0, change(repeat.getStartFrame(), repeat.getEndFrame(), entries.get(tail), objectNull(ROCK, true)));
            }
            for (var event : routes) {
                var route = (CEventChange)event;
                if (route.getBsdxInfoCollectionList2().get(0).getTypeList().equals(List.of(0, 0))) {
                    route.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(RECOVERY))));
                }
            }
            appendPhase(caller, slash);
        }
        return entries;
    }

    private static void rewriteChargeEntries(Waz.Skill caller, Map<Integer, CEventChange> ordinary,
                                             Map<Integer, Integer> slashEntries) {
        var charge = rules(caller.getPhasesInfo().get(CHARGE));
        int insertion = IntStream.range(0, charge.size())
                .filter(i -> capturedCode((CEventChange)charge.get(i)) > 0).findFirst().orElseThrow();
        var replacement = new ArrayList<SkillInfoObject>();
        for (int code = 2; code <= LAST_CODE; code++) {
            var route = copy(ordinary.get(historyLength(code)), CEventChange.class);
            route.getBsdxInfoCollectionList1().stream().filter(SouCursedBladeRegistrationHistory::isCapturedCode)
                    .findFirst().orElseThrow().setParamList(new ArrayList<>(List.of(code)));
            if (hasSecondary(code)) {
                route.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination(slashEntries.get(code)))));
            }
            replacement.add(route);
        }
        charge.removeIf(e -> capturedCode((CEventChange)e) > 0);
        charge.addAll(insertion, replacement);
    }

    private static Map<Integer, CEventChange> ordinaryEntries(Waz.Skill caller) {
        Map<Integer, CEventChange> result = new LinkedHashMap<>();
        for (int count = 1; count <= CAPACITY; count++) {
            int code = count;
            var matches = changes(caller.getPhasesInfo().get(CHARGE)).stream()
                    .filter(e -> capturedCode(e) == code).toList();
            if (matches.size() != 1) throw new IllegalStateException("Sou63 original first-slash entry is ambiguous");
            result.put(count, matches.get(0));
        }
        return result;
    }

    private static void validateHistory(Waz.Skill caller, Waz.Skill sampler, int group, int callerIndex) {
        if (caller.getPhasesInfo().size() != LEGACY_CALLER_PHASES + QUEUE_COUNT
                || caller.getSkillSuffixList().size() != caller.getPhasesInfo().size()
                || sampler.getSkillSuffixList().size() != HISTORY_PHASES) {
            throw new IllegalStateException("Sou63 history graph is incomplete");
        }
        var codes = changes(caller.getPhasesInfo().get(CHARGE)).stream()
                .mapToInt(SouCursedBladeRegistrationHistory::capturedCode).filter(n -> n > 0).sorted().toArray();
        if (!Arrays.equals(codes, IntStream.rangeClosed(2, LAST_CODE).toArray())) {
            throw new IllegalStateException("Sou63 history release map is incomplete");
        }
        for (int phase = FIRST_ACCEPTED; phase < HISTORY_PHASES; phase++) {
            var current = sampler.getPhasesInfo().get(phase);
            var values = requiredUnit(current, SCALAR).getSkillInfoObjectList();
            int code = phase - FIRST_ACCEPTED + 2;
            if (values.size() != 1 || !(values.get(0) instanceof CEventVal value)
                    || value.getInt3() != 0 || value.getInt2() != code || value.getInt4() != code) {
                throw new IllegalStateException("Sou63 saved history code is inconsistent");
            }
            var gates = changes(current);
            if (gates.size() != 4 + CAPACITY + 1) throw new IllegalStateException("Sou63 carry routes are incomplete");
            for (int i = 0; i < CAPACITY; i++) {
                var carry = gates.get(4 + i);
                if (!routeShape(carry, 0, nextWait(i)) || carry.getBsdxInfoCollectionList1().size() != 1) {
                    throw new IllegalStateException("Sou63 carry route loses its next sample");
                }
                var condition = carry.getBsdxInfoCollectionList1().get(0);
                if (condition.getParamList().size() != 1
                        || !condition.equals(clock(condition.getParamList().get(0), 0))) {
                    throw new IllegalStateException("Sou63 carry route must read its parent clock");
                }
            }
            var fallback = gates.get(gates.size() - 1);
            if (!routeShape(fallback, CARRY_DELAY + 1, UNSUPPORTED)
                    || !fallback.getBsdxInfoCollectionList1().equals(List.of(unconditional()))) {
                throw new IllegalStateException("Sou63 carry fallback is unsupported");
            }
        }
        for (var phase : sampler.getPhasesInfo()) {
            for (var event : changes(phase)) {
                for (var term : event.getBsdxInfoCollectionList1()) {
                    if (term.getTypeList().equals(List.of(2, 1, 13))
                            && !term.getParamList().equals(List.of(group, callerIndex))) {
                        throw new IllegalStateException("Sou63 marker has a stale parent identity");
                    }
                }
            }
        }
    }

    private static boolean routeShape(CEventChange event, int start, int target) {
        return Objects.equals(event.getStartFrame(), start) && event.getEndFrame() >= start
                && Objects.equals(event.getFlag(), 1) && Objects.equals(event.getInt1(), 0)
                && event.getBsdxInfoCollectionList2().equals(List.of(destination(target)));
    }

    private static void requireSamplerBinding(Waz.Skill caller, int group, int sampler) {
        var matches = requiredUnit(caller.getPhasesInfo().get(CHARGE), EFFECT).getSkillInfoObjectList().stream()
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .flatMap(e -> e.getCeventEffectUnitList().stream()).filter(u -> u.getData() instanceof CEventWazaSelect)
                .map(u -> (CEventWazaSelect)u.getData()).filter(ref -> ref.getWazSequenceNo() == sampler).toList();
        if (matches.size() != 1 || matches.get(0).getWazFileNo() != group) {
            throw new IllegalStateException("Sou63 sampler binding does not match the caller");
        }
    }

    private static CEventValRandom searchOffsetValue(Waz.Skill caller) {
        var emitter = (CEventEffect)requiredUnit(caller.getPhasesInfo().get(CHARGE), EFFECT).getSkillInfoObjectList().get(0);
        var matches = emitter.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 10).toList();
        if (matches.size() != 1 || !(matches.get(0).getData() instanceof CEventValRandom value)
                || value.getInt1() != 0 || value.getInt3() != 0 || value.getInt4() != 0 || value.getInt6() != 0
                || !Objects.equals(value.getInt2(), value.getInt5())) {
            throw new IllegalStateException("Sou63 fixed search offset is incomplete");
        }
        return value;
    }

    private static void setSearchOffset(Waz.Skill caller, int offset) {
        var value = searchOffsetValue(caller);
        value.setInt2(offset);
        value.setInt5(offset);
    }

    private static int nextWait(int sample) {
        return sample + 1 == CAPACITY ? HOLD : FIRST_WAIT + sample + 1;
    }

    private static int historyLength(int code) {
        return code == 0 ? 0 : 31 - Integer.numberOfLeadingZeros(code);
    }

    private static boolean hasSecondary(int code) {
        return code > 0 && code - (1 << historyLength(code)) != 0;
    }

    private static int preferredTarget(int code) {
        if (code == 0) return PRIMARY;
        int length = historyLength(code), bits = code - (1 << length);
        if (bits == 0) return SECONDARY;
        if (bits == (1 << length) - 1) return PRIMARY;
        return 1 - (code & 1);
    }

    private static List<Integer> possibleHistories(int samples) {
        List<Integer> values = new ArrayList<>();
        values.add(0);
        for (int code = 2; code < 1 << (samples + 1); code++) values.add(code);
        return values;
    }

    private static boolean isCapturedCode(BsdxInfoCollection term) {
        return term.getTypeList().equals(List.of(2, 0, 0, 0)) && term.getIntList3().equals(List.of(LAST_TAMA, 0));
    }

    private static int capturedCode(CEventChange event) {
        return event.getBsdxInfoCollectionList1().stream().filter(SouCursedBladeRegistrationHistory::isCapturedCode)
                .mapToInt(t -> t.getParamList().get(0)).findFirst().orElse(-1);
    }

    private static void follow(Waz.Skill.SkillPhase phase, int limit) {
        unit(phase, POSITION).setSkillInfoObjectList(new ArrayList<>(List.of(position(-1, 0, limit))));
    }

    private static CEventTerm position(int selector, int start, int end) {
        var event = new CEventTerm(5);
        event.setStartFrame(start);
        event.setEndFrame(end);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(positionTerm(selector < 0 ? 0 : 1, selector))));
        return event;
    }

    private static BsdxInfoCollection positionTerm(int mode, int selector) {
        // Term.grp POS: 0 preserves saved POS, 1 binds an object, 2 sets literal coordinates.
        var value = term(List.of(mode), mode == 2 ? List.of(0, 0) : List.of(),
                mode == 1 ? List.of(selector, 0) : List.of(), List.of(), 0);
        value.setInt1(20);
        return value;
    }

    private static CEventMove move(int selector) {
        var event = new CEventMove(7);
        event.setStartFrame(0);
        event.setEndFrame(0);
        event.setInt1(0);
        int mode = selector < 0 ? 2 : 1;
        event.setBsdxInfoCollectionList1(new ArrayList<>(List.of(positionTerm(mode, selector))));
        event.setBsdxInfoCollectionList2(new ArrayList<>(List.of(positionTerm(mode, selector))));
        return event;
    }

    private static CEventTerm angle(int type, int start, int end) {
        var event = new CEventTerm(type); // Native type 9 controls sprite facing; type 10 controls motion.
        event.setStartFrame(start);
        event.setEndFrame(end);
        var value = term(List.of(1), List.of(), List.of(SELF, 0), List.of(LAST_TAMA_POSITION, 0), 0);
        value.setInt1(18);
        event.setBsdxInfoCollectionList(new ArrayList<>(List.of(value)));
        return event;
    }

    private static BsdxInfoCollection distance(int from, int to, int comparison, int value) {
        return term(List.of(2, 3, 6, comparison), List.of(value), List.of(from, 0), List.of(to, 0), 0);
    }

    private static Waz.Skill named(Waz waz, String name) {
        var found = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> name.equals(s.getSkillNameEnglish()))
                .filter(s -> !CALLER.equals(name) || CALLER_JAPANESE.equals(s.getSkillNameJapanese())).toList();
        if (found.size() != 1) throw new IllegalStateException("Expected one Sou63 graph: " + name);
        return found.get(0);
    }

    private static SkillUnit requiredUnit(Waz.Skill.SkillPhase phase, int slot) {
        var found = phase.getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (found.size() != 1) throw new IllegalStateException("Sou63 required input slot is missing or duplicated: " + slot);
        return found.get(0);
    }

    private static List<CEventChange> changes(Waz.Skill.SkillPhase phase) {
        var slot = requiredUnit(phase, CHANGE);
        if (!slot.getSkillInfoUnknownList().isEmpty()
                || slot.getSkillInfoObjectList().stream().anyMatch(e -> !(e instanceof CEventChange))) {
            throw new IllegalStateException("Sou63 change slot has unsupported records");
        }
        return slot.getSkillInfoObjectList().stream().map(CEventChange.class::cast).toList();
    }

    private static List<SkillInfoObject> rules(Waz.Skill.SkillPhase phase) {
        return unit(phase, CHANGE).getSkillInfoObjectList();
    }

    private static <T> T copy(T value, Class<T> type) {
        return JSON.convertValue(value, type);
    }

}
