package com.giga.nexas.transfer.bhe2bsdx.meka.yuri;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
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

class YuriCustomizerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CHARSET = "windows-31j";

    @TempDir
    Path output;

    @Test
    void realDaggerAndSidestepKeepTheirDistinctCombatRoles() throws Exception {
        Fixture fixture = fixture();
        int originalSkillCount = fixture.waz().getSkillList().size();
        Waz.Skill dagger = skill(fixture.waz(), "アサシンダガー", "STRAIGHT04");
        Waz.Skill sidestep = skill(fixture.waz(), "サイドステップキック", "SIDESTEPKICK04");
        CEventHit daggerHit = event(dagger, 3, 41, CEventHit.class, 0);
        CEventChange hitExit = event(dagger, 3, 71, CEventChange.class, 0);
        int originalPower = power(daggerHit).getBsdxInfoCollectionList().get(0).getParamList().get(0);
        int originalDuration = daggerHit.getEndFrame() - daggerHit.getStartFrame();
        CEventValRandom step = event(sidestep, 1, 18, CEventValRandom.class, 0);
        int originalStep = step.getInt2();
        JsonNode daggerCombat = combatExceptPowerAndFrames(daggerHit);
        JsonNode conditions = JSON.valueToTree(hitExit.getBsdxInfoCollectionList1());
        JsonNode transition = JSON.valueToTree(hitExit.getBsdxInfoCollectionList2());
        JsonNode timeout = JSON.valueToTree(event(dagger, 3, 71, CEventChange.class, 1));
        JsonNode kickHit = JSON.valueToTree(event(sidestep, 1, 41, CEventHit.class, 0));
        JsonNode recovery = JSON.valueToTree(event(sidestep, 1, 18, CEventValRandom.class, 1));
        List<JsonNode> otherSkills = fixture.waz().getSkillList().stream()
                .filter(value -> value != dagger && value != sidestep).map(value -> JSON.<JsonNode>valueToTree(value)).toList();
        JsonNode sourceMek = JSON.valueToTree(fixture.sourceMek());
        JsonNode sourceWaz = JSON.valueToTree(fixture.sourceWaz());

        YuriCustomizer.INSTANCE.customizeBeforeWrite(context(fixture));

        assertTrue(power(daggerHit).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalPower);
        assertTrue(daggerHit.getEndFrame() - daggerHit.getStartFrame() > originalDuration);
        assertTrue(step.getInt2() > originalStep);
        assertEquals(daggerCombat, combatExceptPowerAndFrames(daggerHit));
        assertEquals(conditions, JSON.valueToTree(hitExit.getBsdxInfoCollectionList1()));
        assertEquals(transition, JSON.valueToTree(hitExit.getBsdxInfoCollectionList2()));
        assertEquals(timeout, JSON.valueToTree(event(dagger, 3, 71, CEventChange.class, 1)));
        assertEquals(kickHit, JSON.valueToTree(event(sidestep, 1, 41, CEventHit.class, 0)));
        assertEquals(recovery, JSON.valueToTree(event(sidestep, 1, 18, CEventValRandom.class, 1)));
        assertTrue(fixture.waz().getSkillList().size() - originalSkillCount >= 6);
        assertEquals(otherSkills, fixture.waz().getSkillList().stream().limit(originalSkillCount)
                .filter(value -> value != dagger && value != sidestep).map(value -> JSON.<JsonNode>valueToTree(value)).toList());
        assertEquals(sourceMek, JSON.valueToTree(fixture.sourceMek()));
        assertEquals(sourceWaz, JSON.valueToTree(fixture.sourceWaz()));
    }

    @Test
    void generatedMekAndWazPreserveReworkAndIdempotence() throws Exception {
        Fixture fixture = fixture();
        FollowupMekaContext context = context(fixture);
        YuriCustomizer.INSTANCE.customizeBeforeWrite(context);
        JsonNode onceMek = JSON.valueToTree(fixture.mek());
        JsonNode onceWaz = JSON.valueToTree(fixture.waz());

        YuriCustomizer.INSTANCE.customizeBeforeWrite(context);

        assertEquals(onceMek, JSON.valueToTree(fixture.mek()));
        assertEquals(onceWaz, JSON.valueToTree(fixture.waz()));
        BsdxBinService service = new BsdxBinService();
        Path mekFile = output.resolve("yuri.mek");
        Path wazFile = output.resolve("yuri.waz");
        service.generate(mekFile.toString(), fixture.mek(), CHARSET);
        service.generate(wazFile.toString(), fixture.waz(), CHARSET);
        Mek parsedMek = (Mek) service.parse(mekFile.toString(), CHARSET).getData();
        Waz parsedWaz = (Waz) service.parse(wazFile.toString(), CHARSET).getData();
        Path nextMek = output.resolve("yuri-again.mek"), nextWaz = output.resolve("yuri-again.waz");
        service.generate(nextMek.toString(), parsedMek, CHARSET); service.generate(nextWaz.toString(), parsedWaz, CHARSET);
        assertArrayEquals(Files.readAllBytes(mekFile), Files.readAllBytes(nextMek));
        assertArrayEquals(Files.readAllBytes(wazFile), Files.readAllBytes(nextWaz));
        assertEquals(fixture.mek().getMekBasicInfo().getMekDescription(), parsedMek.getMekBasicInfo().getMekDescription());
        assertLosslessJapanese(parsedMek.getMekBasicInfo().getMekDescription());
        assertLosslessJapanese(weapon(parsedMek, "アサシンダガー", "0004").getWeaponDescription());
        assertLosslessJapanese(weapon(parsedMek, "サイドステップキック", "NAGE").getWeaponDescription());
    }

    @Test
    void duplicateSkillIdentityRefusesInsteadOfEditingAnArbitraryMatch() throws Exception {
        Fixture fixture = fixture();
        Waz.Skill duplicate = new Waz.Skill();
        duplicate.setSkillNameJapanese("アサシンダガー");
        duplicate.setSkillNameEnglish("STRAIGHT04");
        fixture.waz().getSkillList().add(duplicate);
        JsonNode beforeMek = JSON.valueToTree(fixture.mek());
        JsonNode beforeWaz = JSON.valueToTree(fixture.waz());

        assertThrows(IllegalStateException.class,
                () -> YuriCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)));

        assertEquals(beforeMek, JSON.valueToTree(fixture.mek()));
        assertEquals(beforeWaz, JSON.valueToTree(fixture.waz()));
    }

    @Test
    void retimedUniqueHitRemainsEditableInOriginalAndAppendedDagger() throws Exception {
        Fixture fixture = fixture();
        Waz.Skill dagger = skill(fixture.waz(), "アサシンダガー", "STRAIGHT04");
        CEventHit hit = event(dagger, 3, 41, CEventHit.class, 0);
        int originalPower = power(hit).getBsdxInfoCollectionList().get(0).getParamList().get(0);
        hit.setStartFrame(hit.getStartFrame() + 1);
        hit.setEndFrame(hit.getEndFrame() + 1);
        JsonNode retimedOriginal = JSON.valueToTree(dagger);
        JsonNode source = JSON.valueToTree(fixture.sourceWaz());

        assertDoesNotThrow(() -> YuriAdditionalVariants.append(context(fixture)));
        assertEquals(retimedOriginal, JSON.valueToTree(dagger));
        CEventHit appended = event(skill(fixture.waz(), "アサシンダガー・速刺", "DX_ASSASSIN_QUICK"),
                3, 41, CEventHit.class, 0);
        assertTrue(power(appended).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalPower);

        assertDoesNotThrow(() -> YuriCustomizer.INSTANCE.customizeBeforeWrite(context(fixture)));
        assertSame(hit, event(dagger, 3, 41, CEventHit.class, 0));
        assertTrue(power(hit).getBsdxInfoCollectionList().get(0).getParamList().get(0) > originalPower);
        assertEquals(source, JSON.valueToTree(fixture.sourceWaz()));
    }

    private static Fixture fixture() throws Exception {
        BheBinService service = new BheBinService();
        var sourceMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(
                "src/main/resources/game/bhe/mek/yuri/yuri.mek", CHARSET).getData();
        var sourceWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(
                "src/main/resources/game/bhe/waz/yuri/yuri.waz", CHARSET).getData();
        Mek mek = new BheToBsdxMekConverter().convert(sourceMek);
        Waz waz = new BheToBsdxWazConverter().convert(sourceWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "YuriCustomizerTest");
        return new Fixture(sourceMek, sourceWaz, mek, waz);
    }

    private static FollowupMekaContext context(Fixture fixture) throws Exception {
        FollowupMekaContext context = new FollowupMekaContext();
        context.setReboundMek(fixture.mek());
        context.setReboundWaz(fixture.waz());
        ProjectileHostFixture.attach(context, 1, "tama01");
        return context;
    }

    private static Mek.MekWeaponInfo weapon(Mek mek, String japanese, String sequence) {
        return mek.getMekWeaponInfoMap().values().stream()
                .filter(value -> japanese.equals(value.getWeaponName()) && sequence.equals(value.getWeaponSequence()))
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

    private static JsonNode combatExceptPowerAndFrames(CEventHit hit) {
        var tree = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.valueToTree(hit);
        tree.remove(List.of("startFrame", "endFrame"));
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
