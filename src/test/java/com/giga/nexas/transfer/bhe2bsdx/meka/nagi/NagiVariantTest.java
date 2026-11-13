package com.giga.nexas.transfer.bhe2bsdx.meka.nagi;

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

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NagiVariantTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";
    private static final String NAME = "瞬間ディフレクト";
    private static final String ENGLISH = "DX_QUICK_DEFLECT";
    @TempDir Path output;

    @Test
    void realDeflectAddsAShortGuardAndStrongerCounterWithoutEditingOriginals() throws Exception {
        Fixture f = fixture();
        Waz.Skill original = skill(f.waz(), "0016");
        JsonNode originalSkills = JSON.valueToTree(f.waz().getSkillList());
        JsonNode originalWeapons = JSON.valueToTree(f.mek().getMekWeaponInfoMap());
        JsonNode sourceMek = JSON.valueToTree(f.sourceMek());
        JsonNode sourceWaz = JSON.valueToTree(f.sourceWaz());
        int weaponCount = f.mek().getMekWeaponInfoMap().size();
        int skillCount = f.waz().getSkillList().size();
        int tailCount = f.mek().getMekMaterialBlock().getTrailingEntries().size();

        NagiCustomizer.INSTANCE.customizeBeforeWrite(context(f));

        int addedWeapons = f.mek().getMekWeaponInfoMap().size() - weaponCount;
        assertTrue(addedWeapons >= 6);
        assertTrue(f.mek().getMekWeaponInfoMap().size() <= 153);
        assertVariant(f.mek(), f.waz());
        assertEquals(originalSkills, JSON.valueToTree(f.waz().getSkillList().subList(0, skillCount)));
        for (int i = 0; i < weaponCount; i++) {
            assertEquals(originalWeapons.get(Integer.toString(i)), JSON.valueToTree(f.mek().getMekWeaponInfoMap().get(i)));
        }
        assertTrue(f.waz().getSkillList().size() - skillCount >= addedWeapons);
        assertEquals(tailCount + addedWeapons, f.mek().getMekMaterialBlock().getTrailingEntries().size());
        Waz.Skill copy = skill(f.waz(), ENGLISH);
        CEventHit originalHit = event(original, 2, 41, CEventHit.class, 0);
        CEventHit copiedHit = event(copy, 2, 41, CEventHit.class, 0);
        assertEquals(combatExceptPower(originalHit), combatExceptPower(copiedHit));
        assertEquals(JSON.valueToTree(event(original, 2, 71, CEventChange.class, 0)),
                JSON.valueToTree(event(copy, 2, 71, CEventChange.class, 0)));
        assertEquals(values(event(original, 1, 36, CEventVal.class, 1)),
                values(event(copy, 2, 36, CEventVal.class, 0)));
        var originalChange = event(original, 1, 71, CEventChange.class, 0);
        var copiedChange = event(copy, 1, 71, CEventChange.class, 0);
        assertEquals(JSON.valueToTree(originalChange.getBsdxInfoCollectionList1()),
                JSON.valueToTree(copiedChange.getBsdxInfoCollectionList1()));
        assertEquals(JSON.valueToTree(originalChange.getBsdxInfoCollectionList2()),
                JSON.valueToTree(copiedChange.getBsdxInfoCollectionList2()));
        assertNotSame(originalChange.getBsdxInfoCollectionList1(), copiedChange.getBsdxInfoCollectionList1());
        assertNotSame(originalChange.getBsdxInfoCollectionList1().get(0), copiedChange.getBsdxInfoCollectionList1().get(0));
        List<Integer> originalTypes = List.copyOf(originalChange.getBsdxInfoCollectionList1().get(0).getTypeList());
        copiedChange.getBsdxInfoCollectionList1().get(0).getTypeList().set(0, 999);
        assertEquals(originalTypes, originalChange.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(sourceMek, JSON.valueToTree(f.sourceMek()));
        assertEquals(sourceWaz, JSON.valueToTree(f.sourceWaz()));
        assertArrayEquals(f.mekBytes(), Files.readAllBytes(mekPath()));
        assertArrayEquals(f.wazBytes(), Files.readAllBytes(wazPath()));
    }

    @Test
    void generatedVariantHasIndependentMaterialAndDoesNotDuplicateOnReapply() throws Exception {
        Fixture f = fixture();
        NagiCustomizer.INSTANCE.customizeBeforeWrite(context(f));
        JsonNode onceMek = JSON.valueToTree(f.mek());
        JsonNode onceWaz = JSON.valueToTree(f.waz());
        NagiCustomizer.INSTANCE.customizeBeforeWrite(context(f));
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        var block = f.mek().getMekMaterialBlock();
        int sourceIndex = f.mek().getMekWeaponInfoMap().entrySet().stream()
                .filter(e -> "シールド：ディフレクト".equals(e.getValue().getWeaponName())).findFirst().orElseThrow().getKey();
        var source = block.getTrailingEntries().get(sourceIndex);
        int copyIndex = f.mek().getMekWeaponInfoMap().entrySet().stream()
                .filter(e -> NAME.equals(e.getValue().getWeaponName())).findFirst().orElseThrow().getKey();
        var copy = block.getTrailingEntries().get(copyIndex);
        assertNotSame(source, copy);
        assertEquals(JSON.valueToTree(source.getSpriteGroups()), JSON.valueToTree(copy.getSpriteGroups()));
        assertNotSame(source.getSpriteGroups(), copy.getSpriteGroups());
        for (int i = 0; i < source.getSpriteGroups().size(); i++) {
            assertNotSame(source.getSpriteGroups().get(i), copy.getSpriteGroups().get(i));
        }
        BsdxBinService service = new BsdxBinService();
        Path mek = output.resolve("nagi.mek"), waz = output.resolve("nagi.waz");
        service.generate(mek.toString(), f.mek(), CHARSET);
        service.generate(waz.toString(), f.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(mek.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(waz.toString(), CHARSET).getData();
        assertVariant(parsedMek, parsedWaz);
        Path nextMek = output.resolve("nagi-again.mek"), nextWaz = output.resolve("nagi-again.waz");
        service.generate(nextMek.toString(), parsedMek, CHARSET);
        service.generate(nextWaz.toString(), parsedWaz, CHARSET);
        assertArrayEquals(Files.readAllBytes(mek), Files.readAllBytes(nextMek));
        assertArrayEquals(Files.readAllBytes(waz), Files.readAllBytes(nextWaz));
        assertEquals(parsedMek.getMekWeaponInfoMap().size(), parsedMek.getMekMaterialBlock().getTrailingEntries().size());
        String description = weapon(parsedMek, NAME).getWeaponDescription();
        assertEquals(description, Charset.forName(CHARSET).decode(Charset.forName(CHARSET).newEncoder()
                .encode(CharBuffer.wrap(description))).toString());
    }

    private static void assertVariant(Mek mek, Waz waz) {
        Waz.Skill source = skill(waz, "0016");
        Waz.Skill copy = skill(waz, ENGLISH);
        assertEquals(NAME, copy.getSkillNameJapanese());
        var weapon = weapon(mek, NAME);
        assertEquals(weapon(mek, "シールド：ディフレクト").getWeaponSequence(), weapon.getWeaponSequence());
        assertEquals(waz.getSkillList().indexOf(copy), weapon.getWazSequence());
        CEventChange originalGuard = event(source, 1, 71, CEventChange.class, 0);
        CEventChange shortGuard = event(copy, 1, 71, CEventChange.class, 0);
        assertTrue(shortGuard.getEndFrame() >= shortGuard.getStartFrame());
        assertTrue(shortGuard.getEndFrame() - shortGuard.getStartFrame()
                < originalGuard.getEndFrame() - originalGuard.getStartFrame());
        CEventVal armorOff = event(copy, 1, 36, CEventVal.class, 1);
        assertTrue(armorOff.getStartFrame() > shortGuard.getEndFrame());
        assertTrue(armorOff.getStartFrame() < event(source, 1, 36, CEventVal.class, 1).getStartFrame());
        assertEquals(values(event(source, 1, 36, CEventVal.class, 1)), values(armorOff));
        assertTrue(power(event(copy, 2, 41, CEventHit.class, 0))
                > power(event(source, 2, 41, CEventHit.class, 0)));
    }

    private static int power(CEventHit hit) {
        return ((CEventTerm) hit.getCeventHitUnitList().stream()
                .filter(value -> Integer.valueOf(6).equals(value.getUnitSlotNum()))
                .findFirst().orElseThrow().getData()).getBsdxInfoCollectionList().get(0).getParamList().get(0);
    }

    private static JsonNode combatExceptPower(CEventHit hit) {
        JsonNode tree = JSON.valueToTree(hit);
        for (JsonNode node : tree.get("ceventHitUnitList")) {
            if (node.path("unitSlotNum").asInt(-1) == 6) {
                ((ObjectNode) node).remove("data");
            }
        }
        return tree;
    }

    private static Fixture fixture() throws Exception {
        byte[] mekBytes = Files.readAllBytes(mekPath()), wazBytes = Files.readAllBytes(wazPath());
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath().toString(), CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath().toString(), CHARSET).getData();
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "NagiVariantTest");
        int sourceGroup = mek.getMekBasicInfo().getWazFileSequence();
        mek.getMekBasicInfo().setWazFileSequence(233);
        for (var s : waz.getSkillList()) for (var phase : s.getPhasesInfo())
            for (var unit : phase.getSkillUnitCollection()) for (var value : unit.getSkillInfoObjectList())
                if (value instanceof CEventChange change) for (var destination : change.getBsdxInfoCollectionList2())
                    if (Integer.valueOf(16).equals(destination.getInt1()) && List.of(1).equals(destination.getTypeList())
                            && destination.getParamList().size() == 2 && Integer.valueOf(sourceGroup).equals(destination.getParamList().get(0)))
                        destination.setParamList(new java.util.ArrayList<>(List.of(233, destination.getParamList().get(1))));
        FollowupMekaContext prepared = new FollowupMekaContext(); prepared.setReboundMek(mek); prepared.setReboundWaz(waz);
        NagiCommonFixture.attach(prepared);
        return new Fixture(sourceMek, sourceWaz, mek, waz, mekBytes, wazBytes);
    }

    private static Path mekPath() { return Path.of("src/main/resources/game/bhe/mek/nagi/nagi.mek"); }
    private static Path wazPath() { return Path.of("src/main/resources/game/bhe/waz/nagi/nagi.waz"); }
    private static FollowupMekaContext context(Fixture f) throws Exception {
        FollowupMekaContext c = new FollowupMekaContext(); c.setReboundMek(f.mek()); c.setReboundWaz(f.waz());
        NagiCommonFixture.attach(c); return c;
    }
    private static Waz.Skill skill(Waz waz, String english) {
        Waz.Skill result = waz.getSkillList().stream().filter(s -> s != null && english.equals(s.getSkillNameEnglish()))
                .reduce((a, b) -> { throw new AssertionError("技能身份重复"); }).orElse(null);
        assertNotNull(result, "应存在技能 " + english);
        return result;
    }
    private static Mek.MekWeaponInfo weapon(Mek mek, String name) {
        return mek.getMekWeaponInfoMap().values().stream().filter(w -> name.equals(w.getWeaponName()))
                .reduce((a, b) -> { throw new AssertionError("武装身份重复"); }).orElseThrow();
    }
    private static <T extends SkillInfoObject> T event(Waz.Skill skill, int phase, int slot, Class<T> type, int index) {
        return skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(type::isInstance).map(type::cast)
                .sorted(java.util.Comparator.comparingInt(SkillInfoObject::getStartFrame))
                .toList().get(index);
    }
    private static List<Integer> values(CEventVal e) { return List.of(e.getInt1(), e.getInt2(), e.getInt3(), e.getInt4()); }
    private record Fixture(com.giga.nexas.dto.bhe.mek.Mek sourceMek, com.giga.nexas.dto.bhe.waz.Waz sourceWaz,
                           Mek mek, Waz waz, byte[] mekBytes, byte[] wazBytes) { }
}
