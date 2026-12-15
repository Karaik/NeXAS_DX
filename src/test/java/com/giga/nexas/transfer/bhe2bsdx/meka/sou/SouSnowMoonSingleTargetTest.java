package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Real source/public-role regression for Sou135; finite packet budgets are static, not runtime validation. */
@Execution(ExecutionMode.SAME_THREAD)
class SouSnowMoonSingleTargetTest {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String CHARSET = "windows-31j";
    private static final Path BHE = Path.of("src/main/resources/game/bhe");
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final List<String> ENGLISH = List.of("SETUGEKKA01", "SETUGEKKA02", "SETUGEKKA03");
    private static final List<String> JAPANESE = List.of("雪月花Lv1", "雪月花Lv2", "雪月花Lv3");
    private static final String PUBLIC_JP = "★蒼：雪月花凍結2";
    private static final String PUBLIC_EN = "0340";

    @TempDir Path output;
    private int sequence;

    @Test
    void everySourceBudgetHasAFullAreaFallbackAndTwoExclusiveMeasuredDividers() throws Exception {
        Fixture f = fixture();
        SouSnowMoonSingleTargetFixer.fix(f.context());
        var sourceCallers = IntStream.range(0, ENGLISH.size()).mapToObj(level -> family(f.main(), level)).toList();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int level = 0; level < 3; level++) {
            var source = sourceCallers.get(level);
            Map<Integer, Integer> framesByBudget = new HashMap<>();
            for (var item : unit(source, 1, 71).getSkillInfoObjectList()) {
                var route = (CEventChange) item;
                int phase = route.getBsdxInfoCollectionList2().get(0).getParamList().get(0);
                var shot = effect(source, phase, 0);
                framesByBudget.put(inner(shot, 36, CEventVal.class).getInt4(), shot.getStartFrame());
            }
            assertFalse(framesByBudget.isEmpty());
            var caller = family(f.main(), level);
            var variants = caller.getPhasesInfo().stream().skip(3)
                    .map(p -> p.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 48)
                            .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventEffect.class::cast).toList())
                    .toList();
            assertEquals(framesByBudget.size(), variants.stream().filter(s -> s.size() == 1).count(),
                    "every real charge has one whole-area release when a second actual victim is absent");
            assertEquals(3L * framesByBudget.size(), variants.stream().filter(s -> s.size() == 2).count());
            var shotsByBudget = new java.util.TreeMap<Integer,List<List<CEventEffect>>>();
            for (var shots : variants) {
                int budget = inner(shots.get(0), 36, CEventVal.class).getInt4();
                shotsByBudget.computeIfAbsent(budget, unused -> new ArrayList<>()).add(shots);
                for (var shot : shots) {
                    assertEquals(framesByBudget.get(budget), shot.getStartFrame());
                    assertEquals(budget, inner(shot, 36, CEventVal.class).getInt4());
                    assertEquals(1, inner(shot, 4, CEventValRandom.class).getInt5());
                    var child = f.host().getSkillList().get(referenceObject(shot).getWazSequenceNo());
                    assertEquals(1, unit(child, 3, 41).getSkillInfoObjectList().size());
                }
            }
            assertEquals(framesByBudget.keySet(), shotsByBudget.keySet());
            for (var modes : shotsByBudget.values())
                assertEquals(List.of(1,2,2,2), modes.stream().map(List::size).sorted().toList());
        }
    }

    @Test
    void nativeChargeRouterRejectsAnUnqualifiedOrOutOfRangeSecondTargetAtEveryBudget() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int level = 0; level < 3; level++) {
            var caller = family(f.main(), level);
            var rules = unit(caller, 1, 71).getSkillInfoObjectList().stream().map(CEventChange.class::cast).toList();
            int count = rules.size() / 5;
            for (int rank = 0; rank < count; rank++) {
                int offset = 5 * rank;
                int counter = rank == 0 ? 4 : rules.get(offset - 5).getBsdxInfoCollectionList1().get(0).getParamList().get(0) + 1;
                int single = rules.get(offset + 3).getBsdxInfoCollectionList2().get(0).getParamList().get(0);
                assertEquals(single, selectedAdaptivePhase(rules, counter, null));
                assertEquals(single, selectedAdaptivePhase(rules, counter, 0));
                for (int layout = 1; layout <= 3; layout++) {
                    int preferred = rules.get(offset + layout - 1).getBsdxInfoCollectionList2().get(0).getParamList().get(0);
                    assertEquals(preferred, selectedAdaptivePhase(rules, counter, SouSnowMoonTargetScout.code(layout, rank, count)));
                    assertEquals(preferred, selectedAdaptivePhase(rules, counter, SouSnowMoonTargetScout.code(layout, 0, count)));
                    if (rank + 1 < count) {
                        assertEquals(single, selectedAdaptivePhase(rules, counter, SouSnowMoonTargetScout.code(layout, rank + 1, count)));
                    }
                }
            }
        }
    }

    private static int selectedAdaptivePhase(List<CEventChange> rules, int charge, Integer certificate) {
        for (CEventChange rule : rules) {
            boolean ok = true;
            for (var c : rule.getBsdxInfoCollectionList1()) {
                var types = c.getTypeList();
                var args = c.getParamList();
                boolean value;
                if (types.equals(List.of(0))) value = true;
                else if (types.equals(List.of(2, 0, 0, 2)) && c.getIntList3().equals(List.of(0, 0)))
                    value = charge <= args.get(0);
                else if (types.equals(List.of(2, 1, 0)) && c.getIntList3().equals(List.of(14, 0)))
                    value = certificate == null;
                else if (types.equals(List.of(2, 0, 0, 6)) && c.getIntList3().equals(List.of(14, 0)))
                    value = certificate != null && args.get(0) <= certificate && certificate <= args.get(1);
                else throw new AssertionError("Unexpected release predicate " + c);
                ok &= c.getInt2() == 0 ? value : !value;
            }
            if (ok) return rule.getBsdxInfoCollectionList2().get(0).getParamList().get(0);
        }
        throw new AssertionError("Missing release for charge " + charge + " and certificate " + certificate);
    }

    @Test
    void allNonDamagingObserversEndWhenTheirActualOwningSnowActionEnds() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        for (int level = 0; level < 3; level++) {
            var owner = family(f.main(), level);
            var expected = List.of(f.context().getReboundMek().getMekBasicInfo().getWazFileSequence(),
                    f.main().getSkillList().indexOf(owner));
            var observers = f.host().getSkillList().stream().filter(s -> s != null && s.getSkillNameEnglish() != null
                    && s.getSkillNameEnglish().endsWith("_" + owner.getSkillNameEnglish())
                    && (s.getSkillNameEnglish().startsWith("DX_SOU_SNOW_SCOUT_")
                        || s.getSkillNameEnglish().startsWith("DX_SOU_SNOW_ROUTER_")
                        || s.getSkillNameEnglish().contains("_STATION_"))).toList();
            assertEquals(4, observers.size());
            for (var observer : observers) for (int phase = 0; phase < observer.getPhaseQuantity(); phase++) {
                var changes = unit(observer, phase, 71).getSkillInfoObjectList();
                var rule = (CEventChange) changes.get(0);
                assertEquals(1, rule.getInt1(), "OR terminates for a missing root or a changed owning weapon");
                assertEquals(List.of(0,2), rule.getBsdxInfoCollectionList2().get(0).getTypeList());
                assertEquals(2, rule.getBsdxInfoCollectionList1().size());
                var absent = rule.getBsdxInfoCollectionList1().get(0);
                var changed = rule.getBsdxInfoCollectionList1().get(1);
                assertEquals(List.of(2,1,0), absent.getTypeList());
                assertEquals(List.of(3,0), absent.getIntList3());
                assertEquals(List.of(2,1,13), changed.getTypeList());
                assertEquals(List.of(3,0), changed.getIntList3());
                assertEquals(expected, changed.getParamList());
                assertEquals(1, changed.getInt2());
                for (var other : changes) assertTrue(other.getEndFrame() <= rule.getEndFrame());
            }
        }
    }

    @Test
    void anExtendedScoutPhaseKeepsItsAuthoredWindowAndOwnerCleanupOnReentry() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        String name = SouSnowMoonTargetScout.routerName(family(f.main(), 2).getSkillNameEnglish());
        var skills = f.host().getSkillList();
        var original = skills.stream().filter(s -> s != null && name.equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        int index = skills.indexOf(original);
        var rules = unit(original, 0, 71).getSkillInfoObjectList();
        int previousEnd = rules.get(0).getEndFrame();
        int authoredEnd = previousEnd + 12;
        rules.get(rules.size() - 1).setEndFrame(authoredEnd);
        SouSnowMoonSingleTargetFixer.installTargetCapture(f.context());
        var upgraded = f.host().getSkillList().get(index);
        var updated = unit(upgraded, 0, 71).getSkillInfoObjectList();
        assertEquals(authoredEnd, updated.get(0).getEndFrame());
        assertEquals(authoredEnd, updated.get(updated.size() - 1).getEndFrame());
        assertEquals(previousEnd, rules.get(0).getEndFrame());
        assertEquals(rules.size(), updated.size());
        SouSnowMoonSingleTargetFixer.installTargetCapture(f.context());
        assertSame(upgraded, f.host().getSkillList().get(index));
    }

    @Test
    void upgradesAlreadyPairedV5ThenKeepsTheParsedGraphOnReentry() throws Exception {
        Fixture f = fixture();
        SouSnowMoonSingleTargetFixer.fix(f.context());
        var callers = IntStream.range(0, 3).mapToObj(level -> f.main().getSkillList().indexOf(family(f.main(), level))).toList();
        var field = (CEventSprite) unit(f.host().getSkillList().get(f.publicField()), 0, 0).getSkillInfoObjectList().get(0);
        String spriteName = f.context().getBaseline().getSpriteGroupGrp().getSpriteList().get(field.getSpmFileSequence()).getSpriteFileName();
        var spriteEntry = f.context().getBaseline().getSpmByFileName().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(spriteName)).findFirst().orElseThrow();
        int source = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        var plan = f.context().getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceEnd = plan.getSourceWazIndexToTargetSkillBase().get(source) + plan.getSourceWazIndexToTargetSkillCount().get(source);
        var worm = f.host().getSkillList().stream().filter(s -> "0334".equals(s.getSkillNameEnglish())
                && "★蒼：フレアシーカー：虫".equals(s.getSkillNameJapanese())).findFirst().orElseThrow();
        var contact = (CEventSprite) unit(worm, 1, 0).getSkillInfoObjectList().get(0);
        Spm v5 = SouSnowMoonTargetCapture.installHalves(f.main(), callers, f.host(), f.hostGroup(), sourceEnd,
                spriteEntry.getValue(), publicController(f), contact);
        assertNotNull(v5);
        spriteEntry.setValue(v5);
        syncHostCount(f);
        int previousSize = f.host().getSkillList().size();
        int previousFirst = referenceObject(effect(family(f.main(), 2), 3, 0)).getWazSequenceNo();
        assertNull(SouSnowMoonTargetCapture.installHalves(f.main(), callers, f.host(), f.hostGroup(), sourceEnd,
                v5, publicController(f), contact));

        SouSnowMoonSingleTargetFixer.installTargetCapture(f.context());
        assertTrue(f.host().getSkillList().size() > previousSize);
        assertEquals(previousFirst, referenceObject(effect(family(f.main(), 2), 3, 0)).getWazSequenceNo());
        var finalMain = f.main().getSkillList();
        var finalHost = f.host().getSkillList();
        var finalShape = spriteEntry.getValue();
        assertNotSame(v5, finalShape);
        SouSnowMoonSingleTargetFixer.installTargetCapture(f.context());
        assertSame(finalMain, f.main().getSkillList());
        assertSame(finalHost, f.host().getSkillList());
        assertSame(finalShape, spriteEntry.getValue());
    }

    @Test
    void ordinaryFreshCastChargeMustNotCollapseIntoTheShortTapBudget() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz parsed = readback(f.main(), "ordinary-charge");
        // Live B replay: the fresh Lv3 cast provided1000 charge and consumed100 on each of10 held updates.
        // The source counter periods3/2/1 therefore yield4/5/10 increments, not a common16-wide zero bin.
        int[] counters = {8, 9, 14};
        int[] budgets = {84, 85, 90};
        for (int level = 0; level < 3; level++) {
            assertEquals(80, inner(selectedRelease(family(parsed, level), 4), 36, CEventVal.class).getInt4());
            assertEquals(budgets[level], inner(selectedRelease(family(parsed, level), counters[level]), 36, CEventVal.class).getInt4(),
                    "ordinary held charge must extend the actual child budget instead of selecting the same80 as a tap");
        }
    }

    @Test
    void chargedReleaseEmitsTwoOwnedControllersWithSeparateCaptureAndFiniteExpiry() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz main = readback(f.main(), "paired-main");
        Waz host = readback(f.host(), "paired-host");
        for (int level = 0; level < 3; level++) {
            for (int phase = 3; phase < family(main, level).getPhasesInfo().size(); phase++) {
                List<SkillInfoObject> shots = unit(family(main, level), phase, 48).getSkillInfoObjectList();
                if (shots.size() == 1) continue; // Covered separately by the full-area, unqualified release test.
                assertEquals(2, shots.size(), "a certified pair has independent controllers");
                var left = (CEventEffect) shots.get(0);
                var right = (CEventEffect) shots.get(1);
                assertNotEquals(referenceObject(left).getWazSequenceNo(), referenceObject(right).getWazSequenceNo());
                assertEquals(inner(left, 36, CEventVal.class).getInt4(), inner(right, 36, CEventVal.class).getInt4());
                for (CEventEffect shot : List.of(left, right)) {
                    assertEquals(1, shot.getInt1());
                    assertEquals(1, inner(shot, 4, CEventValRandom.class).getInt5());
                    Waz.Skill receiver = host.getSkillList().get(referenceObject(shot).getWazSequenceNo());
                    assertEquals(8, receiver.getPhaseQuantity());
                    var finish = (CEventChange) unit(receiver, 3, 71).getSkillInfoObjectList().get(0);
                    assertEquals(List.of(0, 2), finish.getBsdxInfoCollectionList2().get(0).getTypeList());
                    for (int entry : List.of(1, 2)) {
                        assertEquals(1, unit(receiver, entry, 41).getSkillInfoObjectList().size());
                        var capture = (CEventMove) unit(receiver, entry + 3, 14).getSkillInfoObjectList().get(0);
                        assertEquals(List.of(11, 0), capture.getBsdxInfoCollectionList2().get(0).getIntList3());
                        var track = (CEventMove) unit(receiver, entry + 5, 14).getSkillInfoObjectList().get(0);
                        assertEquals(List.of(0), track.getBsdxInfoCollectionList2().get(0).getTypeList());
                        assertEquals(1, unit(receiver, entry + 5, 41).getSkillInfoObjectList().size());
                    }
                    assertEquals(1, unit(receiver, 3, 41).getSkillInfoObjectList().size());
                }
            }
        }
        assertSourceFilesUnchanged(f);
    }

    @Test
    void reentryRejectsAPairedControllerWhoseFinalHitWouldEnterCaptureAgain() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill caller = family(f.main(), 2);
        int branch = firstInput(caller, 1, 0, 4, true, false);
        var right = f.host().getSkillList().get(referenceObject(effect(caller, branch, 1)).getWazSequenceNo());
        var finish = (CEventChange) unit(right, 3, 71).getSkillInfoObjectList().get(0);
        finish.getBsdxInfoCollectionList2().get(0).setTypeList(new ArrayList<>(List.of(0, 0)));
        var priorMain = f.main().getSkillList();
        var priorHost = f.host().getSkillList();
        assertThrows(IllegalStateException.class, () -> SouSnowMoonSingleTargetFixer.installTargetCapture(f.context()));
        assertSame(priorMain, f.main().getSkillList());
        assertSame(priorHost, f.host().getSkillList());
    }

    @Test
    void originalRecoveryEndsInsteadOfFallingIntoAnAppendedReleaseBranch() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz parsed = readback(f.main(), "recovery-exit");
        for (int level = 0; level < 3; level++) {
            Waz.Skill main = family(parsed, level);
            CEventEffect release = selectedRelease(main, 4);
            int branch = java.util.stream.IntStream.range(0, main.getPhasesInfo().size())
                    .filter(p -> main.getPhasesInfo().get(p).getSkillUnitCollection().stream()
                            .anyMatch(u -> u.getUnitQuantity() == 48 && u.getSkillInfoObjectList().contains(release))).findFirst().orElseThrow();
            assertEquals(2, firstInput(main, branch, 3, 4, true, false));
            assertEquals(main.getPhasesInfo().size(), firstInput(main, 2, 59, 4, true, false),
                    "single START must end after recovery; NEXT would re-enter appended phase3 and release forever");
        }
    }

    @Test
    void releaseUsesTheLiveChargeCounterUntilTheCapturedHitBudgetExpires() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz parsedMain = readback(f.main(), "charge-main");
        Waz parsedHost = readback(f.host(), "charge-host");
        for (int level = 0; level < 3; level++) {
            CEventEffect shortRelease = selectedRelease(family(parsedMain, level), 4);
            CEventEffect longRelease = selectedRelease(family(parsedMain, level), 36);
            int maximumIncrement = List.of(80, 120, 240).get(level);
            CEventEffect maximumRelease = selectedRelease(family(parsedMain, level), 4 + maximumIncrement);
            assertEquals(80, inner(shortRelease, 36, CEventVal.class).getInt4(), "short charge must carry the source freeze budget, not zero");
            assertEquals(112, inner(longRelease, 36, CEventVal.class).getInt4(), "the branch must read the current main counter before emission");
            assertEquals(80 + maximumIncrement, inner(maximumRelease, 36, CEventVal.class).getInt4(), "cover one full native heat allocation, including the second hold phase");
            for (int increments = 0; increments <= maximumIncrement; increments++) {
                int actual = inner(selectedRelease(family(parsedMain, level), 4 + increments), 36, CEventVal.class).getInt4();
                assertTrue(actual <= 80 + increments && actual >= 80 + increments - 15, "adjacent branch quantization must not create a larger gap");
            }
            for (CEventEffect release : List.of(shortRelease, longRelease, maximumRelease)) {
                int budget = inner(release, 36, CEventVal.class).getInt4();
                Waz.Skill child = parsedHost.getSkillList().get(referenceObject(release).getWazSequenceNo());
                int opening = firstInput(child, 0, 0, budget, true, false);
                assertTrue(opening == 1 || opening == 2);
                int hold = opening + 5;
                CEventVal decrement = assertInstanceOf(CEventVal.class, unit(child, hold, 35).getSkillInfoObjectList().get(0));
                for (int contact = 1; contact <= 4; contact++) {
                    int remaining = budget;
                    for (var spent : unit(child, opening, 35).getSkillInfoObjectList()) {
                        if (spent.getStartFrame() <= contact) remaining = applyScalar((CEventVal) spent, remaining);
                    }
                    int grace = decrement.getStartFrame();
                    assertEquals(-1, firstInput(child, hold, grace, remaining, true, false),
                            "a live victim must keep receiving the original held reaction");
                    int clock = grace;
                    for (int step = 0; remaining > 0 && step < budget; step++) {
                        remaining = applyScalar(decrement, remaining);
                        clock++;
                    }
                    assertEquals(0, remaining, "the native decrement must exhaust the budget");
                    assertEquals(budget + 20, contact + 1 + clock, "capture must preserve the original expiry");
                    assertEquals(3, firstInput(child, hold, grace, remaining, true, false));
                    assertEquals(3, firstInput(child, hold, grace, budget, false, false));
                }
            }
        }
    }

    @Test
    void bothOpeningHalvesCoverTheOriginalAreaAndKeepTheirOwnFiniteHit() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill main = family(f.main(), 2);
        int branch = firstInput(main, 1, 0, 4, true, false);
        List<SkillInfoObject> shots = unit(main, branch, 48).getSkillInfoObjectList();
        List<List<Spm.SPMHitArea>> sides = new ArrayList<>();
        Path file = output.resolve("snow-area.spm");
        BsdxBinService service = new BsdxBinService();
        var legacyField = f.host().getSkillList().get(f.publicField());
        var group = ((CEventSprite) unit(legacyField, 0, 0).getSkillInfoObjectList().get(0)).getSpmFileSequence();
        String filename = f.context().getBaseline().getSpriteGroupGrp().getSpriteList().get(group).getSpriteFileName();
        var geometry = f.context().getBaseline().getSpmByFileName().entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(filename)).findFirst().orElseThrow().getValue();
        service.generate(file.toString(), geometry, CHARSET);
        Spm parsed = (Spm) service.parse(file.toString(), CHARSET).getData();
        for (SkillInfoObject row : shots) {
            CEventEffect emission = (CEventEffect) row;
            Waz.Skill child = f.host().getSkillList().get(referenceObject(emission).getWazSequenceNo());
            CEventSprite sprite = (CEventSprite) unit(child, 1, 0).getSkillInfoObjectList().get(0);
            assertEquals(group, sprite.getSpmFileSequence());
            int page = parsed.getAnimData().get(sprite.getActionGroupNumber()).getPatData().get(sprite.getActionNumber()).getPageNo().get(0);
            sides.add(parsed.getPageData().get(page).getHitRects());
            assertEquals(1, inner(emission, 4, CEventValRandom.class).getInt5());
            assertTrue(unit(child, 1, 48).getSkillInfoObjectList().stream().map(CEventEffect.class::cast).noneMatch(e -> e.getInt1() == 1));
        }
        assertEquals(2, sides.size());
        assertTrue(insideAnyArea(sides.get(0), -100, 0, 0));
        assertFalse(insideAnyArea(sides.get(0), 100, 0, 0));
        assertTrue(insideAnyArea(sides.get(1), 100, 0, 0));
        assertFalse(insideAnyArea(sides.get(1), -100, 0, 0));
        assertTrue(sides.stream().anyMatch(side -> insideAnyArea(side, 0, 0, 0)));
        assertTrue(sides.stream().noneMatch(side -> insideAnyArea(side, 400, 0, 0) || insideAnyArea(side, 0, 0, 400)));
    }

    @Test
    void existingSingleAreaInstallationIsUpgradedAtItsActualTailWithoutChangingSharedAssets() throws Exception {
        Fixture f = fixture();
        SouSnowMoonSingleTargetFixer.fix(f.context());
        CEventEffect legacy = selectedRelease(family(f.main(), 2), 4);
        int left = referenceObject(legacy).getWazSequenceNo();
        assertEquals(4, f.host().getSkillList().get(left).getPhaseQuantity());
        var unrelated = copy(publicController(f), Waz.Skill.class);
        unrelated.setSkillNameEnglish("UNRELATED_AFTER_ORIGINAL_SNOW");
        f.host().getSkillList().add(unrelated);
        syncHostCount(f);
        int priorCount = f.host().getSkillList().size();
        var originalShared = f.host().getSkillList().get(f.publicController());
        JsonNode before = payload(originalShared);
        var sprite = (CEventSprite) unit(f.host().getSkillList().get(left), 1, 0).getSkillInfoObjectList().get(0);
        String spriteFile = f.context().getBaseline().getSpriteGroupGrp().getSpriteList().get(sprite.getSpmFileSequence()).getSpriteFileName();
        var spriteEntry = f.context().getBaseline().getSpmByFileName().entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(spriteFile)).findFirst().orElseThrow();
        Spm previousGeometry = spriteEntry.getValue();
        String previousSpriteDigest = digest(previousGeometry);
        SouSnowMoonSingleTargetFixer.installTargetCapture(f.context());
        assertNotSame(previousGeometry, f.context().getBaseline().getSpmByFileName().get(spriteEntry.getKey()));
        assertEquals(previousSpriteDigest, digest(previousGeometry));
        int branch = firstInput(family(f.main(), 2), 1, 0, 4, true, false);
        var shots = unit(family(f.main(), 2), branch, 48).getSkillInfoObjectList();
        assertEquals(left, referenceObject((CEventEffect) shots.get(0)).getWazSequenceNo());
        assertTrue(referenceObject((CEventEffect) shots.get(1)).getWazSequenceNo() >= priorCount);
        assertSame(unrelated, f.host().getSkillList().get(priorCount - 1));
        assertSame(originalShared, f.host().getSkillList().get(f.publicController()));
        assertEquals(before, payload(originalShared));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void preparationStopsOnReleaseOrOwnerRemovalAndASecondCastStartsWithAFreshBudget() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill caller = family(f.main(), 2);
        Waz.Skill preparation = f.host().getSkillList().get(referenceObject(effect(caller, 0, 2)).getWazSequenceNo());
        assertTrue(unit(preparation, 0, 71).getSkillInfoObjectList().stream().map(CEventChange.class::cast)
                .flatMap(c -> c.getBsdxInfoCollectionList1().stream()).anyMatch(c -> c.getTypeList().equals(List.of(2, 8, 7))),
                "the area preparation must end when the main actor releases it");
        assertEquals(-1, firstInput(preparation, 0, 0, 0, true, false));
        assertEquals(1, firstInput(preparation, 0, 0, 0, true, true));
        assertEquals(1, firstInput(preparation, 0, 0, 0, false, false));
        assertEquals(1, firstInput(preparation, 0, 0, 0, true, false, false), "cancellation to another entry0 skill must not strand the field");
        for (int cast = 0; cast < 2; cast++) {
            CEventEffect release = selectedRelease(caller, 4);
            assertEquals(80, inner(release, 36, CEventVal.class).getInt4(), "no target or previous cast is needed to initialize a finite budget");
        }
    }

    private Waz readback(Waz value, String name) throws Exception {
        Path file = output.resolve(name + ".waz");
        BsdxBinService service = new BsdxBinService();
        service.generate(file.toString(), value, CHARSET);
        return (Waz) service.parse(file.toString(), CHARSET).getData();
    }

    private static CEventEffect selectedRelease(Waz.Skill main, int mainCounter) {
        int phase = 1;
        if (main.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .noneMatch(u -> u.getUnitQuantity() == 48 && !u.getSkillInfoObjectList().isEmpty()))
            phase = firstInput(main, phase, 0, mainCounter, true, false);
        assertTrue(phase >= 0, "release router must select a branch even with no enemies");
        return effect(main, phase, 0);
    }

    // Narrow evaluator for the native predicates exercised by this protocol. Unsupported grammar fails the test.
    private static int firstInput(Waz.Skill skill, int phase, int frame, int scalar, boolean parentAlive, boolean parentTurn) {
        return firstInput(skill, phase, frame, scalar, parentAlive, parentTurn, true);
    }

    private static int firstInput(Waz.Skill skill, int phase, int frame, int scalar, boolean parentAlive, boolean parentTurn, boolean sameSkill) {
        for (var value : unit(skill, phase, 71).getSkillInfoObjectList()) {
            CEventChange change = assertInstanceOf(CEventChange.class, value);
            if (frame < change.getStartFrame() || frame > change.getEndFrame()) continue;
            var conditions = change.getBsdxInfoCollectionList1();
            boolean match = change.getInt1() == 1 ? conditions.stream().anyMatch(c -> condition(c, scalar, parentAlive, parentTurn, sameSkill))
                    : conditions.stream().allMatch(c -> condition(c, scalar, parentAlive, parentTurn, sameSkill));
            if (match) {
                var target = change.getBsdxInfoCollectionList2().get(0);
                if (target.getTypeList().equals(List.of(0, 1))) return target.getParamList().get(0);
                if (target.getTypeList().equals(List.of(0, 0))) return phase + 1;
                if (target.getTypeList().equals(List.of(0, 2))) return skill.getPhasesInfo().size();
                fail("unsupported destination " + target);
            }
        }
        return -1;
    }

    private static boolean condition(com.giga.nexas.dto.bsdx.BsdxInfoCollection c, int scalar, boolean parentAlive, boolean parentTurn, boolean sameSkill) {
        boolean value;
        if (c.getTypeList().equals(List.of(0))) value = true;
        else if (c.getTypeList().equals(List.of(2, 0, 0, 2))) value = scalar <= c.getParamList().get(0);
        // The original half-area assertions deliberately select the certified opposite-side branch.
        else if (c.getTypeList().equals(List.of(2, 0, 0, 6)) && c.getIntList3().equals(List.of(14, 0))) value = true;
        else if (c.getTypeList().equals(List.of(2, 1, 0))) value = !parentAlive;
        else if (c.getTypeList().equals(List.of(2, 8, 7))) value = !parentAlive || parentTurn;
        else if (c.getTypeList().equals(List.of(2, 1, 13))) value = parentAlive && sameSkill;
        else throw new AssertionError("unsupported predicate " + c);
        return c.getInt2() == 0 ? value : !value;
    }

    private static int applyScalar(CEventVal value, int scalar) {
        return value.getInt3() == 1 ? scalar + value.getInt4() : value.getInt4();
    }

    private static boolean insideAnyArea(List<Spm.SPMHitArea> areas, int x, int y, int z) {
        return areas.stream().limit(4).anyMatch(a -> {
            var r = a.getHitRect();
            return x >= r.getLeft() - 2 && x <= r.getRight() + 2 && y >= r.getTop() - 2 && y <= r.getBottom() + 2
                    && a.getUnk0() == 7 && z >= a.getUnk1() && z <= a.getUnk1() + a.getUnk2();
        });
    }

    @Test
    void privateCloneUsesTheActualTailEvenAfterAnotherUnrelatedPrivateSkillWasAppended() throws Exception {
        Fixture f = fixture();
        Waz.Skill unrelated = copy(publicController(f), Waz.Skill.class);
        unrelated.setSkillNameJapanese("試験：無関係な私有弾");
        unrelated.setSkillNameEnglish("TEST_UNRELATED_PRIVATE_TAIL");
        f.host().getSkillList().add(unrelated);
        syncHostCount(f);
        int tail = f.host().getSkillList().size();
        JsonNode prefix = payload(f.host().getSkillList());

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(tail, privateIndex(f), "never assume current package index 540");
        assertTrue(f.host().getSkillList().size() > tail);
        assertSame(unrelated, f.host().getSkillList().get(tail - 1));

        assertSourceFilesUnchanged(f);
    }

    @Test
    void repeatPreservesTheSameMainHostPrivateSkillAndNestedObjectsWithoutAnotherAppend() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill child = privateController(f);
        int installedIndex = privateIndex(f);
        Waz.Skill later = copy(publicController(f), Waz.Skill.class);
        later.setSkillNameJapanese("試験：後続の無関係な私有弾");
        later.setSkillNameEnglish("TEST_LATER_UNRELATED_PRIVATE_TAIL");
        f.host().getSkillList().add(later);
        syncHostCount(f);
        List<Waz.Skill> mainList = f.main().getSkillList(), hostList = f.host().getSkillList();
        List<Waz.Skill> mainSkills = new ArrayList<>(mainList), hostSkills = new ArrayList<>(hostList);
        Set<Object> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        collectIdentities(child, identities);
        Snapshot before = snapshot(f);
        byte[] mainBytes = writeWaz(f.main(), "repeat-main-before"), hostBytes = writeWaz(f.host(), "repeat-host-before");
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(mainList, f.main().getSkillList()); assertSame(hostList, f.host().getSkillList());
        for (int i = 0; i < mainSkills.size(); i++) assertSame(mainSkills.get(i), mainList.get(i));
        for (int i = 0; i < hostSkills.size(); i++) assertSame(hostSkills.get(i), hostList.get(i));
        assertSame(child, privateController(f));
        assertEquals(installedIndex, privateIndex(f), "an installed private child remains valid after another private tail is appended");
        assertSame(later, f.host().getSkillList().get(f.host().getSkillList().size() - 1));
        Set<Object> after = Collections.newSetFromMap(new IdentityHashMap<>());
        collectIdentities(child, after);
        for (Object identity : identities) assertTrue(after.contains(identity), "verified repeat retains every private object identity");
        assertEquals(before, snapshot(f));
        assertArrayEquals(mainBytes, writeWaz(f.main(), "repeat-main-after"));
        assertArrayEquals(hostBytes, writeWaz(f.host(), "repeat-host-after"));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void completeMainAndHostSurviveTwoRealBinaryPassesAndParsedIdempotence() throws Exception {
        Fixture f = fixture();

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill child = privateController(f);

        BsdxBinService service = new BsdxBinService();
        Waz[] originals = {f.main(), f.host()};
        Waz[] parsed = new Waz[2];
        for (int index = 0; index < originals.length; index++) {

            Path first = output.resolve("snow-" + index + "-pass1.waz"), second = output.resolve("snow-" + index + "-pass2.waz");
            service.generate(first.toString(), originals[index], CHARSET);
            Waz parsed1 = (Waz) service.parse(first.toString(), CHARSET).getData();

            service.generate(second.toString(), parsed1, CHARSET);
            parsed[index] = (Waz) service.parse(second.toString(), CHARSET).getData();
            assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));

        }
        f.context().setReboundWaz(parsed[0]);
        f.context().getBaseline().getWazByFileName().put("sou.waz", parsed[0]);
        String hostKey = f.context().getBaseline().getWazByFileName().keySet().stream().filter(f.hostName()::equalsIgnoreCase).findFirst().orElseThrow();
        f.context().getBaseline().getWazByFileName().put(hostKey, parsed[1]);
        List<Waz.Skill> mainList = f.main().getSkillList(), hostList = f.host().getSkillList();
        Waz.Skill parsedChild = privateController(f);
        Snapshot before = snapshot(f);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(mainList, f.main().getSkillList()); assertSame(hostList, f.host().getSkillList());
        assertSame(parsedChild, privateController(f));
        assertEquals(before, snapshot(f));
        assertSourceFilesUnchanged(f);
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
        raw.setTsukuyomiMek(rawMek); raw.getWazByFileName().put("sou.waz", rawMain);
        TsukuyomiBsdxBaselineBundle baseline = loadBaseline();
        TsukuyomiConvertedBundle prepared = new TsukuyomiConvertedBundle();
        new BheCommonProjectilePrepareStep().prepare(new TsukuyomiGraftRequest(), raw, baseline, prepared);
        var plan = prepared.getCommonProjectileAppendPlan();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek);
        Waz main = new BheToBsdxWazConverter().convert(rawMain);
        TsukuyomiPackageBundle selected = new TsukuyomiPackageBundle();
        selected.setTsukuyomiMek(mek); selected.getWazByFileName().put("sou.waz", copy(main, Waz.class));
        TsukuyomiGrpAppendPlan privatePlan = new TsukuyomiGrpAppendPlan();
        int mainGroup = baseline.getWazaGroupGrp().getWazaList().size();
        privatePlan.setWazaGroupIndex(mainGroup);
        privatePlan.getSourceWazGroupIndexToTargetIndex().put(rawMek.getMekBasicInfo().getWazFileSequence(), mainGroup);
        // The real Flare caller's role-private SE pair uses this nonidentity mapping; audio delivery is outside this protocol fixture.
        privatePlan.getSourceSeGroupIndexToTargetIndex().put(16, 46);
        privatePlan.getSourceSeItemIndexToTargetIndexByGroup().put(16, new LinkedHashMap<>(Map.of(4, 11)));
        rebindWazaSelects(main, new BheResourceIndexResolver(plan, privatePlan), Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "SouSnowMoonSingleTargetTest main");
        mek.getMekBasicInfo().setWazFileSequence(mainGroup);
        WazaGroupGrp.WazaGroupEntry entry = new WazaGroupGrp.WazaGroupEntry();
        entry.setExistFlag(1); entry.setWazaName("sou"); entry.setWazaCodeName("SOU"); entry.setWazaDisplayName("蒼");
        entry.setParam(main.getSkillList().size()); baseline.getWazaGroupGrp().getWazaList().add(entry);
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
        context.setSelectedPackage(selected); context.setGrpAppendPlan(privatePlan); context.setReboundMek(mek); context.setReboundWaz(main);
        // Prime the other role repairs; Snow Moon must first run through the public entry in each test.
        SouSkillGlitchFixer.INSTANCE.fix(context);
        SouHumanCannonCounterFixer.fix(context);
        SouCursedBladeSingleTargetFixer.fix(context);
        SouFlareSeekerSingleTargetFixer.fix(context);
        SouCoolGainReturnProtocolFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        SouNightmarePartyMotionFixer.fix(context);
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        assertTrue(sourceGroup >= 0);
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        int base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        var rawTama = raw.getCommonProjectileWazByFileName().get("tama05.waz");
        int attack = sourceIndex(rawTama, "★蒼：雪月花凍結", "0338");
        int controller = sourceIndex(rawTama, PUBLIC_JP, PUBLIC_EN);
        int field = sourceIndex(rawTama, "★蒼：雪月花フィールド", "0339");
        Fixture f = new Fixture(context, raw, mainGroup, hostName, hostGroup, base + attack, base + controller, base + field, controller, sourceFiles);
        assertSourceFilesUnchanged(f);
        return f;
    }

    private static int sourceIndex(com.giga.nexas.dto.bhe.waz.Waz main, String japanese, String english) {
        var matches = IntStream.range(0, main.getSkillList().size()).filter(i -> {
            var skill = main.getSkillList().get(i); return skill != null && japanese.equals(skill.getSkillNameJapanese()) && english.equals(skill.getSkillNameEnglish());
        }).boxed().toList();
        assertEquals(1, matches.size()); return matches.get(0);
    }

    private static int privateIndex(Fixture f) {
        CEventWazaSelect ref = referenceObject(selectedRelease(family(f.main(), 0), 4));
        assertEquals(f.hostGroup(), ref.getWazFileNo());
        int index = ref.getWazSequenceNo();
        assertTrue(index > f.publicController(), "main P1 must leave the public 515 prototype and select an appended private child");
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        var plan = f.context().getConvertedBundle().getCommonProjectileAppendPlan();
        assertTrue(index >= plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup) + plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup),
                "private append must remain outside the unchanged inherited BHE source slice");
        assertTrue(index >= 0 && index < f.host().getSkillList().size());
        return index;
    }

    private static Waz.Skill privateController(Fixture f) { return f.host().getSkillList().get(privateIndex(f)); }
    private static Waz.Skill publicController(Fixture f) { return f.host().getSkillList().get(f.publicController()); }

    private static Waz.Skill family(Waz main, int level) {
        var matches = main.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> JAPANESE.get(level).equals(s.getSkillNameJapanese()) && ENGLISH.get(level).equals(s.getSkillNameEnglish())).toList();
        assertEquals(1, matches.size(), "unique paired Snow Moon identity " + ENGLISH.get(level));
        return matches.get(0);
    }

    private static SkillUnit unit(Waz.Skill skill, int phase, int number) {
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(number).equals(u.getUnitQuantity())).toList();
        assertEquals(1, matches.size()); return matches.get(0);
    }

    private static CEventEffect effect(Waz.Skill skill, int phase, int ordinal) {
        return assertInstanceOf(CEventEffect.class, unit(skill, phase, 48).getSkillInfoObjectList().get(ordinal));
    }

    private static <T> T inner(CEventEffect packet, int slot, Class<T> type) {
        var matches = packet.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum())).toList();
        assertEquals(1, matches.size()); assertEquals(1, matches.get(0).getBuffer());
        return assertInstanceOf(type, matches.get(0).getData());
    }

    private static CEventWazaSelect referenceObject(CEventEffect packet) { return inner(packet, 3, CEventWazaSelect.class); }
    private static void syncHostCount(Fixture f) {
        f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).setParam(f.host().getSkillList().size());
    }

    private static Map<String, String> preservedGraphs(Fixture f) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        result.put("source", digest(f.raw())); result.put("mek", digest(f.context().getReboundMek()));
        result.put("selected", digest(f.context().getSelectedPackage()));
        result.put("common-plan", digest(f.context().getConvertedBundle().getCommonProjectileAppendPlan()));
        result.put("private-plan", digest(f.context().getGrpAppendPlan()));
        for (var entry : f.context().getBaseline().getWazByFileName().entrySet())
            if (!"sou.waz".equalsIgnoreCase(entry.getKey()) && !f.hostName().equalsIgnoreCase(entry.getKey())) result.put("public:" + entry.getKey(), digest(entry.getValue()));
        return result;
    }

    private static Snapshot snapshot(Fixture f) throws Exception {
        return new Snapshot(digest(f.main()), digest(f.host()), digest(f.context().getBaseline().getWazaGroupGrp()), preservedGraphs(f));
    }

    private static void assertSourceFilesUnchanged(Fixture f) throws Exception {
        for (var entry : f.sourceFiles().entrySet()) assertArrayEquals(entry.getValue(), Files.readAllBytes(entry.getKey()), "read-only original " + entry.getKey());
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
        node.forEach(SouSnowMoonSingleTargetTest::stripMetadata);
    }

    private record Snapshot(String main, String host, String groups, Map<String, String> preserved) { }

    private record Fixture(FollowupMekaContext context, TsukuyomiRawSourceBundle raw, int mainGroup,
                           String hostName, int hostGroup, int publicAttack, int publicController, int publicField,
                           int sourceController, Map<Path, byte[]> sourceFiles) {
        Waz main() { return context.getReboundWaz(); }
        Waz host() { return context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue(); }
    }
}
