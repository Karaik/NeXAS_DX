package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.grp.groupmap.*;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectilePrepareStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.CommonProjectileTestSupport;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.output.OutputBheCommonProjectileResourcesStep;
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
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Real Sou/main/common binaries exercise the public role boundary; no game/runtime claim. */
@Execution(ExecutionMode.SAME_THREAD)
class SouHumanCannonCounterTest {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String CHARSET = "windows-31j";
    private static final Path BHE = Path.of("src/main/resources/game/bhe");
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final List<String> ENGLISH = List.of("N_HOUDAN01", "N_HOUDAN02", "N_HOUDAN03");
    private static final List<String> JAPANESE = List.of("人間砲弾Lv1", "人間砲弾Lv2", "人間砲弾Lv3");
    @TempDir Path output;
    private int sequence;

    @Test
    void completeBinaryGenerationAndReadbackKeepThePairedProtocolAndCounts() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        privateController(f); // missing implementation must fail an assertion, never a parse/class error
        BsdxBinService service = new BsdxBinService();
        Path mekPath = output.resolve("roundtrip-sou.mek");
        Path mainPath = output.resolve("roundtrip-sou.waz");
        Path hostPath = output.resolve("roundtrip-public.waz");
        Path groupPath = output.resolve("WazaGroup.grp");
        service.generate(mekPath.toString(), f.mek(), CHARSET);
        service.generate(mainPath.toString(), f.main(), CHARSET);
        service.generate(hostPath.toString(), f.host(), CHARSET);
        service.generate(groupPath.toString(), f.baseline().getWazaGroupGrp(), CHARSET);
        Mek mek = (Mek) service.parse(mekPath.toString(), CHARSET).getData();
        Waz main = (Waz) service.parse(mainPath.toString(), CHARSET).getData();
        Waz host = (Waz) service.parse(hostPath.toString(), CHARSET).getData();
        WazaGroupGrp groups = (WazaGroupGrp) service.parse(groupPath.toString(), CHARSET).getData();
        assertEquals(payload(f.mek().getMekWeaponInfoMap()), payload(mek.getMekWeaponInfoMap()));
        assertEquals(payload(f.mek().getMekMaterialBlock()), payload(mek.getMekMaterialBlock()));
        assertEquals(f.host().getSkillList().size(), groups.getWazaList().get(f.hostGroup()).getParam());
        assertArrayEquals(Files.readAllBytes(mainPath), writeWaz(main, "parsed-complete-main"),
                "the complete generated Sou WAZ survives parse/generate byte for byte, including reserved empty entries");
        assertArrayEquals(Files.readAllBytes(hostPath), writeWaz(host, "parsed-complete-host"),
                "the complete public prefix and private tail survive parse/generate byte for byte");
        // Exercise the production whole-host writer as well. This separate filename-only plan
        // deliberately excludes media copying; the fixture's real inherited append plan stays intact.
        BheCommonProjectileAppendPlan fileOutputPlan = new BheCommonProjectileAppendPlan();
        fileOutputPlan.getCommonProjectileWazFiles().add(f.hostName());
        Path imported = output.resolve("common-writer");
        Files.createDirectories(imported);
        Files.write(imported.resolve(f.hostName()), new byte[]{0, 0, 0, 0});
        TsukuyomiImportedAssetSet assets = new TsukuyomiImportedAssetSet();
        new OutputBheCommonProjectileResourcesStep().output(f.context().getRequest(), f.baseline(), fileOutputPlan,
                Map.of(), imported, assets);
        assertEquals(List.of(imported.resolve(f.hostName())), assets.getGeneratedWazFiles());
        assertTrue(assets.getMissingAssets().isEmpty());
        assertArrayEquals(Files.readAllBytes(hostPath), Files.readAllBytes(imported.resolve(f.hostName())),
                "production common output overwrites inherited files with the full host including the private tail");
        f.context().setReboundMek(mek);
        f.context().setReboundWaz(main);
        String inheritedKey = f.baseline().getWazByFileName().keySet().stream()
                .filter(name -> name.equalsIgnoreCase(f.hostName())).findFirst().orElseThrow();
        f.baseline().getWazByFileName().put(inheritedKey, host);
        Fixture parsed = f.withResources(mek, main, host);

