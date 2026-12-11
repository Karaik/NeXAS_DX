package com.giga.nexas.transfer.bhe2bsdx.meka.freja;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventValRandom;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProjectileHostFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FrejaCustomizerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";

    @TempDir
    Path output;

    @Test
    void realSpearImprovesBothBranchesAndPreservesOtherCombatData() throws Exception {
        Fixture fixture = fixture();
        int originalSkillCount = fixture.waz().getSkillList().size();
        Waz.Skill spear = skill(fixture.waz(), "スピア", "0002");
        CEventHit first = event(spear, 3, 41, CEventHit.class, 0);
        CEventHit second = event(spear, 5, 41, CEventHit.class, 0);
        int originalFirstPower = power(first).getBsdxInfoCollectionList().get(0).getParamList().get(0);
        int originalSecondPower = power(second).getBsdxInfoCollectionList().get(0).getParamList().get(0);
        CEventValRandom firstSpeed = event(spear, 3, 18, CEventValRandom.class, 0);
        CEventValRandom secondSpeed = event(spear, 5, 18, CEventValRandom.class, 0);
        List<Integer> originalSpeed = List.of(firstSpeed.getInt2(), firstSpeed.getInt5(), secondSpeed.getInt2(), secondSpeed.getInt5());
        JsonNode firstCombat = combatExceptPower(first);
        JsonNode secondCombat = combatExceptPower(second);
        JsonNode recovery = JSON.valueToTree(event(spear, 3, 18, CEventValRandom.class, 1));
        List<JsonNode> otherSkills = fixture.waz().getSkillList().stream()
                .filter(value -> value != spear).map(value -> JSON.<JsonNode>valueToTree(value)).toList();
        JsonNode sourceMek = JSON.valueToTree(fixture.sourceMek());
        JsonNode sourceWaz = JSON.valueToTree(fixture.sourceWaz());
        CEventValRandom numericDecoy = new CEventValRandom(3);
        numericDecoy.setStartFrame(firstSpeed.getStartFrame());
        numericDecoy.setEndFrame(firstSpeed.getEndFrame());
        numericDecoy.setInt1(firstSpeed.getInt1());
        numericDecoy.setInt2(firstSpeed.getInt2());
        numericDecoy.setInt3(firstSpeed.getInt3());
        numericDecoy.setInt4(firstSpeed.getInt4());
        numericDecoy.setInt5(firstSpeed.getInt5());
        numericDecoy.setInt6(firstSpeed.getInt6());
        SkillUnit decoyUnit = new SkillUnit(19, "非速度槽的数值负对照");
        decoyUnit.getSkillInfoObjectList().add(numericDecoy);
        spear.getPhasesInfo().get(2).getSkillUnitCollection().add(decoyUnit);
        JsonNode decoy = JSON.valueToTree(numericDecoy);

        FrejaCustomizer.INSTANCE.customizeBeforeWrite(context(fixture));

        assertTrue(power(first).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalFirstPower);
        assertTrue(power(second).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalSecondPower);
        List<Integer> actualSpeed = List.of(firstSpeed.getInt2(), firstSpeed.getInt5(), secondSpeed.getInt2(), secondSpeed.getInt5());
        for (int i = 0; i < originalSpeed.size(); i++) assertTrue(actualSpeed.get(i) > originalSpeed.get(i));
        assertEquals(firstCombat, combatExceptPower(first), "击退、补正和命中计数必须保留");
        assertEquals(secondCombat, combatExceptPower(second));
        assertEquals(recovery, JSON.valueToTree(event(spear, 3, 18, CEventValRandom.class, 1)));
        assertEquals(decoy, JSON.valueToTree(numericDecoy), "同数值的非速度槽事件不能被改写");
        assertTrue(fixture.waz().getSkillList().size() - originalSkillCount >= 6);
        assertEquals(otherSkills, fixture.waz().getSkillList().stream().limit(originalSkillCount)
                .filter(value -> value != spear).map(value -> JSON.<JsonNode>valueToTree(value)).toList());
        assertEquals(sourceMek, JSON.valueToTree(fixture.sourceMek()));
        assertEquals(sourceWaz, JSON.valueToTree(fixture.sourceWaz()), "不能通过共享列表改坏BHE源对象");
    }

    @Test
    void realGeneratedMekAndWazRetainTheReworkAndCanBeAppliedTwice() throws Exception {
        Fixture fixture = fixture();
        FollowupMekaContext context = context(fixture);
        FrejaCustomizer.INSTANCE.customizeBeforeWrite(context);
        JsonNode onceMek = JSON.valueToTree(fixture.mek());
        JsonNode onceWaz = JSON.valueToTree(fixture.waz());

        FrejaCustomizer.INSTANCE.customizeBeforeWrite(context);

        assertEquals(onceMek, JSON.valueToTree(fixture.mek()));
        assertEquals(onceWaz, JSON.valueToTree(fixture.waz()));
        BsdxBinService service = new BsdxBinService();
        Path mekFile = output.resolve("freja.mek");
        Path wazFile = output.resolve("freja.waz");
        service.generate(mekFile.toString(), fixture.mek(), CHARSET);
        service.generate(wazFile.toString(), fixture.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(mekFile.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(wazFile.toString(), CHARSET).getData();
        Path nextMek = output.resolve("freja-again.mek"), nextWaz = output.resolve("freja-again.waz");
        service.generate(nextMek.toString(), parsedMek, CHARSET); service.generate(nextWaz.toString(), parsedWaz, CHARSET);
        assertArrayEquals(Files.readAllBytes(mekFile), Files.readAllBytes(nextMek));
        assertArrayEquals(Files.readAllBytes(wazFile), Files.readAllBytes(nextWaz));
        assertEquals(fixture.mek().getMekBasicInfo().getMekDescription(), parsedMek.getMekBasicInfo().getMekDescription());
        assertLosslessJapanese(parsedMek.getMekBasicInfo().getMekDescription());
        assertLosslessJapanese(weapon(parsedMek).getWeaponDescription());
    }

    @Test
    void nonLiteralSecondAttackRefusesTheWholeBatchBeforeAnyWrite() throws Exception {
        Fixture fixture = fixture();
        power(event(skill(fixture.waz(), "スピア", "0002"), 5, 41, CEventHit.class, 0))
                .getBsdxInfoCollectionList().get(0).getTypeList().add(1);
        JsonNode beforeMek = JSON.valueToTree(fixture.mek());
        JsonNode beforeWaz = JSON.valueToTree(fixture.waz());

        assertThrows(IllegalStateException.class,
                () -> FrejaCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)));

        assertEquals(beforeMek, JSON.valueToTree(fixture.mek()));
        assertEquals(beforeWaz, JSON.valueToTree(fixture.waz()));
    }

    @Test
    void changedSecondAttackRootRefusesTheWholeBatchBeforeAnyWrite() throws Exception {
        assertSecondAttackRootRejected(false);
    }

    @Test
    void missingSecondAttackRootRefusesTheWholeBatchBeforeAnyWrite() throws Exception {
        assertSecondAttackRootRejected(true);
    }

    private static void assertSecondAttackRootRejected(boolean missing) throws Exception {
        Fixture fixture = fixture();
        var collection = power(event(skill(fixture.waz(), "スピア", "0002"),
                5, 41, CEventHit.class, 0)).getBsdxInfoCollectionList().get(0);
        Integer actualRoot = collection.getInt1();
        assertNotNull(actualRoot, "真实转换后的攻击表达式必须带root");
        collection.setInt1(missing ? null : actualRoot + 1);
        JsonNode beforeMek = JSON.valueToTree(fixture.mek());
        JsonNode beforeWaz = JSON.valueToTree(fixture.waz());

        assertThrows(IllegalStateException.class,
                () -> FrejaCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)),
                "只改变P5第二攻击的root，真实目标root=" + actualRoot + ", changed=" + collection.getInt1());

        assertEquals(beforeMek, JSON.valueToTree(fixture.mek()));
        assertEquals(beforeWaz, JSON.valueToTree(fixture.waz()));
    }

    @Test
    void retimedUniqueHitsRemainEditableInOriginalAndAppendedSpear() throws Exception {
        Fixture fixture = fixture();
        Waz.Skill spear = skill(fixture.waz(), "スピア", "0002");
        CEventHit first = event(spear, 3, 41, CEventHit.class, 0);
        CEventHit second = event(spear, 5, 41, CEventHit.class, 0);
        int originalPower = power(first).getBsdxInfoCollectionList().get(0).getParamList().get(0);
        for (CEventHit hit : List.of(first, second)) {
            hit.setStartFrame(hit.getStartFrame() + 1);
            hit.setEndFrame(hit.getEndFrame() + 1);
        }
        JsonNode retimedOriginal = JSON.valueToTree(spear);
        JsonNode source = JSON.valueToTree(fixture.sourceWaz());

        assertDoesNotThrow(() -> FrejaAdditionalVariants.appendAll(context(fixture)));
        assertEquals(retimedOriginal, JSON.valueToTree(spear));
        CEventHit appended = event(skill(fixture.waz(), "スピア・留め突き", "DX_SPEAR_ANCHOR"),
                3, 41, CEventHit.class, 0);
        assertTrue(power(appended).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalPower);

        assertDoesNotThrow(() -> FrejaCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)));
        assertSame(first, event(spear, 3, 41, CEventHit.class, 0));
        assertTrue(power(first).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalPower);
        assertEquals(source, JSON.valueToTree(fixture.sourceWaz()));
    }

    @Test
    void missingOrAdditionalUniqueHitRefusesBeforeAnyWrite() throws Exception {
        for (boolean missing : List.of(true, false)) {
            Fixture fixture = fixture();
            Waz.Skill spear = skill(fixture.waz(), "スピア", "0002");
            var hits = unit(spear, 3, 41).getSkillInfoObjectList();
            CEventHit original = event(spear, 3, 41, CEventHit.class, 0);
            if (missing) {
                hits.remove(original);
            } else {
                CEventHit extra = new CEventHit(original.getTypeId());
                extra.setStartFrame(original.getEndFrame() + 1);
                extra.setEndFrame(original.getEndFrame() + 2);
                hits.add(extra);
            }
            JsonNode beforeMek = JSON.valueToTree(fixture.mek()), beforeWaz = JSON.valueToTree(fixture.waz());

            assertThrows(IllegalStateException.class,
                    () -> FrejaCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)));

            assertEquals(beforeMek, JSON.valueToTree(fixture.mek()));
            assertEquals(beforeWaz, JSON.valueToTree(fixture.waz()));
        }
    }

    private static Fixture fixture() throws Exception {
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(
                "src/main/resources/game/bhe/mek/freja/freja.mek", CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(
                "src/main/resources/game/bhe/waz/freja/freja.waz", CHARSET).getData();
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "FrejaCustomizerTest");
        return new Fixture(sourceMek, sourceWaz, mek, waz);
    }

    private static FollowupMekaContext context(Fixture fixture) throws Exception {
        FollowupMekaContext context = new FollowupMekaContext();
        context.setReboundMek(fixture.mek());
        context.setReboundWaz(fixture.waz());
        ProjectileHostFixture.attach(context, 5, "tama05");
        return context;
    }

    private static Mek.MekWeaponInfo weapon(Mek mek) {
        return mek.getMekWeaponInfoMap().values().stream()
                .filter(value -> "スピア".equals(value.getWeaponName()) && "0003".equals(value.getWeaponSequence()))
                .reduce((left, right) -> { throw new AssertionError("武装身份不唯一"); }).orElseThrow();
    }

    private static Waz.Skill skill(Waz waz, String japanese, String english) {
        return waz.getSkillList().stream()
                .filter(value -> japanese.equals(value.getSkillNameJapanese()) && english.equals(value.getSkillNameEnglish()))
                .reduce((left, right) -> { throw new AssertionError("技能身份不唯一"); }).orElseThrow();
    }

    private static SkillUnit unit(Waz.Skill skill, int phase, int slot) {
        return skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                .filter(value -> Integer.valueOf(slot).equals(value.getUnitQuantity())).findFirst().orElseThrow();
    }

    private static <T extends SkillInfoObject> T event(Waz.Skill skill, int phase, int slot, Class<T> type, int index) {
        return unit(skill, phase, slot).getSkillInfoObjectList().stream()
                .filter(type::isInstance).map(type::cast)
                .sorted(java.util.Comparator.comparingInt(SkillInfoObject::getStartFrame))
                .toList().get(index);
    }

    private static CEventTerm power(CEventHit hit) {
        return (CEventTerm) hit.getCeventHitUnitList().stream()
                .filter(value -> Integer.valueOf(6).equals(value.getUnitSlotNum()) && Integer.valueOf(1).equals(value.getBuffer()))
                .findFirst().orElseThrow().getData();
    }

    private static JsonNode combatExceptPower(CEventHit hit) {
        JsonNode tree = JSON.valueToTree(hit);
        for (JsonNode node : tree.get("ceventHitUnitList")) {
            if (node.path("unitSlotNum").asInt(-1) == 6) {
                ((com.fasterxml.jackson.databind.node.ObjectNode) node).remove("data");
            }
        }
        return tree;
    }

    private static void assertLosslessJapanese(String text) throws Exception {
        assertNotNull(text);
        assertFalse(text.isBlank());
        var encoder = Charset.forName(CHARSET).newEncoder();
        assertEquals(text, Charset.forName(CHARSET).decode(encoder.encode(CharBuffer.wrap(text))).toString());
    }

    private record Fixture(com.giga.nexas.dto.bhe.mek.Mek sourceMek,
                           com.giga.nexas.dto.bhe.waz.Waz sourceWaz, Mek mek, Waz waz) { }
}
