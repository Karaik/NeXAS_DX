package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real BHE fixtures: private routing, material propagation and binary round-trip. */
class MotokiFlightBombVariantTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";
    private static final String NAME = "集中爆撃・直撃";
    private static final String ROUTER = "DX_FOCUSED_BOMB_RETURN";
    private static final String EXECUTION = "DX_FOCUSED_BOMB_EXECUTION";
    private static final String EXECUTION_NAME = "集中爆撃・直撃：制御";
    @TempDir Path output;

    @Test
    void groundBombsAndGunRoundUseTwoDonorMaterialsAndFireTogether() throws Exception {
        Fixture f = fixture();
        markMaterial(f.mek, 13, 111, 311, 511);
        markMaterial(f.mek, 4, 222, 322, 522);
        int weapons = f.mek.getMekWeaponInfoMap().size();
        int skills = f.waz.getSkillList().size();
        JsonNode oldWeapons = JSON.valueToTree(f.mek.getMekWeaponInfoMap());
        JsonNode oldSkills = JSON.valueToTree(f.waz.getSkillList());
        JsonNode oldMaterial = JSON.valueToTree(f.mek.getMekMaterialBlock().getTrailingEntries());
        JsonNode oldAi = JSON.valueToTree(f.mek.getMekAiInfoList());
        byte[] originalWaz = wazBytes(f.waz, "original");
        JsonNode expectedMaterial = materialUnion(f.mek, 13, 4);

        customize(f);

        assertTrue(f.mek.getMekWeaponInfoMap().size() - weapons >= 6);
        assertTrue(f.mek.getMekWeaponInfoMap().size() <= 153);
        assertGraph(f.mek, f.waz);
        var added = f.mek.getMekWeaponInfoMap().get(weapons);
        assertEquals(NAME, added.getWeaponName());
        for (int i = 0; i < weapons; i++) assertEquals(oldWeapons.get(Integer.toString(i)), JSON.valueToTree(f.mek.getMekWeaponInfoMap().get(i)));
        assertEquals(oldSkills, JSON.valueToTree(f.waz.getSkillList().subList(0, skills)));
        assertEquals(oldMaterial, JSON.valueToTree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, weapons)));
        assertEquals(oldAi, JSON.valueToTree(f.mek.getMekAiInfoList()));
        assertEquals(expectedMaterial, payload(material(f.mek, weapons)));
        assertMaterialViews(f.mek);
        Waz originalPrefix = new Waz();
        originalPrefix.setExtensionName("waz");
        originalPrefix.setSkillList(new ArrayList<>(f.waz.getSkillList().subList(0, skills)));
        assertArrayEquals(originalWaz, wazBytes(originalPrefix, "preserved-prefix"));

        Fixture read = roundTrip(f, "graph");
        assertGraph(read.mek, read.waz);
        assertEquals(expectedMaterial, payload(material(read.mek, weapons)));
        assertEquals(payload(f.waz.getSkillList()), payload(read.waz.getSkillList()));
        material(f.mek, weapons).getSpriteGroups().get(0)[0] = 999;
        events(requireExecution(f.waz), 0, 0, CEventSprite.class).get(0).setActionNumber(999);
        assertEquals(oldMaterial, JSON.valueToTree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, weapons)));
        assertEquals(oldSkills, JSON.valueToTree(f.waz.getSkillList().subList(0, skills)));
        assertSources(f);
    }

    @Test
    void repeatsWithIdenticalBytes() throws Exception {
        Fixture f = fixture(); customize(f);
        JsonNode mek = payload(f.mek), waz = payload(f.waz);
        byte[] first = wazBytes(f.waz, "first");
        customize(f);
        assertEquals(mek, payload(f.mek)); assertEquals(waz, payload(f.waz));
        assertArrayEquals(first, wazBytes(f.waz, "second"));
        Fixture read = roundTrip(f, "regenerate");
        assertArrayEquals(first, wazBytes(read.waz, "regenerated"));
        assertSources(f);
    }

    private static void assertGraph(Mek mek, Waz waz) {
        Waz.Skill router = skill(waz, NAME, ROUTER);
        Waz.Skill execution = requireExecution(waz);
        int routerIndex = waz.getSkillList().indexOf(router);
        int executionIndex = waz.getSkillList().indexOf(execution);
        assertEquals(1, mek.getMekWeaponInfoMap().values().stream()
                .filter(weapon -> weapon.getWazSequence() == routerIndex).count());
        assertTrue(mek.getMekWeaponInfoMap().values().stream()
                .noneMatch(weapon -> weapon.getWazSequence() == executionIndex));
        CEventChange route = events(router, 0, 71, CEventChange.class).get(0);
        assertEquals(List.of(mek.getMekBasicInfo().getWazFileSequence(), executionIndex),
                route.getBsdxInfoCollectionList2().get(0).getParamList());
        var shots = events(execution, 0, 48, CEventEffect.class);
        var bomb = skill(waz, "飛行形態：集中爆撃", "0023");
        var pod = skill(waz, "ガンポッド", "GATRING04");
        var podShot = events(pod, 1, 48, CEventEffect.class).stream().filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        var bombRef = projectile(events(bomb, 0, 48, CEventEffect.class).get(0));
        assertTrue(shots.stream().allMatch(e -> e.getStartFrame() == 0 && e.getEndFrame() == 0));
        assertTrue(shots.stream().anyMatch(e -> projectile(e).equals(projectile(podShot))));
        var bombs = shots.stream().filter(e -> projectile(e).equals(bombRef)).toList();
        assertEquals(2, bombs.size());
        for (var effect : bombs) {
            var position = (CEventTerm) parameter(effect, 7);
            assertEquals(List.of(1, 0), position.getBsdxInfoCollectionList().get(0).getIntList3());
            assertTrue(((CEventValRandom) parameter(effect, 32)).getInt5() < 0);
        }
        assertTrue(events(execution, 0, 19, CEventValRandom.class).isEmpty());
        assertEquals(execution.getPhasesInfo().size(), execution.getSkillSuffixList().size());
        for (var entry : execution.getSkillSuffixList())
            assertTrue(entry.getInt1() >= 0 && entry.getInt1() < execution.getPhasesInfo().size());
    }

    private static SkillInfoObject parameter(CEventEffect effect, int slot) {
        return effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == slot)
                .map(CEventEffect.CEventEffectUnit::getData).findFirst().orElseThrow();
    }

    private static List<Integer> projectile(CEventEffect effect) {
        var reference = (CEventWazaSelect) parameter(effect, 3);
        return List.of(reference.getWazFileNo(), reference.getWazSequenceNo());
    }

    private static Fixture fixture() throws Exception {
        Path mekPath = Path.of("src/main/resources/game/bhe/mek/motoki/motoki.mek");
        Path wazPath = Path.of("src/main/resources/game/bhe/waz/motoki/motoki.waz");
        var service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath.toString(), CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath.toString(), CHARSET).getData();
        JsonNode sourceMekTree = JSON.valueToTree(sourceMek), sourceWazTree = JSON.valueToTree(sourceWaz);
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "MotokiFlightBombVariantTest");
        int sourceGroup = mek.getMekBasicInfo().getWazFileSequence();
        mek.getMekBasicInfo().setWazFileSequence(212);
        waz.getSkillList().add(0, new Waz.Skill());
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(weapon.getWazSequence() + 1);
        for (var skill : waz.getSkillList()) for (var phase : skill.getPhasesInfo()) {
            for (var unit : phase.getSkillUnitCollection()) for (var event : unit.getSkillInfoObjectList()) {
                if (event instanceof CEventChange change) for (var c : change.getBsdxInfoCollectionList2()) {
                    if (Integer.valueOf(16).equals(c.getInt1()) && List.of(1).equals(c.getTypeList())
                            && c.getParamList().size() == 2 && c.getParamList().get(0) == sourceGroup)
                        c.setParamList(new ArrayList<>(List.of(212, c.getParamList().get(1) + 1)));
                }
            }
        }
        var commonContext = new FollowupMekaContext(); commonContext.setReboundMek(mek); commonContext.setReboundWaz(waz);
        MotokiCommonFixture.attach(commonContext);
        var hashes = new LinkedHashMap<Path, String>();
        for (Path path : List.of(mekPath, wazPath, Path.of("src/main/resources/game/bhe/waz/bomb.waz"), Path.of("src/main/resources/game/bsdx/waz/Bomb.waz"))) hashes.put(path, sha256(path));
        return new Fixture(mek, waz, hashes, sourceMek, sourceWaz, sourceMekTree, sourceWazTree);
    }

    private static void customize(Fixture f) {
        var context = new FollowupMekaContext(); context.setReboundMek(f.mek); context.setReboundWaz(f.waz);
        try { MotokiCommonFixture.attach(context); } catch (Exception e) { throw new AssertionError(e); }
        MotokiCustomizer.INSTANCE.customizeBeforeWrite(context);
    }

    private Fixture roundTrip(Fixture f, String name) throws Exception {
        var service = new BsdxBinService();
        Path mekFile = output.resolve(name + ".mek"), wazFile = output.resolve(name + ".waz");
        service.generate(mekFile.toString(), f.mek, CHARSET); service.generate(wazFile.toString(), f.waz, CHARSET);
        return new Fixture((Mek) service.parse(mekFile.toString(), CHARSET).getData(), (Waz) service.parse(wazFile.toString(), CHARSET).getData(), f.hashes, f.sourceMek, f.sourceWaz, f.sourceMekTree, f.sourceWazTree);
    }

    private byte[] wazBytes(Waz waz, String name) throws Exception {
        Path file = output.resolve(name + ".waz"); new BsdxBinService().generate(file.toString(), waz, CHARSET); return Files.readAllBytes(file);
    }

    private static void assertSources(Fixture f) throws Exception {
        for (var entry : f.hashes.entrySet()) assertEquals(entry.getValue(), sha256(entry.getKey()), entry.getKey().toString());
        assertEquals(f.sourceMekTree, JSON.valueToTree(f.sourceMek)); assertEquals(f.sourceWazTree, JSON.valueToTree(f.sourceWaz));
    }

    private static Waz.Skill requireExecution(Waz waz) {
        var matches = waz.getSkillList().stream().filter(s -> EXECUTION.equals(s.getSkillNameEnglish())).toList();
        assertEquals(1, matches.size(), "private execution must exist exactly once"); return matches.get(0);
    }

    private static Waz.Skill skill(Waz waz, String japanese, String english) {
        return waz.getSkillList().stream().filter(s -> japanese.equals(s.getSkillNameJapanese()) && english.equals(s.getSkillNameEnglish())).reduce((a, b) -> { throw new AssertionError("duplicate identity"); }).orElseThrow();
    }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill skill, int phase, int slot, Class<T> type) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity()))
                .flatMap(u -> u.getSkillInfoObjectList().stream()).filter(type::isInstance).map(type::cast).toList();
    }

    private static Mek.MekMaterialBlock.PluginEntry material(Mek mek, int row) { return mek.getMekMaterialBlock().getTrailingEntries().get(row); }

    private static void markMaterial(Mek mek, int row, int sprite, int se, int voice) {
        var entry = material(mek, row);
        entry.getSpriteGroups().set(0, new int[]{sprite});
        entry.getSeGroups().set(0, new int[]{se});
        entry.getVoiceGroups().set(0, new int[]{voice});
        mek.getMekMaterialBlock().getEntries().set(mek.getMekMaterialBlock().getRegularEntries().size() + row, entry);
    }

    private static JsonNode materialUnion(Mek mek, int... rows) {
        ObjectNode union = JSON.createObjectNode();
        for (String field : List.of("spriteGroups", "seGroups", "voiceGroups")) {
            List<LinkedHashSet<Integer>> groups = new ArrayList<>();
            for (int row : rows) {
                JsonNode source = JSON.valueToTree(material(mek, row));
                for (int i = 0; i < source.get(field).size(); i++) {
                    while (groups.size() <= i) groups.add(new LinkedHashSet<>());
                    for (JsonNode value : source.get(field).get(i)) groups.get(i).add(value.asInt());
                }
            }
            union.set(field, JSON.valueToTree(groups));
        }
        return union;
    }

    private static void assertMaterialViews(Mek mek) {
        var block = mek.getMekMaterialBlock();
        assertEquals(mek.getMekWeaponInfoMap().size(), block.getTrailingEntries().size());
        List<Mek.MekMaterialBlock.PluginEntry> expected = new ArrayList<>(block.getRegularEntries()); expected.addAll(block.getTrailingEntries());
        assertEquals(JSON.valueToTree(expected), JSON.valueToTree(block.getEntries()));
    }

    private static JsonNode payload(Object value) { JsonNode tree = JSON.valueToTree(value); removeMetadata(tree); return tree; }

    private static void removeMetadata(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description"));
        node.forEach(MotokiFlightBombVariantTest::removeMetadata);
    }

    private static String sha256(Path file) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))); }

    private record Fixture(Mek mek, Waz waz, Map<Path, String> hashes, Object sourceMek, Object sourceWaz, JsonNode sourceMekTree, JsonNode sourceWazTree) { }
}