        assertSourceUnchanged(f);
    }

    @Test
    void secondApplicationKeepsTheSameControllerCallerAndHostObjects() throws Exception {
        Fixture f = fixture();
        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        Waz.Skill privateChild = privateController(f);
        List<Waz.Skill> paired = paired(f);
        List<Waz.Skill> hostList = f.host().getSkillList();
        List<Waz.Skill> mainList = f.main().getSkillList();
        WazaGroupGrp.WazaGroupEntry group = hostGroup(f);
        JsonNode main = payload(f.main()), host = payload(f.host()), plan = payload(f.plan());
        byte[] firstMain = writeWaz(f.main(), "first-main");
        byte[] firstHost = writeWaz(f.host(), "first-host");

        SouCustomizer.INSTANCE.customizeBeforeWrite(f.context());

        assertSame(hostList, f.host().getSkillList(), "a verified repeat does not replace the public skill list");
        assertSame(mainList, f.main().getSkillList());
        assertSame(privateChild, privateController(f));
        assertSame(group, hostGroup(f));
        for (int i = 0; i < paired.size(); i++) assertSame(paired.get(i), paired(f).get(i));
        assertTrue(main.equals(payload(f.main())));
        assertTrue(host.equals(payload(f.host())));
        assertEquals(plan, payload(f.plan()));
        assertArrayEquals(firstMain, writeWaz(f.main(), "second-main"));
        assertArrayEquals(firstHost, writeWaz(f.host(), "second-host"));
        assertSourceUnchanged(f);
    }

    private Fixture fixture() throws Exception {
        Map<Path, byte[]> sourceFiles = new LinkedHashMap<>();
        Path mekPath = BHE.resolve("mek/sou/sou.mek");
        Path mainPath = BHE.resolve("waz/sou/sou.waz");
        Path sourceTamaPath = resolve(BHE.resolve("waz"), "tama05.waz");
        Path nativeTamaPath = resolve(DX.resolve("waz"), "Tama05.waz");
        for (Path p : List.of(mekPath, mainPath, sourceTamaPath, nativeTamaPath))
            sourceFiles.put(p, Files.readAllBytes(p));
        BheBinService bhe = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) bhe.parse(mekPath.toString(), CHARSET).getData();
        var rawMain = (com.giga.nexas.dto.bhe.waz.Waz) bhe.parse(mainPath.toString(), CHARSET).getData();
        TsukuyomiRawSourceBundle raw = loadCommonSource(bhe);
        raw.setTsukuyomiMek(rawMek);
        raw.getWazByFileName().put("sou.waz", rawMain);
        var rawTama = raw.getCommonProjectileWazByFileName().get("tama05.waz");
        JsonNode beforeRawMek = JSON.valueToTree(rawMek);
        JsonNode beforeRawMain = JSON.valueToTree(rawMain);
        JsonNode beforeRawTama = JSON.valueToTree(rawTama);
        TsukuyomiBsdxBaselineBundle baseline = loadBaseline();
        TsukuyomiConvertedBundle prepared = new TsukuyomiConvertedBundle();
        new BheCommonProjectilePrepareStep().prepare(new TsukuyomiGraftRequest(), raw, baseline, prepared);
        BheCommonProjectileAppendPlan plan = prepared.getCommonProjectileAppendPlan();
        int sourceTamaGroup = sourceTamaGroup(raw);
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceTamaGroup);
        int hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceTamaGroup);
        int publicBase = plan.getSourceWazIndexToTargetSkillBase().get(sourceTamaGroup);
        Waz host = findHost(baseline, hostName);
        int sourceControllerIndex = sourceControllerIndex(rawTama);
        int publicControllerIndex = publicBase + sourceControllerIndex;
        assertEquals("HEATBOMB06", host.getSkillList().get(publicControllerIndex).getSkillNameEnglish());
        assertEquals("★蒼：人間砲弾", host.getSkillList().get(publicControllerIndex).getSkillNameJapanese());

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
        BheResourceIndexResolver resolver = new BheResourceIndexResolver(plan, privatePlan);
        rebindWazaSelects(main, resolver, Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "SouHumanCannonCounterTest main");
        mek.getMekBasicInfo().setWazFileSequence(mainGroup);
        // This is a Sou protocol boundary fixture, not full private SPM/SE/voice delivery validation.
        // Common hosts and every WAZ-to-WAZ select use the real production append plan/resolver.
        Waz.Skill lookalikeJapanese = copy(family(main, 2), Waz.Skill.class);
        lookalikeJapanese.setSkillNameJapanese("別機：人間砲弾Lv3");
        main.getSkillList().add(lookalikeJapanese);
        Waz.Skill lookalikeEnglish = copy(family(main, 2), Waz.Skill.class);
        lookalikeEnglish.setSkillNameEnglish("TEST_UNPAIRED_HUMAN_CANNON");
        main.getSkillList().add(lookalikeEnglish);
        WazaGroupGrp.WazaGroupEntry mainEntry = new WazaGroupGrp.WazaGroupEntry();
        mainEntry.setExistFlag(1); mainEntry.setWazaName("sou");
        mainEntry.setWazaCodeName("SOU"); mainEntry.setWazaDisplayName("蒼");
        mainEntry.setParam(main.getSkillList().size());
        baseline.getWazaGroupGrp().getWazaList().add(mainEntry);
        baseline.getWazByFileName().put("sou.waz", main);
        privatePlan.getTargetWazSkillCountByGroupIndex().put(mainGroup, main.getSkillList().size());

        FollowupGraftRequest request = new FollowupGraftRequest();
        request.setMekaCodeName("SOU"); request.setWazCodeName("SOU");
        request.setWazFileName("sou.waz"); request.setMekFileName("Sou.mek"); request.setSpriteFileName("sou.spm");
        TsukuyomiConvertedBundle currentSou = new TsukuyomiConvertedBundle();
        currentSou.setCommonProjectileAppendPlan(plan);
        currentSou.setRawSourceBundle(raw);
        currentSou.setPreparedBaselineBundle(baseline);
        currentSou.setSelectedResourceBundle(selected);
        FollowupMekaContext context = new FollowupMekaContext();
        context.setRequest(request); context.setBaseline(baseline); context.setConvertedBundle(currentSou);
        context.setSelectedPackage(selected); context.setGrpAppendPlan(privatePlan);
        context.setReboundMek(mek); context.setReboundWaz(main);
        SouSkillGlitchFixer.INSTANCE.fix(context); // baseline prime must not install the counter codec
        // Prime the other role repairs so complete non-counter graphs stay stable; the first public call still installs the counter.
        SouCursedBladeSingleTargetFixer.fix(context);
        SouSnowMoonSingleTargetFixer.fix(context);
        SouFlareSeekerSingleTargetFixer.fix(context);
        SouCoolGainReturnProtocolFixer.fix(context);
        SouBoostProcterDashContinuationFixer.fix(context);
        SouNightmarePartyMotionFixer.fix(context);
        assertEquals(211, mek.getMekWeaponInfoMap().size());
        assertTrue(currentSou.getCommonProjectileResourceBundle().getWazByFileName().isEmpty(),
                "Sou inherits prepared hosts; a fresh Sou converted common bundle is empty in the real pipeline");
        Fixture f = new Fixture(context, baseline, plan, mek, main, host, hostName, hostGroup, mainGroup,
                publicControllerIndex, host.getSkillList().size(), rawMek, rawMain, rawTama,
                beforeRawMek, beforeRawMain, beforeRawTama, sourceFiles);
        assertSourceUnchanged(f);
        return f;
    }

    private static TsukuyomiRawSourceBundle loadCommonSource(BheBinService service) throws Exception {
        TsukuyomiRawSourceBundle raw = new TsukuyomiRawSourceBundle();
        raw.setWazaGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.WazaGroupGrp)
                service.parse(resolve(BHE.resolve("grp"), "WazaGroup.grp").toString(), CHARSET).getData());
        raw.setSpriteGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SpriteGroupGrp)
                service.parse(resolve(BHE.resolve("grp"), "SpriteGroup.grp").toString(), CHARSET).getData());
        raw.setSeGroupGrp((com.giga.nexas.dto.bhe.grp.groupmap.SeGroupGrp)
                service.parse(resolve(BHE.resolve("grp"), "SeGroup.grp").toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileWazFiles())
            raw.getCommonProjectileWazByFileName().put(name, (com.giga.nexas.dto.bhe.waz.Waz)
                    service.parse(resolve(BHE.resolve("waz"), name).toString(), CHARSET).getData());
        for (String name : BheCommonProjectileResources.commonProjectileSpmFiles())
            raw.getCommonProjectileSpmByFileName().put(name, (com.giga.nexas.dto.bhe.spm.Spm)
                    service.parse(resolve(BHE.resolve("spm"), name).toString(), CHARSET).getData());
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

    private static int sourceTamaGroup(TsukuyomiRawSourceBundle raw) {
        var entries = raw.getWazaGroupGrp().getWazaList();
        var matches = IntStream.range(0, entries.size()).filter(i -> {
            return "TAMA05".equalsIgnoreCase(entries.get(i).getWazaCodeName());
        }).boxed().toList();
        assertEquals(1, matches.size(), "real BHE Tama05 WazaGroup identity");
        return matches.get(0);
    }

    private static int sourceControllerIndex(com.giga.nexas.dto.bhe.waz.Waz source) {
        var matches = IntStream.range(0, source.getSkillList().size()).filter(i -> {
            var s = source.getSkillList().get(i);
            return s != null && "HEATBOMB06".equals(s.getSkillNameEnglish()) && "★蒼：人間砲弾".equals(s.getSkillNameJapanese());
        }).boxed().toList();
        assertEquals(1, matches.size());
        return matches.get(0);
    }

    private static Waz findHost(TsukuyomiBsdxBaselineBundle baseline, String name) {
        var matches = baseline.getWazByFileName().entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey())).toList();
        assertEquals(1, matches.size());
        return matches.get(0).getValue();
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
            int sourceGroup = ref.getWazFileNo();
            ref.setWazSequenceNo(resolver.resolveWazSkillIndex(sourceGroup, ref.getWazSequenceNo()));
            ref.setWazFileNo(resolver.resolveWazGroupIndex(sourceGroup));
            return;
        }
        if (node instanceof Collection<?> collection) {
            for (Object item : collection) rebindWazaSelects(item, resolver, seen);
            return;
        }
        if (node instanceof Map<?, ?> map) {
            for (Object item : map.values()) rebindWazaSelects(item, resolver, seen);
            return;
        }
        if (!node.getClass().getName().startsWith("com.giga.nexas.dto.")) return;
        for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass())
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                field.setAccessible(true);
                rebindWazaSelects(field.get(node), resolver, seen);
            }
    }

    private static Waz.Skill family(Waz main, int levelIndex) {
        var matches = main.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> ENGLISH.get(levelIndex).equals(s.getSkillNameEnglish()) && JAPANESE.get(levelIndex).equals(s.getSkillNameJapanese())).toList();
        assertEquals(1, matches.size(), "unique paired Sou family identity: " + ENGLISH.get(levelIndex));
        return matches.get(0);
    }

    private static List<Waz.Skill> paired(Fixture f) {
        return IntStream.range(0, 3).mapToObj(i -> family(f.main(), i)).toList();
    }

    private static Waz.Skill privateController(Fixture f) {
        assertEquals(f.publicCount() + 1, f.host().getSkillList().size(),
                "Sou must append one private controller to the inherited Tama05 host through the public Customizer entry");
        Set<Integer> destinations = new HashSet<>();
        for (Waz.Skill main : paired(f)) {
            CEventWazaSelect ref = controllerReference(main);
            assertEquals(f.hostGroup(), ref.getWazFileNo(), "private control remains under the existing public host group");
            assertTrue(ref.getWazSequenceNo() >= f.publicCount(), "paired caller cannot keep pointing at public HEATBOMB06");
            assertTrue(ref.getWazSequenceNo() < f.host().getSkillList().size());
            destinations.add(ref.getWazSequenceNo());
        }
        assertEquals(1, destinations.size(), "all three levels share the one paired private controller");
        return f.host().getSkillList().get(destinations.iterator().next());
    }

    private static CEventWazaSelect controllerReference(Waz.Skill main) {
        var effects = events(main, 0, 48).stream().filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast).toList();
        var refs = effects.stream().flatMap(e -> e.getCeventEffectUnitList().stream())
                .filter(u -> Integer.valueOf(3).equals(u.getUnitSlotNum()) && Integer.valueOf(1).equals(u.getBuffer()))
                .map(CEventEffect.CEventEffectUnit::getData).filter(CEventWazaSelect.class::isInstance).map(CEventWazaSelect.class::cast)
                .filter(r -> r.getWazFileNo() >= 0 && r.getWazFileNo() != 0).toList();
        assertEquals(1, refs.size(), "one real controller request; group0 decoration does not count");
        return refs.get(0);
    }

    /** Only the two reviewed Sou scalar predicates are executed; this is not a channel VM. */
    private static WazaGroupGrp.WazaGroupEntry hostGroup(Fixture f) {
        return f.baseline().getWazaGroupGrp().getWazaList().get(f.hostGroup());
    }

    private static List<SkillInfoObject> events(Waz.Skill skill, int phase, int slot) {
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        assertTrue(matches.size() <= 1);
        return matches.isEmpty() ? List.of() : matches.get(0).getSkillInfoObjectList();
    }

    private static void assertSourceUnchanged(Fixture f) throws Exception {
        assertTrue(f.sourceMekTree().equals(JSON.valueToTree(f.sourceMek())));
        assertTrue(f.sourceMainTree().equals(JSON.valueToTree(f.sourceMain())));
        assertTrue(f.sourceTamaTree().equals(JSON.valueToTree(f.sourceTama())));
        for (var entry : f.sourceFiles().entrySet())
            assertArrayEquals(entry.getValue(), Files.readAllBytes(entry.getKey()), "read-only binary: " + entry.getKey());
    }

    private byte[] writeWaz(Waz waz, String label) throws Exception {
        Path p = output.resolve(label + "-" + sequence++ + ".waz");
        new BsdxBinService().generate(p.toString(), waz, CHARSET);
        return Files.readAllBytes(p);
    }

    private static Path resolve(Path directory, String name) throws Exception {
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().equalsIgnoreCase(name))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Missing binary fixture: " + directory.resolve(name)));
        }
    }

    private static <T> T copy(T value, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(value), type);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("test fixture deep copy failed", error);
        }
    }

    private static JsonNode payload(Object value) {
        JsonNode tree = JSON.valueToTree(value);
        stripMetadata(tree);
        return tree;
    }

    private static void stripMetadata(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description"));
        node.forEach(SouHumanCannonCounterTest::stripMetadata);
    }

    private record Fixture(FollowupMekaContext context, TsukuyomiBsdxBaselineBundle baseline,
                           BheCommonProjectileAppendPlan plan, Mek mek, Waz main, Waz host,
                           String hostName, int hostGroup, int mainGroup, int publicControllerIndex, int publicCount,
                           com.giga.nexas.dto.bhe.mek.Mek sourceMek,
                           com.giga.nexas.dto.bhe.waz.Waz sourceMain,
                           com.giga.nexas.dto.bhe.waz.Waz sourceTama,
                           JsonNode sourceMekTree, JsonNode sourceMainTree, JsonNode sourceTamaTree,
                           Map<Path, byte[]> sourceFiles) {
        Fixture withResources(Mek newMek, Waz newMain, Waz newHost) {
            return new Fixture(context, baseline, plan, newMek, newMain, newHost, hostName, hostGroup, mainGroup,
                    publicControllerIndex, publicCount, sourceMek, sourceMain, sourceTama,
                    sourceMekTree, sourceMainTree, sourceTamaTree, sourceFiles);
        }
    }
}
