package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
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

/** Real BHE sources, private DX target allocation, fallback timing and native binary regeneration. */
@Execution(ExecutionMode.SAME_THREAD)
class SouFlareSeekerSingleTargetTest {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String CHARSET = "windows-31j";
    private static final Path BHE = Path.of("src/main/resources/game/bhe");
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final List<String> JAPANESE = List.of("フレアシーカーLv1", "フレアシーカーLv2", "フレアシーカーLv3");
    private static final List<String> ENGLISH = List.of("E_MUSI01", "E_MUSI02", "E_MUSI03");
    private static final List<String> CARRIER_JP = List.of("★蒼：フレアシーカーLv1", "★蒼：フレアシーカーLv2", "★蒼：フレアシーカーLv3");
    private static final List<String> CARRIER_EN = List.of("0348", "0349", "0335");
    private static final String CHILD_JP = "★蒼：フレアシーカー：虫";
    private static final String CHILD_EN = "0334";

    @TempDir Path output;
    private int sequence;

    @Test
    void firstInstallUsesTheDynamicTailAndVerifiedRepeatAllowsLaterPrivateAppends() throws Exception {
        Fixture f = fixture();
        Waz.Skill earlier = copy(publicCarrier(f), Waz.Skill.class);
        earlier.setSkillNameJapanese("試験：先行私有弾"); earlier.setSkillNameEnglish("TEST_EARLIER_FLARE_TAIL");
        f.host().getSkillList().add(earlier); syncHostCount(f);
        int expectedIndex = f.host().getSkillList().size();

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill carrier = privateCarrier(f);
        assertEquals(expectedIndex, privateIndex(f));

        Waz.Skill later = copy(publicCarrier(f), Waz.Skill.class);
        later.setSkillNameJapanese("試験：後続私有弾"); later.setSkillNameEnglish("TEST_LATER_FLARE_TAIL");
        f.host().getSkillList().add(later); syncHostCount(f);
        List<Waz.Skill> mainList = f.main().getSkillList(), hostList = f.host().getSkillList();
        List<Waz.Skill> mainSkills = new ArrayList<>(mainList), hostSkills = new ArrayList<>(hostList);
        Set<Object> identities = Collections.newSetFromMap(new IdentityHashMap<>()); collectIdentities(carrier, identities);
        Snapshot before = snapshot(f);
        byte[] mainBytes = writeWaz(f.main(), "flare-repeat-main"), hostBytes = writeWaz(f.host(), "flare-repeat-host");
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(mainList, f.main().getSkillList()); assertSame(hostList, f.host().getSkillList());
        for (int i = 0; i < mainSkills.size(); i++) assertSame(mainSkills.get(i), mainList.get(i));
        for (int i = 0; i < hostSkills.size(); i++) assertSame(hostSkills.get(i), hostList.get(i));
        assertSame(carrier, privateCarrier(f)); assertEquals(expectedIndex, privateIndex(f));
        Set<Object> after = Collections.newSetFromMap(new IdentityHashMap<>()); collectIdentities(carrier, after);
        for (Object identity : identities) assertTrue(after.contains(identity));
        assertEquals(before, snapshot(f));
        assertArrayEquals(mainBytes, writeWaz(f.main(), "flare-repeat-main-again"));
        assertArrayEquals(hostBytes, writeWaz(f.host(), "flare-repeat-host-again"));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void completeMainHostAndGroupSurviveTwoBinaryPassesAndParsedIdentityRepeat() throws Exception {
        Fixture f = fixture();

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill carrier = privateCarrier(f);

        BsdxBinService service = new BsdxBinService();
        Waz[] original = {f.main(), f.host()}, parsed = new Waz[2];
        for (int index = 0; index < 2; index++) {

            Path first = output.resolve("flare-" + index + "-pass1.waz"), second = output.resolve("flare-" + index + "-pass2.waz");
            service.generate(first.toString(), original[index], CHARSET);
            Waz parsed1 = (Waz) service.parse(first.toString(), CHARSET).getData();

            service.generate(second.toString(), parsed1, CHARSET);
            parsed[index] = (Waz) service.parse(second.toString(), CHARSET).getData();
            assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));

        }
        Path group1 = output.resolve("flare-group-pass1/WazaGroup.grp");
        Path group2 = output.resolve("flare-group-pass2/WazaGroup.grp");
        service.generate(group1.toString(), f.context().getBaseline().getWazaGroupGrp(), CHARSET);
        WazaGroupGrp parsedGroup = (WazaGroupGrp) service.parse(group1.toString(), CHARSET).getData();
        service.generate(group2.toString(), parsedGroup, CHARSET);
        assertArrayEquals(Files.readAllBytes(group1), Files.readAllBytes(group2));
        assertEquals(parsed[1].getSkillList().size(), parsedGroup.getWazaList().get(f.hostGroup()).getParam());
        f.context().setReboundWaz(parsed[0]); f.context().getBaseline().getWazByFileName().put("sou.waz", parsed[0]);
        String hostKey = f.context().getBaseline().getWazByFileName().keySet().stream().filter(f.hostName()::equalsIgnoreCase).findFirst().orElseThrow();
        f.context().getBaseline().getWazByFileName().put(hostKey, parsed[1]);
        f.context().getBaseline().setWazaGroupGrp(parsedGroup);
        List<Waz.Skill> sameMain = f.main().getSkillList(), sameHost = f.host().getSkillList();
        Waz.Skill sameCarrier = privateCarrier(f); Snapshot before = snapshot(f);
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSame(sameMain, f.main().getSkillList()); assertSame(sameHost, f.host().getSkillList()); assertSame(sameCarrier, privateCarrier(f));
        assertEquals(before, snapshot(f));
        assertSourceFilesUnchanged(f);
    }

    @Test
    void assignedWormHasOneLaunchFrameBeforeTheTargetMonitorAndPreservesTheOriginalImpact() throws Exception {
        Fixture f = fixture();
        SouFlareSeekerSingleTargetFixer.fix(f.context());
        var carrier = privateCarrier(f);
        var origin = follow(f, effect(carrier, 2, 1));
        assertEquals("SOU134_LOCK_ORIGIN", origin.getSkillNameEnglish());
        var search = unit(origin, 1, 48);
        var packets = new ArrayList<CEventEffect>();
        packets.add(effect(origin, 0, 0));
        packets.addAll(search.getSkillInfoObjectList().stream().map(CEventEffect.class::cast).toList());
        var originalArea = f.raw().getCommonProjectileWazByFileName().get("tama05.waz")
                .getSkillList().get(f.sourceCarrier());
        var initial = originalArea.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam.class::isInstance)
                .map(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam.class::cast)
                .findFirst().orElseThrow().getUnitList().get(0).getData();
        int budget = ((com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal) initial).getInt4();
        assertEquals(budget, packets.size());
        assertTrue(search.getSkillInfoUnknownList().isEmpty());
        for (var packet : packets) {
            assertEquals(0, packet.getStartFrame());
            assertEquals(0, packet.getEndFrame());
            var count = inner(packet, 4, CEventValRandom.class);
            assertEquals(1, count.getInt2());
            assertEquals(1, count.getInt5());
        }
        var primary = follow(f, packets.get(0));
        var alternate = follow(f, packets.get(1));
        assertEquals("SOU134_ROCK_MARK", primary.getSkillNameEnglish());
        assertEquals("SOU134_NEAREST_MARK", alternate.getSkillNameEnglish());
        assertEquals(1, packets.stream().skip(1).map(SouFlareSeekerSingleTargetTest::reference).distinct().count());
        var worm = follow(f, effect(primary, 2, 0));
        assertSame(worm, follow(f, effect(alternate, 2, 0)));
        for (var marker : List.of(primary, alternate)) {
            var arrival = unit(marker, 0, 71).getSkillInfoObjectList().get(0);
            assertTrue(arrival.getStartFrame() > 0, "Select the target after reaching the intended search point");
            var acquisition = ((CEventChange) arrival).getBsdxInfoCollectionList2().get(0).getParamList().get(0);
            var position = (CEventTerm) unit(marker, acquisition, 11).getSkillInfoObjectList().get(0);
            assertEquals(List.of(marker == primary ? 1 : 7, 0), position.getBsdxInfoCollectionList().get(0).getIntList3());
            var admission = unit(marker, acquisition, 71).getSkillInfoObjectList().get(0);
            assertTrue(admission.getStartFrame() > position.getEndFrame());
            for (int decision : marker == primary ? List.of(1, 10) : List.of(1, 10, 11)) {
                var changes = unit(marker, decision, 71).getSkillInfoObjectList().stream().map(CEventChange.class::cast).toList();
                var fallback = changes.get(changes.size() - 1);
                assertEquals(List.of(0), fallback.getBsdxInfoCollectionList1().get(0).getTypeList());
                assertTrue(changes.subList(0, changes.size() - 1).stream()
                        .allMatch(route -> route.getEndFrame() < fallback.getStartFrame()),
                        "A same-frame unconditional fallback prevented real in-range targets from being assigned");
            }
            var shot = effect(marker, 2, 0);
            var leave = assertInstanceOf(CEventChange.class, unit(marker, 2, 71).getSkillInfoObjectList().get(0));
            assertEquals(0, shot.getStartFrame());
            assertEquals(0, shot.getEndFrame());
            assertTrue(leave.getStartFrame() > shot.getEndFrame(), "A 0-frame change can skip the only launch tick");
        }
        var sourceWorm = f.host().getSkillList().get(f.publicChild());
        var fallback = unit(origin, 2, 48).getSkillInfoObjectList();
        assertEquals(budget - 1, fallback.size());
        for (int index = 0; index < fallback.size(); index++) {
            var scatter = (CEventEffect) fallback.get(index);
            assertEquals(index, scatter.getStartFrame());
            assertEquals(index, scatter.getEndFrame());
            assertSame(sourceWorm, follow(f, scatter));
            assertTrue(scatter.getCeventEffectUnitList().stream().noneMatch(u -> u.getUnitSlotNum() == 36),
                    "The public worm must take its original scalar-zero scatter route");
        }
        for (var marker : List.of(primary, alternate)) {
            var scatter = effect(marker, 9, 0);
            assertSame(sourceWorm, follow(f, scatter));
            assertEquals(0, scatter.getStartFrame());
            assertEquals(0, scatter.getEndFrame());
            assertTrue(unit(marker, 9, 48).getSkillInfoUnknownList().isEmpty());
        }
        for (int phase : List.of(3, 4, 5)) {
            assertEquals(digest(unit(sourceWorm, phase, 48)), digest(unit(worm, phase, 48)));
            assertTrue(unit(worm, phase, 71).getSkillInfoUnknownList().isEmpty());
        }
        assertEquals(digest(sourceWorm.getPhasesInfo().get(6)), digest(worm.getPhasesInfo().get(6)));
        assertEquals(digest(sourceWorm.getPhasesInfo().get(7)), digest(worm.getPhasesInfo().get(7)));
    }

    @Test
    void upgradingALegacyPrivateCarrierKeepsItsIndexCallersAndLaterHostSkills() throws Exception {
        Fixture f = fixture();
        int oldIndex = f.host().getSkillList().size();
        var legacy = copy(publicCarrier(f), Waz.Skill.class);
        legacy.setSkillNameJapanese("★蒼：フレアシーカー・単一対象");
        legacy.setSkillNameEnglish("DX_SOU_FLARE_SEEKER_SINGLE_TARGET");
        var launch = effect(legacy, 2, 1);
        launch.setStartFrame(0);
        launch.setEndFrame(0);
        launch.setInt3(4);
        var quantity = inner(launch, 4, CEventValRandom.class);
        quantity.setInt2(1);
        quantity.setInt5(1);
        f.host().getSkillList().add(legacy);
        for (int level = 0; level < 3; level++)
            referenceObject(effect(family(f.main(), level), 0, 0)).setWazSequenceNo(oldIndex);
        var later = copy(publicCarrier(f), Waz.Skill.class);
        later.setSkillNameJapanese("検証用：後続弾");
        later.setSkillNameEnglish("TEST_FOLLOWING_CARRIER");
        f.host().getSkillList().add(later);
        syncHostCount(f);
        var originalCallers = f.main().getSkillList();
        var publicChild = f.host().getSkillList().get(f.publicChild());
        var publicPayload = digest(publicChild);

        SouFlareSeekerSingleTargetFixer.fix(f.context());
        assertSame(originalCallers, f.main().getSkillList());
        assertEquals(oldIndex, privateIndex(f));
        assertSame(later, f.host().getSkillList().get(oldIndex + 1));
        assertSame(publicChild, f.host().getSkillList().get(f.publicChild()));
        assertEquals(publicPayload, digest(publicChild));
        assertEquals("SOU134_LOCK_ORIGIN", follow(f, effect(privateCarrier(f), 2, 1)).getSkillNameEnglish());
        assertEquals(f.host().getSkillList().size(), f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).getParam());
        var upgradedList = f.host().getSkillList();
        SouFlareSeekerSingleTargetFixer.fix(f.context());
        assertSame(upgradedList, f.host().getSkillList());
    }

    @Test
    void sameFrameFallbackIsUpgradedInPlaceInAnEarlierTargetFamily() throws Exception {
        Fixture f = fixture();
        SouFlareSeekerSingleTargetFixer.fix(f.context());
        var carrier = privateCarrier(f);
        var origin = follow(f, effect(carrier, 2, 1));
        var fixed = follow(f, effect(origin, 0, 0));
        var choices = unit(fixed, 1, 71).getSkillInfoObjectList();
        var legacy = (CEventChange) choices.get(choices.size() - 1);
        legacy.setStartFrame(1);
        legacy.setEndFrame(1);
        int oldSize = f.host().getSkillList().size();
        SouFlareSeekerSingleTargetFixer.fix(f.context());
        var repaired = follow(f, effect(origin, 0, 0));
        var repairedChoices = unit(repaired, 1, 71).getSkillInfoObjectList();
        var fallback = repairedChoices.get(repairedChoices.size() - 1);
        assertEquals(2, fallback.getStartFrame());
        assertEquals(2, fallback.getEndFrame());
        assertEquals(oldSize, f.host().getSkillList().size());
        assertSame(carrier, privateCarrier(f));
        assertSame(origin, follow(f, effect(carrier, 2, 1)));
    }

    private static Waz.Skill follow(Fixture f, CEventEffect packet) {
        var destination = referenceObject(packet);
        assertEquals(f.hostGroup(), destination.getWazFileNo());
        return f.host().getSkillList().get(destination.getWazSequenceNo());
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
        // Declare the actual nonidentity private-SE reference boundary, without pretending this fixture delivers audio assets.
        privatePlan.getSourceSeGroupIndexToTargetIndex().put(16, 46);
        privatePlan.getSourceSeItemIndexToTargetIndexByGroup().put(16, new LinkedHashMap<>(Map.of(4, 11)));
        rebindWazaSelects(main, new BheResourceIndexResolver(plan, privatePlan), Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "SouFlareSeekerSingleTargetTest main");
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
        // Isolate the other repairs; Flare Seeker first runs through the public entry in each test.
        SouSkillGlitchFixer.INSTANCE.fix(context);
        SouHumanCannonCounterFixer.fix(context);
        SouCursedBladeSingleTargetFixer.fix(context);
        SouSnowMoonSingleTargetFixer.fix(context);
        SouCoolGainReturnProtocolFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        var rawTama = raw.getCommonProjectileWazByFileName().get("tama05.waz");
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup), base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        List<Integer> carriers = IntStream.range(0, 3).mapToObj(level -> base + sourceIndex(rawTama, CARRIER_JP.get(level), CARRIER_EN.get(level))).toList();
        int sourceCarrier = sourceIndex(rawTama, CARRIER_JP.get(2), CARRIER_EN.get(2));
        int child = base + sourceIndex(rawTama, CHILD_JP, CHILD_EN);
        Fixture f = new Fixture(context, raw, mainGroup, hostName, hostGroup, carriers, child, sourceCarrier, sourceFiles);
        assertSourceFilesUnchanged(f);
        return f;
    }

    private static int privateIndex(Fixture f) {
        Set<Integer> indices = new HashSet<>();
        for (int level = 0; level < 3; level++) {
            var reference = referenceObject(effect(family(f.main(), level), 0, 0));
            assertEquals(f.hostGroup(), reference.getWazFileNo()); indices.add(reference.getWazSequenceNo());
        }
        assertEquals(1, indices.size(), "all three main callers must use one private Lv3 carrier");
        int index = indices.iterator().next(), group = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        var plan = f.context().getConvertedBundle().getCommonProjectileAppendPlan();
        assertTrue(index >= plan.getSourceWazIndexToTargetSkillBase().get(group) + plan.getSourceWazIndexToTargetSkillCount().get(group),
                "private carrier remains outside the original append-plan source slice");
        assertTrue(index < f.host().getSkillList().size()); return index;
    }

    private static Waz.Skill publicCarrier(Fixture f) { return f.host().getSkillList().get(f.publicCarriers().get(2)); }
    private static Waz.Skill privateCarrier(Fixture f) { return f.host().getSkillList().get(privateIndex(f)); }

    private static Waz.Skill family(Waz main, int level) {
        var matches = main.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> JAPANESE.get(level).equals(s.getSkillNameJapanese()) && ENGLISH.get(level).equals(s.getSkillNameEnglish())).toList();
        assertEquals(1, matches.size(), "unique exact Flare Seeker identity " + ENGLISH.get(level)); return matches.get(0);
    }

    private static SkillUnit unit(Waz.Skill skill, int phase, int number) {
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(number).equals(u.getUnitQuantity())).toList();
        assertEquals(1, matches.size()); return matches.get(0);
    }

    private static CEventEffect effect(Waz.Skill skill, int phase, int ordinal) { return assertInstanceOf(CEventEffect.class, unit(skill, phase, 48).getSkillInfoObjectList().get(ordinal)); }
    private static <T> T inner(CEventEffect packet, int number, Class<T> type) {
        var units = packet.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(number).equals(u.getUnitSlotNum())).toList();
        assertEquals(1, units.size()); assertEquals(1, units.get(0).getBuffer()); return assertInstanceOf(type, units.get(0).getData());
    }
    private static CEventWazaSelect referenceObject(CEventEffect packet) { return inner(packet, 3, CEventWazaSelect.class); }
    private static List<Integer> reference(CEventEffect packet) { var v = referenceObject(packet); return List.of(v.getWazFileNo(), v.getWazSequenceNo()); }
    private static int sourceIndex(com.giga.nexas.dto.bhe.waz.Waz source, String japanese, String english) {
        var matches = IntStream.range(0, source.getSkillList().size()).filter(i -> {
            var s = source.getSkillList().get(i); return s != null && japanese.equals(s.getSkillNameJapanese()) && english.equals(s.getSkillNameEnglish());
        }).boxed().toList(); assertEquals(1, matches.size()); return matches.get(0);
    }
    private static void syncHostCount(Fixture f) { f.context().getBaseline().getWazaGroupGrp().getWazaList().get(f.hostGroup()).setParam(f.host().getSkillList().size()); }
    private static Map<String, String> preservedGraphs(Fixture f) throws Exception {
        Map<String, String> result = new LinkedHashMap<>(); result.put("source", digest(f.raw())); result.put("mek", digest(f.context().getReboundMek()));
        result.put("selected", digest(f.context().getSelectedPackage())); result.put("common-plan", digest(f.context().getConvertedBundle().getCommonProjectileAppendPlan()));
        result.put("private-plan", digest(f.context().getGrpAppendPlan()));
        for (var e : f.context().getBaseline().getWazByFileName().entrySet())
            if (!"sou.waz".equalsIgnoreCase(e.getKey()) && !f.hostName().equalsIgnoreCase(e.getKey())) result.put("public:" + e.getKey(), digest(e.getValue()));
        return result;
    }
    private static Snapshot snapshot(Fixture f) throws Exception { return new Snapshot(digest(f.main()), digest(f.host()), digest(f.context().getBaseline().getWazaGroupGrp()), preservedGraphs(f)); }
    private static void assertSourceFilesUnchanged(Fixture f) throws Exception {
        for (var e : f.sourceFiles().entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey()), "read-only source " + e.getKey());
    }
    private byte[] writeWaz(Waz waz, String label) throws Exception {
        Path path = output.resolve(label + "-" + sequence++ + ".waz"); new BsdxBinService().generate(path.toString(), waz, CHARSET); return Files.readAllBytes(path);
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

    private static void stripMetadata(JsonNode node) {
        // File labels and parser annotations are not serialized WAZ behavior.
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description", "fileName", "extensionName"));
        node.forEach(SouFlareSeekerSingleTargetTest::stripMetadata);
    }

    private record Snapshot(String main, String host, String groups, Map<String, String> preserved) { }
    private record Fixture(FollowupMekaContext context, TsukuyomiRawSourceBundle raw, int mainGroup, String hostName, int hostGroup,
                           List<Integer> publicCarriers, int publicChild, int sourceCarrier, Map<Path, byte[]> sourceFiles) {
        Waz main() { return context.getReboundWaz(); }
        Waz host() { return context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).findFirst().orElseThrow().getValue(); }
    }
}
