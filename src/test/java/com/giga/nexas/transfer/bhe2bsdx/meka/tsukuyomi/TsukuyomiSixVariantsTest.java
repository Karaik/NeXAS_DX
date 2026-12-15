package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real binary structural/event regression; this does not establish runtime playability. */
class TsukuyomiSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";
    private static final String ROLE = "tsukuyomi";
    private static final int TARGET_GROUP = 210;
    @TempDir Path output;

    @Test
    void appendsSixEquipableWeaponsWithoutChangingUnrelatedOriginals() throws Exception {
        Fixture f = fixture();
        Snapshot before = snapshot(f);
        customize(f);
        assertSix(f.mek(), f.waz(), f.originalWeapons());
        assertOriginalPrefix(before, f);
        assertSourceUnchanged(f);
    }

    @Test
    void generatedBinaryRetainsEveryVariantAndSecondApplicationIsIdentical() throws Exception {
        Fixture f = fixture(); customize(f);
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        customize(f);
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        BsdxBinService service = new BsdxBinService();
        Path m = output.resolve("tsukuyomi.mek"), w = output.resolve("tsukuyomi.waz");
        service.generate(m.toString(), f.mek(), CHARSET); service.generate(w.toString(), f.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(m.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(w.toString(), CHARSET).getData();
        assertSix(parsedMek, parsedWaz, f.originalWeapons());
        Path m2 = output.resolve("tsukuyomi-again.mek"), w2 = output.resolve("tsukuyomi-again.waz");
        service.generate(m2.toString(), parsedMek, CHARSET); service.generate(w2.toString(), parsedWaz, CHARSET);
        assertArrayEquals(Files.readAllBytes(m), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w), Files.readAllBytes(w2));
        assertSourceUnchanged(f);
    }

    @Test
    void swordVariantsOpenWithTheirAttackAndCanHandOffOnAWhiff() throws Exception {
        Fixture f = fixture();
        customize(f);
        for (String id : List.of("DX_KESA_ISSEN", "DX_DATOTSU_HOLD", "DX_ICHII_BRAKE",
                "DX_GYAKUFU_RETURN", "DX_KIRIKAESHI_DOUBLE")) {
            Waz.Skill skill = f.waz().getSkillList().stream()
                    .filter(s -> id.equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
            var entry = skill.getPhasesInfo().get(skill.getSkillSuffixList().get(0).getInt1());
            var hit = entry.getSkillUnitCollection().stream().flatMap(u -> u.getSkillInfoObjectList().stream())
                    .filter(CEventHit.class::isInstance).map(CEventHit.class::cast).findFirst().orElseThrow();
            assertTrue(hit.getStartFrame() <= 10, id);
            assertTrue(entry.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 47)
                    .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventVal.class::cast)
                    .anyMatch(v -> v.getInt4() == 1 && v.getStartFrame() >= hit.getStartFrame()
                            && v.getStartFrame() <= hit.getEndFrame() + 2), id);
            if (id.equals("DX_KIRIKAESHI_DOUBLE")) {
                assertTrue(hit.getHitCount() >= 2 && hit.getHitInterval() > 0
                        && hit.getStartFrame() + hit.getHitInterval() <= hit.getEndFrame());
            }
        }
    }

    @Test
    void swordRecoveryUsesThePrivateSheathAnimationAndEndsPromptly() throws Exception {
        Fixture f = fixture();
        customize(f);
        var original = skill(f.waz(), "納刀", "0008");
        var sheathingPose = original.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .flatMap(u -> u.getSkillInfoObjectList().stream()).filter(CEventSprite.class::isInstance)
                .map(CEventSprite.class::cast).findFirst().orElseThrow().getActionGroupNumber();
        for (String id : List.of("DX_KESA_ISSEN", "DX_DATOTSU_HOLD", "DX_ICHII_BRAKE",
                "DX_GYAKUFU_RETURN", "DX_KIRIKAESHI_DOUBLE")) {
            var action = f.waz().getSkillList().stream().filter(s -> id.equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
            var suffix = action.getSkillSuffixList();
            var last = action.getPhasesInfo().get(suffix.get(suffix.size() - 1).getInt1());
            assertTrue(last.getSkillUnitCollection().stream().flatMap(u -> u.getSkillInfoObjectList().stream())
                    .filter(CEventSprite.class::isInstance).map(CEventSprite.class::cast)
                    .anyMatch(sprite -> Objects.equals(sheathingPose, sprite.getActionGroupNumber())), id);
            var exit = last.getSkillUnitCollection().stream().flatMap(u -> u.getSkillInfoObjectList().stream())
                    .filter(CEventChange.class::isInstance).map(CEventChange.class::cast).findFirst().orElseThrow();
            assertTrue(exit.getStartFrame() <= 9 && List.of(0, 0).equals(exit.getBsdxInfoCollectionList2().get(0).getTypeList()), id);
        }
        var slash = skill(f.waz(), "一威・止刃", "DX_ICHII_BRAKE");
        var entry = slash.getPhasesInfo().get(slash.getSkillSuffixList().get(0).getInt1());
        assertTrue(entry.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 15)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).anyMatch(e -> e.getStartFrame() == 0),
                "aim before advancing, including when started without the dash preparation");
    }

    private static void assertSix(Mek mek, Waz waz, int originalWeapons) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertTrue(count - originalWeapons >= 6);
        assertTrue(count <= 153);
        Set<Integer> targets = new HashSet<>();
        var block = mek.getMekMaterialBlock();
        for (int row = originalWeapons; row < count; row++) {
            var weapon = mek.getMekWeaponInfoMap().get(row);
            int target = weapon.getWazSequence();
            assertTrue(target >= 0 && target < waz.getSkillList().size());
            assertTrue(targets.add(target));
            var skill = waz.getSkillList().get(target);
            assertEquals(weapon.getWeaponName(), skill.getSkillNameJapanese());
            assertEquals(0, weapon.getWeaponCategory());
            assertFalse(weapon.getWeaponDescription().isBlank());
            assertJapanese(weapon.getWeaponName()); assertJapanese(weapon.getWeaponDescription());
            var material = block.getTrailingEntries().get(row);
            for (int donor = 0; donor < originalWeapons; donor++) {
                var source = block.getTrailingEntries().get(donor);
                assertNotSame(source, material);
                assertNotSame(source.getSpriteGroups(), material.getSpriteGroups());
                assertNotSame(source.getSeGroups(), material.getSeGroups());
                assertNotSame(source.getVoiceGroups(), material.getVoiceGroups());
                for (int[] a : source.getSpriteGroups()) for (int[] b : material.getSpriteGroups()) assertNotSame(a, b);
                for (int[] a : source.getSeGroups()) for (int[] b : material.getSeGroups()) assertNotSame(a, b);
                for (int[] a : source.getVoiceGroups()) for (int[] b : material.getVoiceGroups()) assertNotSame(a, b);
            }
        }
        assertEquals(count, block.getTrailingEntries().size());
        var views = new ArrayList<>(block.getRegularEntries()); views.addAll(block.getTrailingEntries());
        assertEquals(payload(views), payload(block.getEntries()));
    }

    private static Fixture fixture() throws Exception {
        Path mekPath = Path.of("src/main/resources/game/bhe/mek", ROLE, ROLE + ".mek");
        Path wazPath = Path.of("src/main/resources/game/bhe/waz", ROLE, ROLE + ".waz");
        byte[] mekBytes = Files.readAllBytes(mekPath);
        byte[] wazBytes = Files.readAllBytes(wazPath);
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath.toString(), CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath.toString(), CHARSET).getData();
        JsonNode sourceMekTree = JSON.valueToTree(sourceMek);
        JsonNode sourceWazTree = JSON.valueToTree(sourceWaz);
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, ROLE + "SixVariantsTest");
        int originalWeapons = mek.getMekWeaponInfoMap().size();
        int sourceGroup = mek.getMekBasicInfo().getWazFileSequence();
        mek.getMekBasicInfo().setWazFileSequence(TARGET_GROUP);
        // Shift the real converted graph, including its incoming local jumps: bare BHE indices must fail.
        waz.getSkillList().add(0, new Waz.Skill());
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(weapon.getWazSequence() + 1);
        for (var skill : waz.getSkillList()) for (var phase : skill.getPhasesInfo()) {
            for (var unit : phase.getSkillUnitCollection()) for (var event : unit.getSkillInfoObjectList()) {
                if (event instanceof CEventChange change) for (var jump : change.getBsdxInfoCollectionList2()) {
                    if (Integer.valueOf(16).equals(jump.getInt1()) && List.of(1).equals(jump.getTypeList())
                            && jump.getParamList().size() == 2 && Objects.equals(sourceGroup, jump.getParamList().get(0))) {
                        jump.setParamList(new ArrayList<>(List.of(TARGET_GROUP, jump.getParamList().get(1) + 1)));
                    }
                }
            }
        }
        int originalSkills = waz.getSkillList().size();
        Fixture f = new Fixture(mek, waz, originalWeapons, originalSkills, mekPath, wazPath, mekBytes, wazBytes,
                sourceMek, sourceWaz, sourceMekTree, sourceWazTree);
        return f;
    }

    private static void customize(Fixture f) {
        TsukuyomiCustomizer.INSTANCE.customizeBeforeWrite(f.mek(), f.waz());
    }

    private static Snapshot snapshot(Fixture f) {
        return new Snapshot(f.mek().getMekWeaponInfoMap().size(), f.waz().getSkillList().size(),
                JSON.valueToTree(f.mek().getMekWeaponInfoMap()), JSON.valueToTree(f.waz().getSkillList()),
                JSON.valueToTree(f.mek().getMekMaterialBlock().getTrailingEntries()), JSON.valueToTree(f.mek().getMekAiInfoList()));
    }

    private static void assertOriginalPrefix(Snapshot before, Fixture f) {
        Set<String> editedWeapons = Set.of();
        Set<String> editedSkills = Set.of();
        for (int i = 0; i < before.weapons(); i++) {
            var weapon = f.mek().getMekWeaponInfoMap().get(i);
            if (!editedWeapons.contains(weapon.getWeaponName()))
                assertEquals(before.weaponTree().get(Integer.toString(i)), JSON.valueToTree(weapon));
        }
        for (int i = 0; i < before.skills(); i++) {
            var skill = f.waz().getSkillList().get(i);
            if (!editedSkills.contains(Objects.toString(skill.getSkillNameEnglish(), "")))
                assertEquals(before.skillTree().get(i), JSON.valueToTree(skill));
        }
        assertEquals(before.materialTree(), JSON.valueToTree(f.mek().getMekMaterialBlock().getTrailingEntries().subList(0, before.weapons())));
        assertEquals(before.aiTree(), JSON.valueToTree(f.mek().getMekAiInfoList()));
    }

    private static void assertSourceUnchanged(Fixture f) throws Exception {
        assertEquals(f.sourceMekTree(), JSON.valueToTree(f.sourceMek()));
        assertEquals(f.sourceWazTree(), JSON.valueToTree(f.sourceWaz()));
        assertArrayEquals(f.mekBytes(), Files.readAllBytes(f.mekPath()), "original BHE MEK is read-only");
        assertArrayEquals(f.wazBytes(), Files.readAllBytes(f.wazPath()), "original BHE WAZ is read-only");
    }

    private static void assertJapanese(String text) throws Exception {
        assertNotNull(text);
        assertFalse(text.isBlank());
        var charset = Charset.forName(CHARSET);
        assertEquals(text, charset.decode(charset.newEncoder().encode(CharBuffer.wrap(text))).toString());
    }

    private static JsonNode payload(Object value) {
        JsonNode tree = JSON.valueToTree(value);
        stripMetadata(tree);
        return tree;
    }

    private static void stripMetadata(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove(List.of("offset", "length", "slotNum", "unitDescription", "description"));
        node.forEach(TsukuyomiSixVariantsTest::stripMetadata);
    }

    private record Snapshot(int weapons, int skills, JsonNode weaponTree, JsonNode skillTree,
                            JsonNode materialTree, JsonNode aiTree) { }

    private record Fixture(Mek mek, Waz waz, int originalWeapons, int originalSkills, Path mekPath, Path wazPath,
                           byte[] mekBytes, byte[] wazBytes, com.giga.nexas.dto.bhe.mek.Mek sourceMek,
                           com.giga.nexas.dto.bhe.waz.Waz sourceWaz, JsonNode sourceMekTree, JsonNode sourceWazTree) { }

    private static Waz.Skill skill(Waz waz, String name, String english) {
        var matches = waz.getSkillList().stream()
                .filter(s -> name.equals(s.getSkillNameJapanese()) && english.equals(s.getSkillNameEnglish())).toList();
        assertEquals(1, matches.size(), "unique WAZ identity: " + name + "/" + english);
        return matches.get(0);
    }

}
