package com.giga.nexas.transfer.bhe2bsdx.meka.katou;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KatouVariantTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";
    private static final String NAME = "トンファー・二連打";
    private static final String ENGLISH = "DX_TONFA_TWO_HIT";
    @TempDir Path output;

    @Test
    void realTonfaPreservesSourceDataAndUsesTheReboundStorageSkill() throws Exception {
        Fixture f = fixture();
        Waz.Skill original = skill(f.waz(), "T_AXE04");
        JsonNode sourceMek = JSON.valueToTree(f.sourceMek()), sourceWaz = JSON.valueToTree(f.sourceWaz());
        JsonNode originalSkills = JSON.valueToTree(f.waz().getSkillList());
        JsonNode originalWeapons = JSON.valueToTree(f.mek().getMekWeaponInfoMap());
        int weapons = f.mek().getMekWeaponInfoMap().size(), skills = f.waz().getSkillList().size();

        KatouCustomizer.INSTANCE.customizeBeforeWrite(context(f));

        assertTrue(f.mek().getMekWeaponInfoMap().size() - weapons >= 6);
        assertVariant(f.mek(), f.waz());
        assertTrue(f.mek().getMekWeaponInfoMap().size() <= 153);
        assertEquals(originalSkills, JSON.valueToTree(f.waz().getSkillList().subList(0, skills)));
        for (int i = 0; i < weapons; i++) {
            assertEquals(originalWeapons.get(Integer.toString(i)), JSON.valueToTree(f.mek().getMekWeaponInfoMap().get(i)));
        }
        Waz.Skill copy = skill(f.waz(), ENGLISH);
        assertEquals(JSON.valueToTree(event(original, 3, 41, CEventHit.class, 1, 5)),
                JSON.valueToTree(event(copy, 3, 41, CEventHit.class, 1, 5)));
        assertEquals(JSON.valueToTree(event(original, 5, 41, CEventHit.class, 1, 5)),
                JSON.valueToTree(event(copy, 5, 41, CEventHit.class, 1, 5)));
        CEventChange originalExit = event(original, 6, 71, CEventChange.class, 15, 15);
        CEventChange copiedExit = event(copy, 6, 71, CEventChange.class, 15, 15);
        assertNotSame(originalExit.getBsdxInfoCollectionList2().get(0).getParamList(),
                copiedExit.getBsdxInfoCollectionList2().get(0).getParamList());
        List<Integer> originalTarget = List.copyOf(originalExit.getBsdxInfoCollectionList2().get(0).getParamList());
        copiedExit.getBsdxInfoCollectionList2().get(0).getParamList().set(1, 999);
        assertEquals(originalTarget, originalExit.getBsdxInfoCollectionList2().get(0).getParamList());
        assertEquals(sourceMek, JSON.valueToTree(f.sourceMek()));
        assertEquals(sourceWaz, JSON.valueToTree(f.sourceWaz()));
        assertArrayEquals(f.mekBytes(), Files.readAllBytes(mekPath()));
        assertArrayEquals(f.wazBytes(), Files.readAllBytes(wazPath()));
    }

    @Test
    void generatedVariantIncludesTheStorageMaterialAndIsIdempotent() throws Exception {
        Fixture f = fixture();
        KatouCustomizer.INSTANCE.customizeBeforeWrite(context(f));
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        KatouCustomizer.INSTANCE.customizeBeforeWrite(context(f));
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        var block = f.mek().getMekMaterialBlock();
        int sourceIndex = weaponIndex(f.mek(), "トンファー連打");
        int donorIndex = weaponIndex(f.mek(), "トンファー収納");
        var copy = block.getTrailingEntries().get(weaponIndex(f.mek(), NAME));
        assertNotSame(block.getTrailingEntries().get(sourceIndex), copy);
        for (int i = 0; i < copy.getSpriteGroups().size(); i++) {
            int[] values = copy.getSpriteGroups().get(i);
            for (int expected : block.getTrailingEntries().get(sourceIndex).getSpriteGroups().get(i)) {
                assertTrue(java.util.Arrays.stream(values).anyMatch(v -> v == expected));
            }
            for (int expected : block.getTrailingEntries().get(donorIndex).getSpriteGroups().get(i)) {
                assertTrue(java.util.Arrays.stream(values).anyMatch(v -> v == expected));
            }
        }
        BsdxBinService service = new BsdxBinService();
        Path mek = output.resolve("katou.mek"), waz = output.resolve("katou.waz");
        service.generate(mek.toString(), f.mek(), CHARSET);
        service.generate(waz.toString(), f.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(mek.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(waz.toString(), CHARSET).getData();
        assertVariant(parsedMek, parsedWaz);
        assertEquals(parsedMek.getMekWeaponInfoMap().size(), parsedMek.getMekMaterialBlock().getTrailingEntries().size());
        String text = weapon(parsedMek, NAME).getWeaponDescription();
        assertEquals(text, Charset.forName(CHARSET).decode(Charset.forName(CHARSET).newEncoder()
                .encode(CharBuffer.wrap(text))).toString());
    }

    @Test
    void missingLoopNeverBindsTheRemainingEndEvent() throws Exception {
        for (int phase : List.of(3, 5)) {
            Fixture f = fixture();
            Waz.Skill original = skill(f.waz(), "T_AXE04");
            CEventChange loop = event(original, phase, 71, CEventChange.class, 3, 3);
            CEventChange end = event(original, phase, 71, CEventChange.class, 40, 40);
            var changes = original.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                    .filter(u -> Integer.valueOf(71).equals(u.getUnitQuantity())).findFirst().orElseThrow()
                    .getSkillInfoObjectList();
            changes.remove(loop);
            JsonNode beforeMek = JSON.valueToTree(f.mek()), beforeWaz = JSON.valueToTree(f.waz());

            assertThrows(IllegalStateException.class,
                    () -> KatouCustomizer.INSTANCE.customizeBeforeWrite(context(f)));

            assertEquals(beforeMek, JSON.valueToTree(f.mek()));
            assertEquals(beforeWaz, JSON.valueToTree(f.waz()));
            assertEquals(1, changes.size());
            assertSame(end, changes.get(0));
        }
    }

    private static void assertVariant(Mek mek, Waz waz) {
        Waz.Skill copy = skill(waz, ENGLISH);
        assertEquals(waz.getSkillList().indexOf(copy), weapon(mek, NAME).getWazSequence());
        List<Integer> expected = List.of(mek.getMekBasicInfo().getWazFileSequence(),
                waz.getSkillList().indexOf(skill(waz, "0009")));
        assertTrue(copy.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .flatMap(u -> u.getSkillInfoObjectList().stream()).filter(CEventChange.class::isInstance)
                .map(CEventChange.class::cast).flatMap(c -> c.getBsdxInfoCollectionList2().stream())
                .anyMatch(target -> List.of(1).equals(target.getTypeList()) && expected.equals(target.getParamList())));
    }
    private static Fixture fixture() throws Exception {
        byte[] mekBytes = Files.readAllBytes(mekPath()), wazBytes = Files.readAllBytes(wazPath());
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath().toString(), CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath().toString(), CHARSET).getData();
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "KatouVariantTest");
        // 本测试只迁移本角色显式Change目标，模拟最终group不等于BHE源19的调用边界。
        for (Waz.Skill s : waz.getSkillList()) {
            if (s == null) continue;
            for (var p : s.getPhasesInfo()) for (var u : p.getSkillUnitCollection()) for (var o : u.getSkillInfoObjectList()) {
                if (o instanceof CEventChange c) for (var collection : c.getBsdxInfoCollectionList2()) {
                    if (collection.getParamList().size() == 2 && Integer.valueOf(19).equals(collection.getParamList().get(0))) {
                        collection.setParamList(new java.util.ArrayList<>(List.of(233, collection.getParamList().get(1))));
                    }
                }
            }
        }
        mek.getMekBasicInfo().setWazFileSequence(233);
        return new Fixture(sourceMek, sourceWaz, mek, waz, mekBytes, wazBytes);
    }
    private static Path mekPath() { return Path.of("src/main/resources/game/bhe/mek/katou/katou.mek"); }
    private static Path wazPath() { return Path.of("src/main/resources/game/bhe/waz/katou/katou.waz"); }
    private static FollowupMekaContext context(Fixture f) {
        FollowupMekaContext c = new FollowupMekaContext(); c.setReboundMek(f.mek()); c.setReboundWaz(f.waz()); return c;
    }
    private static Waz.Skill skill(Waz waz, String english) {
        Waz.Skill result = waz.getSkillList().stream().filter(s -> s != null && english.equals(s.getSkillNameEnglish()))
                .reduce((a, b) -> { throw new AssertionError("技能身份重复"); }).orElse(null);
        assertNotNull(result, "应存在技能 " + english);
        return result;
    }
    private static Mek.MekWeaponInfo weapon(Mek mek, String name) { return mek.getMekWeaponInfoMap().get(weaponIndex(mek, name)); }
    private static int weaponIndex(Mek mek, String name) {
        return mek.getMekWeaponInfoMap().entrySet().stream().filter(e -> name.equals(e.getValue().getWeaponName()))
                .reduce((a, b) -> { throw new AssertionError("武装身份重复"); }).orElseThrow().getKey();
    }

    private static <T extends SkillInfoObject> T event(Waz.Skill skill, int phase, int slot, Class<T> type, int start, int end) {
        return skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(type::isInstance).map(type::cast)
                .filter(e -> Integer.valueOf(start).equals(e.getStartFrame()) && Integer.valueOf(end).equals(e.getEndFrame()))
                .reduce((a, b) -> { throw new AssertionError("事件身份重复"); }).orElseThrow();
    }
    private record Fixture(com.giga.nexas.dto.bhe.mek.Mek sourceMek, com.giga.nexas.dto.bhe.waz.Waz sourceWaz,
                           Mek mek, Waz waz, byte[] mekBytes, byte[] wazBytes) { }
}
