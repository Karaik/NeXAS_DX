package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSe;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectilePrepareStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.CommonProjectileTestSupport;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.resolve.BheResourceIndexResolver;
import com.giga.nexas.transfer.bhe2bsdx.model.followup.FollowupGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real source/conversion/public-role regression; control-graph checks make no runtime claim. */
@Execution(ExecutionMode.SAME_THREAD)
class SouCursedBladeSingleTargetTest {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String CHARSET = "windows-31j";
    private static final Path BHE = Path.of("src/main/resources/game/bhe");
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final List<String> ENGLISH = List.of("JUSOUTOU01", "JUSOUTOU02", "JUSOUTOU03");
    private static final List<String> JAPANESE = List.of("呪装刀Lv1", "呪装刀Lv2", "呪装刀Lv3");
    private static final List<Integer> REENTRY = List.of(11, 9, 7);
    private static final List<Integer> ENTRY = List.of(41, 44, 50);
    private static final List<List<Integer>> SUFFIX = List.of(List.of(0, 0), List.of(1, 0), List.of(2, 0));

    @TempDir Path output;
    private int sequence;

    @Test
    void installedLastTargetGraphUpgradesWithoutChangingOriginalHitOrOtherSkills() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        var before = f.main().getSkillList().stream().filter(s -> "JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var originalHit = payload(SouLockSampling.unit(before.getPhasesInfo().get(1), 41).getSkillInfoObjectList());
        SouCursedBladeSecondTargetFixer.installLegacyLastSample(f.main(), f.mainGroup());
        var caller = f.main().getSkillList().stream().filter(s -> "JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var sampler = f.main().getSkillList().stream()
                .filter(s -> "DX_SOU_CURSED_GROUND_JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        var directed = caller.getPhasesInfo().stream().filter(phase -> phase.getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 8).flatMap(u -> u.getSkillInfoObjectList().stream())
                .anyMatch(event -> event instanceof com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm angle
                        && angle.getBsdxInfoCollectionList().get(0).getIntList4().equals(List.of(19, 0)))).toList();
        assertEquals(1, directed.size(), "one genuine last slash tracks the saved second target");
        assertEquals(originalHit, payload(SouLockSampling.unit(directed.get(0), 41).getSkillInfoObjectList()));
        var sourceLast = sampleFrames(f, 2).get(sampleFrames(f, 2).size() - 1);
        assertTrue(sampler.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .filter(u -> u.getUnitQuantity() == 71).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventChange.class::cast).anyMatch(e ->
                        e.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 0, 1, 0))
                                && t.getParamList().equals(List.of(sourceLast))) &&
                        e.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 3, 6, 5))
                                && t.getIntList3().equals(List.of(10, 0)) && t.getIntList4().equals(List.of(1, 0))
                                && t.getParamList().equals(List.of(0)))));
        int maximum = sampleFrames(f, 2).size();
        int markBit = Integer.highestOneBit(maximum) << 1;
        int markedPhase = caller.getPhasesInfo().indexOf(directed.get(0));
        for (int count = 1; count <= maximum; count++) {
            var ordinary = slashRoute(caller, count);
            assertEquals(count, ordinary.size());
            assertFalse(ordinary.contains(markedPhase));
            if (count > 1) {
                var marked = slashRoute(caller, count + markBit);
                assertEquals(count, marked.size());
                assertEquals(markedPhase, marked.get(marked.size() - 1));
                assertEquals(1, marked.stream().filter(p -> p == markedPhase).count());
            }
        }
        int index = f.main().getSkillList().indexOf(caller);
        SouCursedBladeSecondTargetFixer.installLegacyLastSample(f.main(), f.mainGroup());
        assertSame(caller, f.main().getSkillList().get(index));
        var oldSkills = new ArrayList<>(f.main().getSkillList());
        int samplerIndex = oldSkills.indexOf(sampler);
        SouCursedBladeSecondTargetFixer.install(f.main(), f.mainGroup());
        assertEquals(oldSkills.size(), f.main().getSkillList().size());
        assertEquals(142, f.main().getSkillList().get(index).getPhasesInfo().size());
        assertEquals(138, f.main().getSkillList().get(samplerIndex).getPhasesInfo().size());
        for (int i = 0; i < oldSkills.size(); i++) if (i != index && i != samplerIndex) assertSame(oldSkills.get(i), f.main().getSkillList().get(i));
        for (var phase : f.main().getSkillList().get(index).getPhasesInfo()) {
            var hits = phase.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 41).findFirst();
            if (hits.isPresent()) assertEquals(originalHit, payload(hits.get().getSkillInfoObjectList()));
        }
        assertSourceFilesUnchanged(f);
    }

    private static List<Integer> slashRoute(Waz.Skill caller, int captured) {
        var targetInRange = new Sample(true, 0, 0, 100);
        int start = ENTRY.get(2), counter = 0;
        var begin = select(caller, 0, start, new Terms(start, counter, captured, true, targetInRange));
        int phase = destination(caller, begin, 0);
        List<Integer> route = new ArrayList<>();
        while (phase >= 0 && phase != 2) {
            assertTrue(route.size() < 7, "the route must consume its finite registration count");
            route.add(phase);
            counter = applyScalar(caller, phase, counter);
            var next = select(caller, phase, REENTRY.get(2), new Terms(0, counter, captured, true, targetInRange));
            if (next == null) break;
            phase = destination(caller, next, phase);
        }
        return route;
    }

    @Test
    void certifiedBaseHeightsPreserveTheCylindricalBoundaryAndOnlyUnprovedPairsFallBack() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        for (int level = 0; level < 3; level++) {
            final int selected = level;
            Waz.Skill helper = f.main().getSkillList().stream()
                    .filter(s -> ("DX_SOU_CURSED_GROUND_" + ENGLISH.get(selected)).equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
            int radius = 150 + level * 50, maximum = sampleFrames(f, level).size();
            int[][] accepted = {{0,0},{0,radius},{radius,0},{0,-radius},{-radius,0},{1,radius},{radius,1},{radius,radius}};
            for (int[] heights : accepted) {
                assertTrue(Math.abs(heights[0] - heights[1]) <= radius);
                assertEquals(maximum, runSampler(helper, ENTRY.get(level), tick -> new Sample(true, heights[0], heights[1], radius)),
                        "certified base-height pair " + Arrays.toString(heights));
            }
            int[][] rejected = {{0,radius+1},{radius+1,0},{0,-radius-1},{-radius-1,0}};
            for (int[] heights : rejected) {
                assertTrue(Math.abs(heights[0] - heights[1]) > radius);
                assertEquals(0, runSampler(helper, ENTRY.get(level), tick -> new Sample(true, heights[0], heights[1], radius)),
                        "an anchored pair beyond the vertical boundary must not create a sample");
            }
            int[][] unproved = {{radius+1,radius+1},{-1,-1},{radius, radius+1},{-radius,radius}};
            for (int[] heights : unproved) {
                assertEquals(-1, runSampler(helper, ENTRY.get(level), tick -> new Sample(true, heights[0], heights[1], radius)),
                        "both nonzero without a supported certificate retain the old fallback");
                assertEquals(0, runSampler(helper, ENTRY.get(level), tick -> new Sample(true, heights[0], heights[1], radius+1)),
                        "horizontal rejection wins before an unknown height can trigger a slash fallback");
                assertEquals(0, runSampler(helper, ENTRY.get(level), tick -> new Sample(false, heights[0], heights[1], 0)));
            }
            List<Integer> frames = sampleFrames(f, level);
            int mixed = runSampler(helper, ENTRY.get(level), tick ->
                    new Sample(true, 0, frames.indexOf(tick) % 2 == 0 ? -radius : radius + 1, radius));
            assertEquals((maximum + 1) / 2, mixed, "each actual sample independently accepts or rejects its base heights");
            ActionEnd recovery = followThroughRecovery(family(f.main(), level), level, mixed);
            assertTrue(recovery.ended()); assertEquals(mixed, recovery.slashes()); assertEquals(1, recovery.recoveries());
        }
    }

    @Test
    void recoveryEndsTheActionBeforeAnyAppendedFirstSlashCanRestartIt() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        for (int level = 0; level < 3; level++) {
            Waz.Skill caller = family(f.main(), level);
            for (int captured : List.of(1, sampleFrames(f, level).size(), -1)) {
                ActionEnd result = followThroughRecovery(caller, level, captured);
                assertTrue(result.ended(), "P2 must end the action instead of falling into appended first-slash phases: " + result);
                assertEquals(captured < 0 ? 1 : captured, result.slashes());
                assertEquals(1, result.recoveries(), "the original recovery executes exactly once");
                assertEquals(2, result.finalPhase());
                assertEquals(rawChange(f, level, 2, 0).getStartFrame(), result.finalClock(),
                        "the source recovery duration is retained");
            }
        }
    }

    @Test
    void parsedEarlierSamplerIsUpgradedWithoutReplacingItsHelpers() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        for (int level = 0; level < 3; level++)
            changes(family(f.main(), level), 2).get(0).getBsdxInfoCollectionList2().get(0)
                    .setTypeList(new ArrayList<>(List.of(0, 0)));
        Path old = output.resolve("earlier-sampler.waz");
        BsdxBinService service = new BsdxBinService();
        service.generate(old.toString(), f.main(), CHARSET);
        Waz parsed = (Waz) service.parse(old.toString(), CHARSET).getData();
        f.context().setReboundWaz(parsed);
        List<Waz.Skill> helpers = parsed.getSkillList().stream()
                .filter(s -> s.getSkillNameEnglish() != null && s.getSkillNameEnglish().startsWith("DX_SOU_CURSED_GROUND_")).toList();

        SouCursedBladeSingleTargetFixer.fix(f.context());

        for (Waz.Skill helper : helpers) assertTrue(parsed.getSkillList().stream().anyMatch(s -> s == helper));
        Path fixed = output.resolve("recovery-fixed.waz");
        service.generate(fixed.toString(), parsed, CHARSET);
        Waz readback = (Waz) service.parse(fixed.toString(), CHARSET).getData();
        for (int level = 0; level < 3; level++) {
            int captured = sampleFrames(f, level).size();
            ActionEnd result = followThroughRecovery(family(readback, level), level, captured);
            assertTrue(result.ended());
            assertEquals(captured, result.slashes());
            assertEquals(1, result.recoveries());
        }
    }

    private static ActionEnd followThroughRecovery(Waz.Skill caller, int level, int captured) {
        Terms entryTerms = new Terms(ENTRY.get(level), 0, captured, true, new Sample(true, 0, 0, 0));
        CEventChange first = select(caller, 0, ENTRY.get(level), entryTerms);
        assertNotNull(first);
        int phase = destination(caller, first, 0), clock = 0, scalar = applyScalar(caller, phase, 0);
        int slashes = 1, recoveries = 0;
        int maximumPhaseClock = caller.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .flatMap(u -> u.getSkillInfoObjectList().stream()).mapToInt(e -> e.getEndFrame()).max().orElseThrow();
        int horizon = (maximumPhaseClock + 1) * (caller.getPhasesInfo().size() + 1);
        for (int elapsed = 0; elapsed < horizon; elapsed++) {
            CEventChange selected = select(caller, phase, clock,
                    new Terms(0, scalar, 0, false, new Sample(true, 0, 0, 9999)));
            if (selected == null) { clock++; continue; }
            int next = destination(caller, selected, phase);
            if (next < 0 || next >= caller.getPhaseQuantity()) return new ActionEnd(true, slashes, recoveries, phase, clock);
            phase = next;
            clock = 0;
            scalar = applyScalar(caller, phase, scalar);
            if (phase == 2) recoveries++; else slashes++;
        }
        return new ActionEnd(false, slashes, recoveries, phase, clock);
    }

    private record ActionEnd(boolean ended, int slashes, int recoveries, int finalPhase, int finalClock) { }

    @Test
    void groundSamplerCountsAcceptedHistoryAndConsumesItWithoutRecheckingRange() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        for (int level = 0; level < 3; level++) {
            final int selectedLevel = level;
            Waz.Skill helper = f.main().getSkillList().stream()
                    .filter(s -> ("DX_SOU_CURSED_GROUND_" + ENGLISH.get(selectedLevel)).equals(s.getSkillNameEnglish()))
                    .findFirst().orElseThrow(() -> new AssertionError("actual native sampler must be installed"));
            List<Integer> frames = sampleFrames(f, level);
            int radius = 150 + level * 50;
            int all = runSampler(helper, ENTRY.get(level), tick -> new Sample(true, 0, 0, radius));
            assertEquals(frames.size(), all);
            assertEquals(all, consume(family(f.main(), level), level, all, true));
            int pauseAt = frames.get(0);
            assertEquals(all, runSampler(helper, ENTRY.get(level) + 3, tick -> new Sample(true, 0, 0, radius),
                    tick -> tick <= pauseAt ? tick : tick <= pauseAt + 3 ? pauseAt : tick - 3),
                    "a held parent clock must not register the same sample twice");
            assertEquals(-1, runSampler(helper, ENTRY.get(level) - 1, tick -> new Sample(true, 0, 0, radius),
                    tick -> tick < pauseAt ? tick : tick + 1), "a skipped clock must not invent a late sample");
            assertEquals(0, runSampler(helper, ENTRY.get(level), tick -> new Sample(false, 0, 0, 0)));
            assertEquals(0, runSampler(helper, ENTRY.get(level), tick -> new Sample(true, 0, 0, radius + 1)));
            int alternating = runSampler(helper, ENTRY.get(level), tick ->
                    new Sample(true, 0, 0, frames.indexOf(tick) % 2 == 0 ? radius : radius + 1));
            assertEquals((frames.size() + 1) / 2, alternating, "only actual accepted sample instants count");
            assertEquals(alternating, consume(family(f.main(), level), level, alternating, true));
            assertEquals(0, consume(family(f.main(), level), level, 0, true));
            assertEquals(0, consume(family(f.main(), level), level, all, false), "a removed target cannot be attacked");
            int unknownHeight = runSampler(helper, ENTRY.get(level), tick ->
                    new Sample(true, tick == frames.get(1) ? radius + 1 : 0, tick == frames.get(1) ? radius + 1 : 0, 0));
            assertEquals(-1, unknownHeight, "an unproved pair of nonzero base heights retains the old fallback");
            assertEquals(1, consume(family(f.main(), level), level, unknownHeight, true), "unsupported height retains the old single slash");
        }
        writeWaz(f.main(), "ground-capture-candidate");
        assertSourceFilesUnchanged(f);
    }

    private static List<Integer> sampleFrames(Fixture f, int level) {
        var sampleSlot = rawFamily(f, level).getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(s -> Integer.valueOf(67).equals(s.getUnitQuantity())).findFirst().orElseThrow();
        var loop = sampleSlot.getSkillInfoUnknownList().get(0);
        int interval = loop.getEndFrame() - loop.getStartFrame() + 1;
        List<Integer> result = new ArrayList<>();
        for (int frame = sampleSlot.getSkillInfoObjectList().get(0).getStartFrame(); frame < ENTRY.get(level); frame += interval)
            result.add(frame);
        return result;
    }

    /** Independent evaluation of the emitted native Change/Val graph; this is not a game-runtime claim. */
    private static int runSampler(Waz.Skill helper, int entryFrame, java.util.function.IntFunction<Sample> samples) {
        return runSampler(helper, entryFrame, samples, tick -> tick);
    }

    private static int runSampler(Waz.Skill helper, int ticks, java.util.function.IntFunction<Sample> samples,
                                  java.util.function.IntUnaryOperator parentClock) {
        int phase = 0, clock = 0, scalar = applyScalar(helper, 0, 0);
        for (int tick = 1; tick <= ticks; tick++) {
            int parentTime = parentClock.applyAsInt(tick);
            Sample sample = samples.apply(parentTime);
            CEventChange selected = select(helper, phase, clock, new Terms(parentTime, scalar, 0, true, sample));
            if (selected != null) {
                phase = destination(helper, selected, phase);
                if (phase < 0) return scalar;
                clock = 0;
                scalar = applyScalar(helper, phase, scalar);
            } else clock++;
        }
        return scalar;
    }

    private static int consume(Waz.Skill caller, int level, int captured, boolean targetExists) {
        Terms terms = new Terms(ENTRY.get(level), 0, captured, true, new Sample(targetExists, 0, 0, 9999));
        CEventChange first = select(caller, 0, ENTRY.get(level), terms);
        if (first == null) return 0;
        int phase = destination(caller, first, 0), scalar = 0, slashes = 0;
        while (phase != 2 && phase >= 0) {
            assertTrue(++slashes <= 7, "the emitted graph must have a finite history budget");
            scalar = applyScalar(caller, phase, scalar);
            CEventChange again = select(caller, phase, REENTRY.get(level),
                    new Terms(0, scalar, 0, false, new Sample(targetExists, 0, 0, 9999)));
            if (again == null) break;
            phase = destination(caller, again, phase);
        }
        return slashes;
    }

    private static CEventChange select(Waz.Skill skill, int phase, int clock, Terms terms) {
        for (CEventChange event : changes(skill, phase)) {
            if (clock < event.getStartFrame() || clock > event.getEndFrame()) continue;
            boolean accept = event.getInt1() == 0;
            for (BsdxInfoCollection condition : event.getBsdxInfoCollectionList1()) {
                boolean value = condition(condition, terms);
                accept = event.getInt1() == 0 ? accept && value : accept || value;
            }
            if (accept) return event;
        }
        return null;
    }

    private static boolean condition(BsdxInfoCollection condition, Terms t) {
        List<Integer> path = condition.getTypeList();
        int object = condition.getIntList3().isEmpty() ? 0 : condition.getIntList3().get(0);
        boolean result;
        if (path.equals(List.of(0))) result = true;
        else if (path.equals(List.of(2, 1, 0))) result = object == 14 ? !t.helperExists() : object == 2 ? false : !t.sample().target();
        else if (path.equals(List.of(2, 8, 9))) result = false;
        else {
            int value;
            if (path.subList(0, 3).equals(List.of(2, 0, 1))) value = t.parentClock();
            else if (path.subList(0, 3).equals(List.of(2, 0, 0))) value = object == 14 ? t.captured() : t.scalar();
            else if (path.subList(0, 3).equals(List.of(2, 3, 3))) value = object == 2 ? t.sample().parentZ() : t.sample().targetZ();
            else if (path.subList(0, 3).equals(List.of(2, 3, 6))) value = t.sample().distance();
            else throw new AssertionError("unsupported native predicate " + path);
            int expected = condition.getParamList().get(0);
            result = switch (path.get(3)) {
                case 0 -> value == expected;
                case 1 -> value != expected;
                case 2 -> value <= expected;
                case 3 -> value >= expected;
                case 4 -> value < expected;
                case 5 -> value > expected;
                case 6 -> value >= expected && value <= condition.getParamList().get(1);
                default -> throw new AssertionError("unsupported comparison " + path);
            };
        }
        return condition.getInt2() == 0 ? result : !result;
    }

    private static int applyScalar(Waz.Skill skill, int phase, int scalar) {
        for (SkillUnit slot : skill.getPhasesInfo().get(phase).getSkillUnitCollection()) if (slot.getUnitQuantity() == 35)
            for (var event : slot.getSkillInfoObjectList()) {
                CEventVal value = assertInstanceOf(CEventVal.class, event);
                if (value.getStartFrame() == 0) scalar = value.getInt3() == 0 ? value.getInt2() : scalar + value.getInt2();
            }
        return scalar;
    }

    private static int destination(Waz.Skill skill, CEventChange event, int current) {
        BsdxInfoCollection route = event.getBsdxInfoCollectionList2().get(0);
        if (route.getTypeList().equals(List.of(0, 2))) return -1;
        if (route.getTypeList().equals(List.of(0, 0))) return current + 1;
        assertEquals(List.of(0, 1), route.getTypeList());
        return skill.getSkillSuffixList().get(route.getParamList().get(0)).getInt1();
    }

    private record Sample(boolean target, int parentZ, int targetZ, int distance) { }
    private record Terms(int parentClock, int scalar, int captured, boolean helperExists, Sample sample) { }

    @Test
    void emptyOpponentSetKeepsTheOriginalPreparationExitWhileEitherEnemyModelCanEnter() throws Exception {
        Fixture f = fixture();
        List<Waz.Skill> before = new ArrayList<>();
        for (int level = 0; level < 3; level++) before.add(copy(family(f.main(), level), Waz.Skill.class));

        SouCursedBladeSingleTargetFixer.fix(f.context());

        for (int level = 0; level < 3; level++) {
            Waz.Skill skill = family(f.main(), level);
            assertEquals(0, consume(skill, level, 0, false), "an empty opponent set must not start the slash");
            assertEquals(1, consume(skill, level, 1, true));
            for (CEventChange route : changes(skill, 0)) if (ENTRY.get(level).equals(route.getStartFrame())) {
                assertEquals(ENTRY.get(level), route.getEndFrame(), "the original entry clock stays unchanged");
                BsdxInfoCollection opponent = route.getBsdxInfoCollectionList1().get(0);
                assertEquals(List.of(6, 0), opponent.getIntList3(), "selector 6 must retain same-model opponents");
            }
            for (int phase : List.of(0, 2)) for (SkillUnit old : before.get(level).getPhasesInfo().get(phase).getSkillUnitCollection()) {
                if (old.getUnitQuantity() == 35 || old.getUnitQuantity() == 71 || phase == 0 && old.getUnitQuantity() == 48) continue;
                assertEquals(payload(old), payload(unit(skill, phase, old.getUnitQuantity())));
            }
            CEventChange recovery = copy(changes(skill, 2).get(0), CEventChange.class);
            recovery.setBsdxInfoCollectionList2(copy(changes(before.get(level), 2).get(0), CEventChange.class).getBsdxInfoCollectionList2());
            assertEquals(payload(changes(before.get(level), 2).get(0)), payload(recovery),
                    "recovery timing and predicate stay unchanged; only NEXT becomes END");
            final int chosen = level;
            assertEquals(payload(changes(before.get(level), 0).stream().filter(e -> !ENTRY.get(chosen).equals(e.getStartFrame())).toList()),
                    payload(changes(skill, 0).stream().filter(e -> !ENTRY.get(chosen).equals(e.getStartFrame())).toList()),
                    "the source's preparation/no-lock exits remain unchanged");
        }
        assertSourceFilesUnchanged(f);
    }

    @Test
    void completeBinaryGraphSurvivesTwoGenerateParsePassesAndAParsedRepeat() throws Exception {
        Fixture f = fixture();

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());

        BsdxBinService service = new BsdxBinService();
        Path first = output.resolve("sou-single-target-pass1.waz");
        Path second = output.resolve("sou-single-target-pass2.waz");
        service.generate(first.toString(), f.main(), CHARSET);
        Waz parsed1 = (Waz) service.parse(first.toString(), CHARSET).getData();

        service.generate(second.toString(), parsed1, CHARSET);
        Waz parsed2 = (Waz) service.parse(second.toString(), CHARSET).getData();
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second), "second complete generation is byte-identical");

        f.context().setReboundWaz(parsed2);
        f.context().getBaseline().getWazByFileName().put("sou.waz", parsed2);
        List<Waz.Skill> sameList = parsed2.getSkillList();
        List<Waz.Skill> sameSkills = new ArrayList<>(sameList);
        Map<String, String> preserved = preservedGraphs(f);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(sameList, parsed2.getSkillList(), "parsed installed graphs are recognized without a DTO marker");
        for (int i = 0; i < sameSkills.size(); i++) assertSame(sameSkills.get(i), parsed2.getSkillList().get(i));

        assertEquals(preserved, preservedGraphs(f));
        assertArrayEquals(Files.readAllBytes(second), writeWaz(parsed2, "parsed-repeat"));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void verifiedSecondApplicationKeepsTheSameListsSkillsPhasesAndEvents() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int i = 0; i < 3; i++) assertEquals(2, changes(family(f.main(), i), 1).size(), "finite budget reentry and recovery are both present");
        List<Waz.Skill> skills = f.main().getSkillList();
        List<Waz.Skill> identities = new ArrayList<>(skills);
        List<Object> nested = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Waz.Skill skill = family(f.main(), i);
            nested.add(skill.getPhasesInfo()); nested.add(skill.getSkillSuffixList());
            for (var phase : skill.getPhasesInfo()) {
                nested.add(phase); nested.add(phase.getSkillUnitCollection());
                for (var unit : phase.getSkillUnitCollection()) {
                    nested.add(unit); nested.add(unit.getSkillInfoObjectList()); nested.addAll(unit.getSkillInfoObjectList());
                    nested.add(unit.getSkillInfoUnknownList()); nested.addAll(unit.getSkillInfoUnknownList());
                }
            }
        }
        Snapshot before = snapshot(f);
        byte[] binary = writeWaz(f.main(), "installed");

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());

        assertSame(skills, f.main().getSkillList());
        for (int i = 0; i < identities.size(); i++) assertSame(identities.get(i), skills.get(i));
        Set<Object> stillPresent = Collections.newSetFromMap(new IdentityHashMap<>());
        collectIdentities(f.main(), stillPresent);
        for (Object value : nested) assertTrue(stillPresent.contains(value), "verified repeat must retain each nested object identity");
        assertEquals(before, snapshot(f));
        assertArrayEquals(binary, writeWaz(f.main(), "installed-repeat"));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void sameNamedButUnpairedSkillsRemainCompletelyUnchanged() throws Exception {
        Fixture f = fixture();
        Waz.Skill japaneseNearMiss = copy(family(f.main(), 2), Waz.Skill.class);
        japaneseNearMiss.setSkillNameJapanese("別機：呪装刀Lv3");
        Waz.Skill englishNearMiss = copy(family(f.main(), 2), Waz.Skill.class);
        englishNearMiss.setSkillNameEnglish("TEST_UNPAIRED_JUSOUTOU03");
        f.main().getSkillList().add(japaneseNearMiss);
        f.main().getSkillList().add(englishNearMiss);
        syncMainCount(f);

        JsonNode japanese = payload(japaneseNearMiss), english = payload(englishNearMiss);

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());

        assertTrue(f.main().getSkillList().stream().anyMatch(s -> s == japaneseNearMiss));
        assertTrue(f.main().getSkillList().stream().anyMatch(s -> s == englishNearMiss));
        assertEquals(japanese, payload(japaneseNearMiss));
        assertEquals(english, payload(englishNearMiss));
        assertEquals(2, changes(japaneseNearMiss, 1).size(), "matching English alone is insufficient to delete a branch");
        assertEquals(2, changes(englishNearMiss, 1).size(), "matching Japanese alone is insufficient to delete a branch");
        assertSourceFilesUnchanged(f);
    }


    @Test
    void sampledTwoTargetHistoryKeepsEveryAdmissionAtItsActualTick() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        SouCursedBladeSecondTargetFixer.install(f.main(), f.mainGroup());
        var caller = family(f.main(), 2);
        var sampler = f.main().getSkillList().stream().filter(s -> "DX_SOU_CURSED_GROUND_JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        assertEquals(138, sampler.getPhasesInfo().size(), "the installed graph must retain all six registration decisions");
        assertEquals(85, sampleHistory(sampler, new int[]{3,3,3,3,3,3}, true));
        assertEquals(65, sampleHistory(sampler, new int[]{1,1,1,1,1,3}, true), "a final-tick arrival owns only the final registration");
        assertEquals(64, sampleHistory(sampler, new int[]{3,3,3,3,3,3}, false), "one actor cannot be registered as both identities");
        for (int scenario = 0; scenario < 4096; scenario++) {
            int[] mask = new int[6], last = {-1,-1};
            List<Integer> expected = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                mask[i] = (scenario >> (2*i)) & 3;
                if (mask[i] == 0) continue;
                int side = mask[i] == 1 ? 0 : mask[i] == 2 ? 1 : last[0] <= last[1] ? 0 : 1;
                expected.add(side); last[side] = i;
            }
            int code = sampleHistory(sampler, mask, true);
            List<Integer> actual = new ArrayList<>();
            if (code > 0) for (char bit : Integer.toBinaryString(code).substring(1).toCharArray()) actual.add(bit - '0');
            assertEquals(expected, actual, "sample validity " + Arrays.toString(mask));
        }
        for (int code = 2; code <= 127; code++) {
            var route = slashRoute(caller, code);
            String expected = Integer.toBinaryString(code).substring(1);
            assertEquals(expected.length(), route.size());
            int counter = 0;
            for (int i = 0; i < route.size(); i++) {
                counter = applyScalar(caller, route.get(i), counter);
                assertEquals(expected.charAt(i) == '1', counter < 0, "saved target order for code " + code);
                assertEquals(payload(unit(caller,1,41)), payload(unit(caller,route.get(i),41)));
            }
        }
        assertEquals(List.of(8,1,1,1,1,1), slashRoute(caller, 64), "a single target keeps the original six-slash path");
        assertSourceFilesUnchanged(f);
    }

    /** Evaluate admission separately from the native-observed next-tick carry boundary. */
    private static int sampleHistory(Waz.Skill helper, int[] masks, boolean distinct) {
        int value = 0;
        for (int i = 0; i < 6; i++) {
            int frame = samplingTerms(helper, i, false).stream().filter(t -> t.getTypeList().equals(List.of(2,0,1,0)))
                    .findFirst().orElseThrow().getParamList().get(0);
            var admission = selectHistory(helper, i+1, 0, frame, value, masks[i], distinct);
            if (admission == null) {
                var skipped = selectHistory(helper, i+1, 1, frame+1, value, masks[i], distinct);
                assertNotNull(skipped, "an empty sample must advance on f+1 without appending a registration");
                assertEquals(i == 5 ? 7 : i+2, destination(helper, skipped, i+1));
                continue;
            }
            int accepted = destination(helper, admission, i+1);
            assertTrue(accepted >= 12 && accepted < 138);
            value = applyScalar(helper, accepted, value);
            var carry = selectHistory(helper, accepted, 1, frame+1, value, masks[i], distinct);
            assertNotNull(carry, "accepted code must advance when the next native update observes parent f+1");
            assertEquals(i == 5 ? 7 : i+2, destination(helper, carry, accepted));
        }
        return value;
    }

    private static CEventChange selectHistory(Waz.Skill helper, int phase, int localClock, int parentClock,
                                              int value, int mask, boolean distinct) {
        for (var event : changes(helper, phase)) {
            if (localClock < event.getStartFrame() || localClock > event.getEndFrame()) continue;
            if (event.getBsdxInfoCollectionList1().stream().allMatch(t -> historyCondition(t,parentClock,value,mask,distinct))) return event;
        }
        return null;
    }

    private static boolean historyCondition(BsdxInfoCollection t, int parentClock, int code, int mask, boolean distinct) {
        var path = t.getTypeList();
        boolean result;
        if (path.equals(List.of(0))) result = true;
        else if (path.equals(List.of(2,1,0))) result = false;
        else if (path.equals(List.of(2,1,13))) result = true;
        else if (path.equals(List.of(2,8,9))) result = false;
        else {
            int value;
            if (path.subList(0,3).equals(List.of(2,0,1))) value = parentClock;
            else if (path.subList(0,3).equals(List.of(2,0,0))) value = t.getIntList3().equals(List.of(2,0)) ? 0 : code;
            else if (path.subList(0,3).equals(List.of(2,3,3))) value = 0;
            else if (path.subList(0,3).equals(List.of(2,3,6))) {
                if (t.getIntList3().equals(List.of(10,0)) && t.getIntList4().equals(List.of(1,0))) value = distinct ? 160 : 0;
                else value = (mask & (t.getIntList4().equals(List.of(1,0)) ? 1 : 2)) != 0 ? 100 : 500;
            } else throw new AssertionError("Unexpected history predicate " + path);
            int expected = t.getParamList().get(0);
            result = switch (path.get(3)) {
                case 0 -> value == expected; case 1 -> value != expected; case 2 -> value <= expected;
                case 3 -> value >= expected; case 4 -> value < expected; case 5 -> value > expected;
                case 6 -> value >= expected && value <= t.getParamList().get(1);
                default -> throw new AssertionError("Unexpected comparison");
            };
        }
        return t.getInt2() == 0 ? result : !result;
    }


    @Test
    void freshSingleTargetAndParsedLastTargetInstallationsProduceTheSameHistory() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        Waz fresh = copy(f.main(), Waz.class), previous = copy(f.main(), Waz.class);
        SouCursedBladeSecondTargetFixer.installLegacyLastSample(previous, f.mainGroup());
        var codec = new BsdxBinService();
        Path legacy = output.resolve("last-target.waz");
        codec.generate(legacy.toString(), previous, CHARSET);
        previous = (Waz)codec.parse(legacy.toString(), CHARSET).getData();
        SouCursedBladeSecondTargetFixer.install(fresh, f.mainGroup());
        SouCursedBladeSecondTargetFixer.install(previous, f.mainGroup());
        byte[] expected = writeWaz(fresh, "fresh-history");
        assertArrayEquals(expected, writeWaz(previous, "upgraded-history"));
        Path generated = output.resolve("history.waz");
        codec.generate(generated.toString(), previous, CHARSET);
        Waz parsed = (Waz)codec.parse(generated.toString(), CHARSET).getData();
        var skills = parsed.getSkillList();
        SouCursedBladeSecondTargetFixer.install(parsed, f.mainGroup());
        assertSame(skills, parsed.getSkillList(), "a verified repeat must not reallocate the skill table");
        assertArrayEquals(expected, writeWaz(parsed, "history-again"));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void sourceSamplingCurvesChangeRegistrationWhileInstalledCustomEffectsRemainUntouched() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        SouCursedBladeSecondTargetFixer.installLegacyLastSample(f.main(), f.mainGroup());
        Waz firstCurve = copy(f.main(), Waz.class), secondCurve = copy(f.main(), Waz.class);
        var firstHelper = historyHelper(firstCurve);
        changeSample(firstHelper, 0, true, null, 50);
        changeSample(firstHelper, 1, true, 28, null);
        SouCursedBladeSecondTargetFixer.install(firstCurve, f.mainGroup());
        assertEquals(42, sampleHistory(historyHelper(firstCurve), new int[]{3,3,3,3,3,3}, true));
        assertEquals(List.of(23,29,33,38,43,48), carryClocks(historyHelper(firstCurve)));

        var secondHelper = historyHelper(secondCurve);
        changeSample(secondHelper, 0, true, null, 150);
        changeSample(secondHelper, 1, true, 29, null);
        changeSample(secondHelper, 5, true, null, 300);
        SouCursedBladeSecondTargetFixer.install(secondCurve, f.mainGroup());
        assertEquals(85, sampleHistory(historyHelper(secondCurve), new int[]{3,3,3,3,3,3}, true));
        assertEquals(List.of(23,30,33,38,43,48), carryClocks(historyHelper(secondCurve)));
        var emitter = (com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect)unit(family(secondCurve,2),0,48).getSkillInfoObjectList().get(0);
        var offset = emitter.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum()==10)
                .map(u -> (com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventValRandom)u.getData()).findFirst().orElseThrow();
        assertEquals(200, offset.getInt2()); assertEquals(200, offset.getInt5());

        var codec = new BsdxBinService();
        Path generated = output.resolve("customizable-history.waz");
        codec.generate(generated.toString(), secondCurve, CHARSET);
        Waz parsed = (Waz)codec.parse(generated.toString(), CHARSET).getData();
        var visual = unit(family(parsed,2),1,48).getSkillInfoObjectList().stream()
                .filter(com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect.class::isInstance)
                .map(com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect.class::cast)
                .filter(e -> e.getInt1()==0).findFirst().orElseThrow();
        var added = copy(visual, com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect.class);
        added.setStartFrame(2); added.setEndFrame(37);
        SouLockSampling.unit(historyHelper(parsed).getPhasesInfo().get(7),48).getSkillInfoObjectList().add(added);
        byte[] expected = writeWaz(parsed,"custom-effect");
        var skills = parsed.getSkillList();
        SouCursedBladeSecondTargetFixer.install(parsed, f.mainGroup());
        assertSame(skills, parsed.getSkillList(), "installed history is validated, never regenerated");
        assertArrayEquals(expected, writeWaz(parsed,"custom-effect-preserved"));
        codec.generate(generated.toString(), parsed, CHARSET);
        parsed = (Waz)codec.parse(generated.toString(), CHARSET).getData();
        SouCursedBladeSecondTargetFixer.install(parsed, f.mainGroup());
        assertArrayEquals(expected, writeWaz(parsed,"custom-effect-parsed-again"));

        Waz invalidSource = copy(f.main(), Waz.class);
        changeSample(historyHelper(invalidSource), 1, true, 21, null);
        var before = digest(invalidSource);
        assertThrows(IllegalStateException.class, () -> SouCursedBladeSecondTargetFixer.install(invalidSource, f.mainGroup()));
        assertEquals(before, digest(invalidSource));
    }

    private static Waz.Skill historyHelper(Waz waz) {
        return waz.getSkillList().stream().filter(s -> "DX_SOU_CURSED_GROUND_JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
    }

    private static List<BsdxInfoCollection> samplingTerms(Waz.Skill helper, int sample, boolean legacy) {
        return changes(helper, legacy ? sample*2 : sample+1).stream().filter(e -> e.getBsdxInfoCollectionList1().stream()
                .anyMatch(t -> t.getTypeList().equals(List.of(2,3,6,legacy ? 5 : 2))
                        && t.getIntList3().equals(List.of(2,0)) && t.getIntList4().equals(List.of(1,0))))
                .findFirst().orElseThrow().getBsdxInfoCollectionList1();
    }

    private static void changeSample(Waz.Skill helper, int sample, boolean legacy, Integer frame, Integer radius) {
        for (var term : samplingTerms(helper, sample, legacy)) {
            if (frame != null && term.getTypeList().equals(List.of(2,0,1,0))) term.setParamList(new ArrayList<>(List.of(frame)));
            if (radius != null && term.getTypeList().subList(0,3).equals(List.of(2,3,6))) term.setParamList(new ArrayList<>(List.of(radius)));
        }
    }

    private static List<Integer> carryClocks(Waz.Skill helper) {
        return changes(helper,12).stream().flatMap(e -> e.getBsdxInfoCollectionList1().stream())
                .filter(t -> t.getTypeList().equals(List.of(2,0,1,0))).map(t -> t.getParamList().get(0)).toList();
    }

    @Test
    void corruptHistoryRoutesAndMissingSlotsAreRejectedWithoutMutatingInputs() throws Exception {
        Fixture f = fixture();
        SouCursedBladeSingleTargetFixer.fix(f.context());
        SouCursedBladeSecondTargetFixer.install(f.main(), f.mainGroup());
        assertAll(
                () -> assertHistoryRejected(f.main(), f.mainGroup(), waz -> {
                    var helper = waz.getSkillList().stream().filter(s -> "DX_SOU_CURSED_GROUND_JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
                    changes(helper, 12).get(4).setBsdxInfoCollectionList2(new ArrayList<>(List.of(SouLockSampling.destination(7))));
                }),
                () -> assertHistoryRejected(f.main(), f.mainGroup(), waz -> {
                    var helper = waz.getSkillList().stream().filter(s -> "DX_SOU_CURSED_GROUND_JUSOUTOU03".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
                    helper.getPhasesInfo().get(12).getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 35);
                }),
                () -> assertHistoryRejected(f.main(), f.mainGroup(), waz ->
                        family(waz, 2).getPhasesInfo().get(0).getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 48)));
    }

    private static void assertHistoryRejected(Waz valid, int group, java.util.function.Consumer<Waz> corrupt) throws Exception {
        Waz changed = copy(valid, Waz.class);
        corrupt.accept(changed);
        var before = digest(changed);
        var error = assertThrows(RuntimeException.class, () -> SouCursedBladeSecondTargetFixer.install(changed, group));
        assertEquals(before, digest(changed), "validation must never synthesize missing input slots");
        assertInstanceOf(IllegalStateException.class, error);
    }

    private Fixture fixture() throws Exception {
        BheBinService bhe = new BheBinService();
        Path mekPath = BHE.resolve("mek/sou/sou.mek"), mainPath = BHE.resolve("waz/sou/sou.waz");
        Map<Path, byte[]> sourceFiles = new LinkedHashMap<>();
        for (Path p : List.of(mekPath, mainPath, resolve(BHE.resolve("waz"), "tama05.waz"), resolve(DX.resolve("waz"), "Tama05.waz")))
            sourceFiles.put(p, Files.readAllBytes(p));
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) bhe.parse(mekPath.toString(), CHARSET).getData();
        var rawMain = (com.giga.nexas.dto.bhe.waz.Waz) bhe.parse(mainPath.toString(), CHARSET).getData();
        TsukuyomiRawSourceBundle raw = loadCommonSource(bhe);
        // FollowupConvertOverviewStep/LoadRawBheSourceStep retain this genuine pre-conversion view in production.
        raw.setTsukuyomiMek(rawMek);
        raw.getWazByFileName().put("sou.waz", rawMain);
        TsukuyomiBsdxBaselineBundle baseline = loadBaseline();
        TsukuyomiConvertedBundle prepared = new TsukuyomiConvertedBundle();
        new BheCommonProjectilePrepareStep().prepare(new TsukuyomiGraftRequest(), raw, baseline, prepared);
        var plan = prepared.getCommonProjectileAppendPlan();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek);
        Waz main = new BheToBsdxWazConverter().convert(rawMain);
        TsukuyomiPackageBundle selected = new TsukuyomiPackageBundle();
        selected.setTsukuyomiMek(mek);
        selected.getWazByFileName().put("sou.waz", copy(main, Waz.class));
        TsukuyomiGrpAppendPlan privatePlan = new TsukuyomiGrpAppendPlan();
        int mainGroup = baseline.getWazaGroupGrp().getWazaList().size();
        privatePlan.setWazaGroupIndex(mainGroup);
        privatePlan.getSourceWazGroupIndexToTargetIndex().put(rawMek.getMekBasicInfo().getWazFileSequence(), mainGroup);
        // The real Flare caller's role-private SE pair uses this nonidentity mapping; audio delivery is outside this protocol fixture.
        privatePlan.getSourceSeGroupIndexToTargetIndex().put(16, 46);
        privatePlan.getSourceSeItemIndexToTargetIndexByGroup().put(16, new LinkedHashMap<>(Map.of(4, 11)));
        rebindWazaSelects(main, new BheResourceIndexResolver(plan, privatePlan), Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "SouCursedBladeSingleTargetTest main");
        mek.getMekBasicInfo().setWazFileSequence(mainGroup);
        WazaGroupGrp.WazaGroupEntry entry = new WazaGroupGrp.WazaGroupEntry();
        entry.setExistFlag(1); entry.setWazaName("sou"); entry.setWazaCodeName("SOU"); entry.setWazaDisplayName("蒼");
        entry.setParam(main.getSkillList().size());
        baseline.getWazaGroupGrp().getWazaList().add(entry);
        baseline.getWazByFileName().put("sou.waz", main);
        privatePlan.getTargetWazSkillCountByGroupIndex().put(mainGroup, main.getSkillList().size());
        FollowupGraftRequest request = new FollowupGraftRequest();
        request.setMekaCodeName("SOU"); request.setWazCodeName("SOU"); request.setWazFileName("sou.waz");
        request.setMekFileName("Sou.mek"); request.setSpriteFileName("sou.spm");
        TsukuyomiConvertedBundle currentSou = new TsukuyomiConvertedBundle();
        currentSou.setRawSourceBundle(raw); currentSou.setCommonProjectileAppendPlan(plan);
        currentSou.setPreparedBaselineBundle(baseline); currentSou.setSelectedResourceBundle(selected);
        FollowupMekaContext context = new FollowupMekaContext();
        context.setRequest(request); context.setBaseline(baseline); context.setConvertedBundle(currentSou);
        context.setSelectedPackage(selected); context.setGrpAppendPlan(privatePlan);
        context.setReboundMek(mek); context.setReboundWaz(main);
        // Prime the other role repairs; Blade must first run through the public boundary in each test.
        SouSkillGlitchFixer.INSTANCE.fix(context);
        SouHumanCannonCounterFixer.fix(context);
        SouSnowMoonSingleTargetFixer.fix(context);
        SouFlareSeekerSingleTargetFixer.fix(context);
        SouCoolGainReturnProtocolFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        Fixture f = new Fixture(context, raw, mainGroup, sourceFiles);
        for (int i = 0; i < 3; i++) {
            assertEquals(SUFFIX, suffix(family(main, i)));
            assertEquals(SUFFIX, rawFamily(f, i).getSkillSuffixList().stream().map(s -> List.of(s.getInt1(), s.getInt2())).toList());
            assertOriginalMultilock(rawChange(f, i, 0, 1), ENTRY.get(i), List.of(0, 0), List.of());
            assertOriginalMultilock(rawChange(f, i, 1, 0), REENTRY.get(i), List.of(0, 1), List.of(1));
            assertEquals(2, changes(family(main, i), 1).size());
            assertChange(changes(family(main, i), 1).get(0), REENTRY.get(i), List.of(0), List.of(), List.of(0, 0), List.of(0, 1), List.of(1));
        }
        assertEquals(211, context.getReboundMek().getMekWeaponInfoMap().size());
        assertEquals(211, context.getReboundMek().getMekMaterialBlock().getTrailingEntries().size());
        assertEquals("JUSOUTOU", context.getReboundMek().getMekWeaponInfoMap().get(63).getWeaponSequence());
        assertEquals(231, context.getReboundMek().getMekWeaponInfoMap().get(63).getWazSequence());
        assertSourceFilesUnchanged(f);
        return f;
    }

    private static void assertChange(CEventChange event, int frame, List<Integer> types, List<Integer> params,
                                     List<Integer> objects, List<Integer> destinationTypes, List<Integer> destinationParams) {
        assertEquals(34, event.getTypeId()); assertEquals(frame, event.getStartFrame()); assertEquals(frame, event.getEndFrame());
        assertEquals(1, event.getFlag()); assertEquals(0, event.getInt1());
        assertEquals(1, event.getBsdxInfoCollectionList1().size()); assertEquals(1, event.getBsdxInfoCollectionList2().size());
        assertCollection(event.getBsdxInfoCollectionList1().get(0), 0, types, params, objects);
        assertCollection(event.getBsdxInfoCollectionList2().get(0), 16, destinationTypes, destinationParams, List.of());
    }

    private static void assertCollection(BsdxInfoCollection value, int root, List<Integer> types, List<Integer> params, List<Integer> objects) {
        assertEquals(root, value.getInt1()); assertEquals(types, value.getTypeList()); assertEquals(params, value.getParamList());
        assertEquals(objects, value.getIntList3()); assertEquals(List.of(), value.getIntList4()); assertEquals(0, value.getInt2());
    }

    private static void assertOriginalMultilock(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange event,
                                               int frame, List<Integer> destinationTypes, List<Integer> destinationParams) {
        assertEquals(40, event.getTypeId()); assertEquals(frame, event.getStartFrame()); assertEquals(frame, event.getEndFrame());
        assertEquals(1, event.getFlag()); assertEquals(0, event.getInt1());
        assertEquals(1, event.getBheInfoCollectionList1().size()); assertEquals(1, event.getBheInfoCollectionList2().size());
        var condition = event.getBheInfoCollectionList1().get(0);
        assertEquals(0, condition.getInt1()); assertEquals(List.of(2, 9, 8, 5), condition.getTypeList());
        assertEquals(List.of(0), condition.getParamList()); assertEquals(List.of(0, 0), condition.getIntList3());
        assertEquals(List.of(), condition.getIntList4()); assertEquals(0, condition.getInt2());
        var destination = event.getBheInfoCollectionList2().get(0);
        assertEquals(16, destination.getInt1()); assertEquals(destinationTypes, destination.getTypeList());
        assertEquals(destinationParams, destination.getParamList()); assertEquals(List.of(), destination.getIntList3());
        assertEquals(List.of(), destination.getIntList4()); assertEquals(0, destination.getInt2());
    }

    private static Waz.Skill family(Waz main, int level) {
        List<Waz.Skill> matches = main.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> ENGLISH.get(level).equals(s.getSkillNameEnglish()) && JAPANESE.get(level).equals(s.getSkillNameJapanese())).toList();
        assertEquals(1, matches.size(), "unique exact Sou cursed-blade identity: " + ENGLISH.get(level));
        return matches.get(0);
    }

    private static com.giga.nexas.dto.bhe.waz.Waz.Skill rawFamily(Fixture f, int level) {
        var matches = f.raw().getWazByFileName().get("sou.waz").getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> ENGLISH.get(level).equals(s.getSkillNameEnglish()) && JAPANESE.get(level).equals(s.getSkillNameJapanese())).toList();
        assertEquals(1, matches.size());
        return matches.get(0);
    }

    private static com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange rawChange(Fixture f, int level, int phase, int ordinal) {
        var slots = rawFamily(f, level).getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(82).equals(u.getUnitQuantity())).toList();
        assertEquals(1, slots.size());
        return (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventChange) slots.get(0).getSkillInfoObjectList().get(ordinal);
    }

    private static SkillUnit unit(Waz.Skill skill, int phase, int number) {
        var slots = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(number).equals(u.getUnitQuantity())).toList();
        assertEquals(1, slots.size());
        return slots.get(0);
    }

    private static List<CEventChange> changes(Waz.Skill skill, int phase) {
        SkillUnit slot = unit(skill, phase, 71);
        assertTrue(slot.getSkillInfoUnknownList().isEmpty(), "there are no FF records in the Sou63 Change slot");
        return slot.getSkillInfoObjectList().stream().map(e -> assertInstanceOf(CEventChange.class, e)).toList();
    }

    private static List<List<Integer>> suffix(Waz.Skill skill) {
        return skill.getSkillSuffixList().stream().map(s -> List.of(s.getInt1(), s.getInt2())).toList();
    }

    private static void syncMainCount(Fixture f) {
        f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.mainGroup()).setParam(f.main().getSkillList().size());
        f.context().getGrpAppendPlan().getTargetWazSkillCountByGroupIndex().put(f.mainGroup(), f.main().getSkillList().size());
    }

    private static Snapshot snapshot(Fixture f) throws Exception {
        return new Snapshot(digest(f.main()), preservedGraphs(f));
    }

    private static Map<String, String> preservedGraphs(Fixture f) throws Exception {
        Map<String, String> graphs = new LinkedHashMap<>();
        graphs.put("source", digest(f.raw())); graphs.put("mek", digest(f.context().getReboundMek()));
        graphs.put("selected", digest(f.context().getSelectedPackage()));
        graphs.put("common-plan", digest(f.context().getConvertedBundle().getCommonProjectileAppendPlan()));
        graphs.put("private-plan", digest(f.context().getGrpAppendPlan()));
        graphs.put("groups", digest(f.context().getBaseline().getWazaGroupGrp()));
        for (var entry : f.context().getBaseline().getWazByFileName().entrySet())
            if (!"sou.waz".equalsIgnoreCase(entry.getKey())) graphs.put("public:" + entry.getKey(), digest(entry.getValue()));
        return graphs;
    }

    private static void assertSourceFilesUnchanged(Fixture f) throws Exception {
        for (var entry : f.sourceFiles().entrySet()) assertArrayEquals(entry.getValue(), Files.readAllBytes(entry.getKey()), "read-only original: " + entry.getKey());
    }

    private byte[] writeWaz(Waz waz, String label) throws Exception {
        Path path = output.resolve(label + "-" + sequence++ + ".waz");
        new BsdxBinService().generate(path.toString(), waz, CHARSET);
        return Files.readAllBytes(path);
    }

    private static TsukuyomiRawSourceBundle loadCommonSource(BheBinService service) throws Exception {
        TsukuyomiRawSourceBundle raw = new TsukuyomiRawSourceBundle();
        raw.setWazaGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.WazaGroupGrp) service.parse(resolve(BHE.resolve("grp"), "WazaGroup.grp").toString(), CHARSET).getData());
        raw.setSpriteGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SpriteGroupGrp) service.parse(resolve(BHE.resolve("grp"), "SpriteGroup.grp").toString(), CHARSET).getData());
        raw.setSeGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SeGroupGrp) service.parse(resolve(BHE.resolve("grp"), "SeGroup.grp").toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileWazFiles())
            raw.getCommonProjectileWazByFileName().put(name, (com.giga.nexas.dto.bhe.waz.Waz) service.parse(resolve(BHE.resolve("waz"), name).toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileSpmFiles())
            raw.getCommonProjectileSpmByFileName().put(name, (com.giga.nexas.dto.bhe.spm.Spm) service.parse(resolve(BHE.resolve("spm"), name).toString(), CHARSET).getData());
        return raw;
    }

    private static TsukuyomiBsdxBaselineBundle loadBaseline() throws Exception {
        BsdxBinService service = new BsdxBinService();
        TsukuyomiBsdxBaselineBundle b = new TsukuyomiBsdxBaselineBundle();
        b.setWazaGroupGrp((WazaGroupGrp) service.parse(resolve(DX.resolve("grp"), "WazaGroup.grp").toString(), CHARSET).getData());
        b.setSpriteGroupGrp((SpriteGroupGrp) service.parse(resolve(DX.resolve("grp"), "SpriteGroup.grp").toString(), CHARSET).getData());
        b.setSeGroupGrp((SeGroupGrp) service.parse(resolve(DX.resolve("grp"), "SeGroup.grp").toString(), CHARSET).getData());
        b.setBatVoiceGrp((BatVoiceGrp) service.parse(resolve(DX.resolve("grp"), "BatVoice.grp").toString(), CHARSET).getData());
        b.setProgramMaterialGrp((ProgramMaterialGrp) service.parse(resolve(DX.resolve("grp"), "ProgramMaterial.grp").toString(), CHARSET).getData());
        b.setMapGroupGrp((MapGroupGrp) service.parse(resolve(DX.resolve("grp"), "MapGroup.grp").toString(), CHARSET).getData());
        CommonProjectileTestSupport.loadBsdxHostCommonResources(b);
        return b;
    }

    private static void rebindWazaSelects(Object node, BheResourceIndexResolver resolver, Set<Object> seen) throws Exception {
        if (node == null || node instanceof Number || node instanceof String || node instanceof Boolean || !seen.add(node)) return;
        if (node instanceof CEventSe se && se.getByteDataList() != null) {
            List<byte[]> rebound = null;
            for (int i = 0; i < se.getByteDataList().size(); i++) {
                byte[] source = se.getByteDataList().get(i);
                if (source == null || source.length < 8) continue;
                var pair = java.nio.ByteBuffer.wrap(source).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                if (pair.getInt(0) != 16 || pair.getInt(4) != 4) continue;
                var target = resolver.resolveSe(16, 4);
                byte[] independent = source.clone();
                var bytes = java.nio.ByteBuffer.wrap(independent).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                bytes.putInt(0, target.targetGroupIndex()); bytes.putInt(4, target.targetItemIndex());
                if (rebound == null) rebound = new ArrayList<>(se.getByteDataList());
                rebound.set(i, independent);
            }
            if (rebound != null) se.setByteDataList(rebound);
            return;
        }
        if (node instanceof CEventWazaSelect ref && ref.getWazFileNo() != null && ref.getWazFileNo() >= 0) {
            int group = ref.getWazFileNo();
            ref.setWazSequenceNo(resolver.resolveWazSkillIndex(group, ref.getWazSequenceNo()));
            ref.setWazFileNo(resolver.resolveWazGroupIndex(group));
            return;
        }
        if (node instanceof Collection<?> values) { for (Object value : values) rebindWazaSelects(value, resolver, seen); return; }
        if (node instanceof Map<?, ?> values) { for (Object value : values.values()) rebindWazaSelects(value, resolver, seen); return; }
        if (!node.getClass().getName().startsWith("com.giga.nexas.dto.")) return;
        for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
            field.setAccessible(true); rebindWazaSelects(field.get(node), resolver, seen);
        }
    }

    private static void collectIdentities(Object node, Set<Object> seen) throws Exception {
        if (node == null || node instanceof Number || node instanceof String || node instanceof Boolean || !seen.add(node)) return;
        if (node instanceof Collection<?> values) { for (Object value : values) collectIdentities(value, seen); return; }
        if (!node.getClass().getName().startsWith("com.giga.nexas.dto.")) return;
        for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
            field.setAccessible(true); collectIdentities(field.get(node), seen);
        }
    }

    private static Path resolve(Path directory, String name) throws Exception {
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile).filter(p -> name.equalsIgnoreCase(p.getFileName().toString())).findFirst().orElseThrow();
        }
    }

    private static <T> T copy(T value, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(value), type); }
        catch (java.io.IOException error) { throw new IllegalStateException("independent test graph copy failed", error); }
    }

    private static String digest(Object value) throws Exception {
        // Preserved views must retain even source parser metadata; only expected-vs-readback WAZ comparisons normalize annotations.
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(value)));
    }

    private static JsonNode payload(Object value) {
        JsonNode tree = JSON.valueToTree(value);
        stripMetadata(tree);
        return tree;
    }

    private static void stripMetadata(JsonNode node) {
        // File labels and parser annotations are not serialized WAZ behavior.
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description", "fileName", "extensionName"));
        node.forEach(SouCursedBladeSingleTargetTest::stripMetadata);
    }

    private record Snapshot(String mainSha256, Map<String, String> preserved) { }

    private record Fixture(FollowupMekaContext context, TsukuyomiRawSourceBundle raw, int mainGroup, Map<Path, byte[]> sourceFiles) {
        Waz main() { return context.getReboundWaz(); }
    }
}
