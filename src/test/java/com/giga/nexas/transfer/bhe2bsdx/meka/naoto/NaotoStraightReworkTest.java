package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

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
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import java.util.stream.Stream;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Literal contracts from the reviewed native timeline; actual hit/cancel/armor still require runtime. */
class NaotoStraightReworkTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j";
    @TempDir Path output;

    @Test
    void originalStraightStartsAtEightAndKeepsTheWholeAttackAndEffectPayload() throws Exception {
        Fixture f = fixture();
        ObjectNode expectedHit = tree(event(f.straight, 41, CEventHit.class, 17, 30)).deepCopy();
        expectedHit.put("startFrame", 8); expectedHit.put("endFrame", 21);
        ((ObjectNode) expectedHit.get("ceventHitUnitList").get(0).get("data").get("bsdxInfoCollectionList").get(0))
                .set("paramList", JSON.valueToTree(List.of(60)));
        ObjectNode expectedEffect = tree(event(f.straight, 48, CEventEffect.class, 17, 30)).deepCopy();
        expectedEffect.put("startFrame", 8); expectedEffect.put("endFrame", 21);
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertEquals(expectedHit, tree(event(f.straight, 41, CEventHit.class, 8, 21)), "only outer hit clock and direct power change; reaction/inner clock/cancel flag remain native");
        assertEquals(expectedEffect, tree(event(f.straight, 48, CEventEffect.class, 8, 21)), "eight relative effect units remain0..13, including rebound references");
        assertEquals(List.of(0, 28, 0, 0, 12, 0), six(event(f.straight, 18, CEventValRandom.class, 8, 13)));
        assertEquals(List.of(1, 0, 0, 0, 0, 0), six(event(f.straight, 18, CEventValRandom.class, 14, 28)), "brake keeps relative current speed to zero");
        assertEquals(List.of("0..3", "4..6", "7..7", "8..10", "11..13", "14..38", "39..48"), windows(f.straight, 0));
        assertEquals(List.of("0..0", "7..7", "38..38"), windows(f.straight, 52));
        event(f.straight, 53, CEventVoice.class, 6, 6);
        event(f.straight, 6, CEventSpriteYure.class, 8, 33);
        event(f.straight, 10, CEventValRandom.class, 7, 7);
        event(f.straight, 15, CEventTerm.class, 8, 8);
        event(f.straight, 45, CEventEscape.class, 4, 21);
        event(f.straight, 70, CEventVal.class, 8, 8);
        event(f.straight, 71, CEventChange.class, 48, 48);
        assertEquals(0, f.weapon.getHeatMinConsumption()); assertEquals(10, f.weapon.getHeatMaxConsumption());
    }

    @Test
    void entryPhysicsAndShortArmorHaveExplicitClearAndBothCancelDoors() throws Exception {
        Fixture f = fixture(); NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        for (int slot : List.of(24, 27, 28)) assertEquals(List.of(0, 100, 0, 100), four(event(f.straight, slot, CEventVal.class, 0, 0)));
        assertEquals(List.of(0, 50, 0, 0, 50, 0), six(event(f.straight, 21, CEventValRandom.class, 0, 0)));
        assertEquals(List.of(0, 100, 0, 100), four(event(f.straight, 27, CEventVal.class, 39, 48)));
        assertEquals(List.of(0, 4, 0, 4), four(event(f.straight, 36, CEventVal.class, 0, 0)));
        assertEquals(List.of(0, 0, 0, 0), four(event(f.straight, 36, CEventVal.class, 8, 8)));
        assertEquals(List.of(0, 1, 0, 1), four(event(f.straight, 47, CEventVal.class, 0, 0)), "ordinary door also permits ordinary D search");
        assertEquals(List.of(0, 3, 0, 3), four(event(f.straight, 47, CEventVal.class, 1, 47)), "dedicated SD begins1");
    }

    @Test
    void existingFinisherIdentityIsRetainedAndOnlyApprovedOriginalChanges() throws Exception {
        Fixture f = fixture(); int oldSize = f.waz.getSkillList().size(); JsonNode before = tree(f.waz.getSkillList());
        JsonNode material = tree(f.mek.getMekMaterialBlock().getTrailingEntries());
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertSame(f.straight, f.waz.getSkillList().get(13));
        var route = event(skill(f.waz, "DX_HIT_CONFIRM_ONE_TWO"), 71, CEventChange.class, 11, 16);
        assertEquals(List.of(233, 13), route.getBsdxInfoCollectionList2().get(0).getParamList());
        for (int i = 0; i < oldSize; i++) if (i != 13) assertTrue(before.get(i).equals(tree(f.waz.getSkillList().get(i))), "unrelated original skill" + i);
        assertEquals(material, tree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, material.size())));
        assertEquals(f.rawMekBefore, tree(f.rawMek)); assertEquals(f.rawWazBefore, tree(f.rawWaz));
    }

    @Test
    void reapplyAndRealBinaryRoundTripKeepTheNewTimeline() throws Exception {
        Fixture f = fixture(); NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        JsonNode mek = tree(f.mek), waz = tree(f.waz);
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertTrue(mek.equals(tree(f.mek)) && waz.equals(tree(f.waz)), "reapply changes no payload or equipment count");
        BsdxBinService service = new BsdxBinService(); Path p = output.resolve("naoto.waz"), again = output.resolve("again.waz");
        service.generate(p.toString(), f.waz, CS); Waz parsed = (Waz) service.parse(p.toString(), CS).getData();
        event(skill(parsed, "STRAIGHT04"), 41, CEventHit.class, 8, 21);
        event(skill(parsed, "STRAIGHT04"), 71, CEventChange.class, 48, 48);
        NaotoStraightRework.prepare(skill(parsed, "STRAIGHT04"), f.weapon).run();
        service.generate(again.toString(), parsed, CS); assertArrayEquals(Files.readAllBytes(p), Files.readAllBytes(again));
    }

    @Test
    void actualRebindingSitesCanMoveAndRemainUnchangedThroughEditAndReapply() throws Exception {
        Fixture f = fixture();
        for (var e : events(f.straight, 0)) {
            var sprite = (CEventSprite) e; sprite.setSpmFileSequence(733); sprite.setActionGroupNumber(sprite.getActionGroupNumber() + 1000);
        }
        var hit = event(f.straight, 41, CEventHit.class, 17, 30);
        var hitRef = (CEventWazaSelect) hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 16).findFirst().orElseThrow().getData();
        hitRef.setWazFileNo(310); hitRef.setWazSequenceNo(2200);
        var effect = event(f.straight, 48, CEventEffect.class, 17, 30);
        var effectRef = (CEventWazaSelect) effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3).findFirst().orElseThrow().getData();
        effectRef.setWazFileNo(311); effectRef.setWazSequenceNo(2300);
        var hitSe = (CEventSe) hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 28).findFirst().orElseThrow().getData();
        for (var bytes : hitSe.getByteDataList()) rebaseAudio(bytes, true);
        for (var e : events(f.straight, 52)) for (var bytes : ((CEventSe) e).getByteDataList()) rebaseAudio(bytes, true);
        for (var bytes : event(f.straight, 53, CEventVoice.class, 12, 12).getByteDataList()) rebaseAudio(bytes, false);
        JsonNode resources = referenceSnapshot(f.straight);
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertEquals(resources, referenceSnapshot(f.straight), "positive final indices must be kept; no source0/4 or0/26 assumption");
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertEquals(resources, referenceSnapshot(f.straight));
    }

    private static void rebaseAudio(byte[] bytes, boolean item) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0, b.getInt(0) + 400);
        if (item) b.putInt(4, b.getInt(4) + 500);
    }

    private static JsonNode referenceSnapshot(Waz.Skill s) {
        List<Object> refs = new ArrayList<>();
        for (var e : events(s, 0)) { var v = (CEventSprite) e; refs.add(List.of(v.getSpmFileSequence(), v.getActionGroupNumber(), v.getActionNumber())); }
        var hit = (CEventHit) events(s, 41).get(0);
        for (var u : hit.getCeventHitUnitList()) if (u.getData() instanceof CEventWazaSelect || u.getData() instanceof CEventSe) refs.add(tree(u.getData()));
        var effect = (CEventEffect) events(s, 48).get(0);
        for (var u : effect.getCeventEffectUnitList()) if (u.getUnitSlotNum() == 3) refs.add(tree(u.getData()));
        for (var e : events(s, 52)) refs.add(((CEventSe) e).getByteDataList());
        refs.add(((CEventVoice) events(s, 53).get(0)).getByteDataList());
        return tree(refs);
    }

    @Test
    void partialTargetArmorOrPowerIsRejectedWithoutChangingTheWorkingGraph() throws Exception {
        for (String broken : List.of("power", "armor", "cost")) {
            Fixture f = fixture(); NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
            if (broken.equals("power")) ((CEventTerm) event(f.straight, 41, CEventHit.class, 8, 21).getCeventHitUnitList().get(0).getData()).getBsdxInfoCollectionList().get(0).getParamList().set(0, 30);
            if (broken.equals("armor")) event(f.straight, 36, CEventVal.class, 8, 8).setInt4(4);
            if (broken.equals("cost")) f.weapon.setHeatMaxConsumption(15);
            JsonNode mek = tree(f.mek), waz = tree(f.waz);
            assertThrows(IllegalStateException.class, () -> NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context), broken);
            assertTrue(mek.equals(tree(f.mek)) && waz.equals(tree(f.waz)), broken + " must not publish partial updates");
        }
    }

    @Test
    void lateVariantFailureDoesNotPublishPreparedStraightOrHeat() throws Exception {
        Fixture f = fixture(); skill(f.waz, "STRAIGHT08").getSkillSuffixList().get(0).setInt1(99);
        JsonNode straight = tree(f.straight), weapon = tree(f.weapon);
        assertThrows(IllegalStateException.class, () -> NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context));
        assertTrue(straight.equals(tree(f.straight)) && weapon.equals(tree(f.weapon)), "original change publishes only after variant validation");
    }

    @TestFactory
    Stream<DynamicTest> changedNativePayloadCannotBeAcceptedAsOriginalOrInstalledTarget() {
        return Stream.of(false, true).flatMap(installed -> Stream.of("amount", "interval", "correction", "reaction", "inertia", "voiceGain")
                .map(broken -> DynamicTest.dynamicTest((installed ? "target/" : "original/") + broken,
                        () -> assertRejectedNativePayload(installed, broken))));
    }

    private void assertRejectedNativePayload(boolean installed, String broken) throws Exception {
        Fixture f = fixture();
        if (installed) NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        int start = installed ? 8 : 17, end = installed ? 21 : 30;
        if (broken.equals("amount") || broken.equals("interval")) {
            var effect = event(f.straight, 48, CEventEffect.class, start, end);
            int slot = broken.equals("amount") ? 4 : 6;
            var value = (CEventValRandom) effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == slot).findFirst().orElseThrow().getData();
            if (slot == 4) value.setInt5(2); else value.setInt2(1);
        } else if (broken.equals("correction")) event(f.straight, 41, CEventHit.class, start, end).setChargeDamageRate(101);
        else if (broken.equals("reaction")) {
            var hit = event(f.straight, 41, CEventHit.class, start, end);
            var reaction = (CEventNokezori) hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 17).findFirst().orElseThrow().getData();
            reaction.setInt1(reaction.getInt1() + 1);
        } else if (broken.equals("inertia")) event(f.straight, 33, CEventSlipHosei.class, 0, 0).setLong2(7.0);
        else event(f.straight, 53, CEventVoice.class, installed ? 6 : 12, installed ? 6 : 12).getByteDataList().get(0)[8] = 99;
        JsonNode mek = tree(f.mek), waz = tree(f.waz);
        assertThrows(IllegalStateException.class, () -> NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context), broken);
        assertTrue(mek.equals(tree(f.mek)) && waz.equals(tree(f.waz)), "invalid native payload publishes no new equipment or original edits");
    }

    private static Fixture fixture() throws Exception {
        BheBinService service = new BheBinService();
        var rm = (com.giga.nexas.dto.bhe.mek.Mek) service.parse("src/main/resources/game/bhe/mek/naoto/naoto.mek", CS).getData();
        var rw = (com.giga.nexas.dto.bhe.waz.Waz) service.parse("src/main/resources/game/bhe/waz/naoto/naoto.waz", CS).getData();
        Mek mek = new BheToBsdxMekConverter().convert(rm); Waz waz = new BheToBsdxWazConverter().convert(rw);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "NaotoStraightReworkTest");
        Collections.swap(waz.getSkillList(), 12, 13);
        for (var weapon : mek.getMekWeaponInfoMap().values()) {
            if (weapon.getWazSequence() == 12) weapon.setWazSequence(13); else if (weapon.getWazSequence() == 13) weapon.setWazSequence(12);
        }
        for (var s : waz.getSkillList()) for (var phase : s.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection())
            for (var e : unit.getSkillInfoObjectList()) if (e instanceof CEventChange change)
                for (var target : change.getBsdxInfoCollectionList2())
                    if (List.of(1).equals(target.getTypeList()) && target.getParamList().size() == 2 && target.getParamList().get(0) == 15) {
                        int index = target.getParamList().get(1);
                        target.setParamList(new ArrayList<>(List.of(233, index == 12 ? 13 : index == 13 ? 12 : index)));
                    }
        mek.getMekBasicInfo().setWazFileSequence(233);
        FollowupMekaContext c = new FollowupMekaContext(); c.setReboundMek(mek); c.setReboundWaz(waz);
        return new Fixture(mek, waz, c, skill(waz, "STRAIGHT04"), mek.getMekWeaponInfoMap().get(1), rm, rw, tree(rm), tree(rw));
    }
    private static JsonNode tree(Object value) { return JSON.valueToTree(value); }
    private static Waz.Skill skill(Waz waz, String en) { return waz.getSkillList().stream().filter(s -> en.equals(s.getSkillNameEnglish())).findFirst().orElseThrow(); }
    private static List<SkillInfoObject> events(Waz.Skill s, int slot) { return s.getPhasesInfo().get(0).getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream()).toList(); }
    private static List<String> windows(Waz.Skill s, int slot) { return events(s, slot).stream().map(e -> e.getStartFrame() + ".." + e.getEndFrame()).toList(); }
    private static <T extends SkillInfoObject> T event(Waz.Skill s, int slot, Class<T> type, int start, int end) { var found = events(s, slot).stream().filter(type::isInstance).map(type::cast).filter(e -> e.getStartFrame() == start && e.getEndFrame() == end).toList(); assertEquals(1, found.size(), "slot" + slot + " " + start + ".." + end); return found.get(0); }
    private static List<Integer> four(CEventVal v) { return List.of(v.getInt1(), v.getInt2(), v.getInt3(), v.getInt4()); }
    private static List<Integer> six(CEventValRandom v) { return List.of(v.getInt1(), v.getInt2(), v.getInt3(), v.getInt4(), v.getInt5(), v.getInt6()); }
    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, Waz.Skill straight, Mek.MekWeaponInfo weapon,
                           Object rawMek, Object rawWaz, JsonNode rawMekBefore, JsonNode rawWazBefore) { }
}
