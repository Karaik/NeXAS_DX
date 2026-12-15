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

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Source isolation, reference preservation and binary round-trip; gameplay remains a runtime check. */
class NaotoStraightReworkTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j";
    @TempDir Path output;

    @Test
    void existingFinisherIdentityIsRetainedAndOnlyApprovedOriginalChanges() throws Exception {
        Fixture f = fixture(); int oldSize = f.waz.getSkillList().size(); JsonNode before = tree(f.waz.getSkillList());
        JsonNode material = tree(f.mek.getMekMaterialBlock().getTrailingEntries());
        CEventHit originalHit = (CEventHit) events(f.straight, 41).get(0);
        int originalStart = originalHit.getStartFrame(), originalPower = directPower(originalHit);
        int originalHeat = f.weapon.getHeatMaxConsumption();
        int originalEnd = events(f.straight, 71).get(0).getStartFrame();
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        assertSame(f.straight, f.waz.getSkillList().get(13));
        CEventHit improvedHit = (CEventHit) events(f.straight, 41).get(0);
        assertTrue(improvedHit.getStartFrame() < originalStart, "first hit starts earlier than the source");
        assertTrue(directPower(improvedHit) > originalPower, "original finisher becomes stronger");
        assertTrue(f.weapon.getHeatMaxConsumption() < originalHeat, "maximum declared heat is lower");
        assertTrue(events(f.straight, 71).get(0).getStartFrame() < originalEnd, "natural recovery is shorter");
        var jab = skill(f.waz, "DX_HIT_CONFIRM_ONE_TWO");
        var jabHit = (CEventHit)events(jab, 41).get(0);
        var route = event(jab, 71, CEventChange.class, jabHit.getStartFrame(), jabHit.getEndFrame());
        var quickStraight = skill(f.waz, "DX_NAOTO_QUICK_STRAIGHT");
        assertEquals(List.of(233, f.waz.getSkillList().indexOf(quickStraight)), route.getBsdxInfoCollectionList2().get(0).getParamList());
        assertTrue(events(quickStraight, 71).get(0).getStartFrame() < events(f.straight, 71).get(0).getStartFrame());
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
        NaotoSixVariantsTest.attachAmmunition(c);
        return new Fixture(mek, waz, c, skill(waz, "STRAIGHT04"), mek.getMekWeaponInfoMap().get(1), rm, rw, tree(rm), tree(rw));
    }
    private static JsonNode tree(Object value) { return JSON.valueToTree(value); }
    private static int directPower(CEventHit hit) {
        var unit = hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 6).findFirst().orElseThrow();
        return ((CEventTerm) unit.getData()).getBsdxInfoCollectionList().get(0).getParamList().get(0);
    }
    private static Waz.Skill skill(Waz waz, String en) { return waz.getSkillList().stream().filter(s -> en.equals(s.getSkillNameEnglish())).findFirst().orElseThrow(); }
    private static List<SkillInfoObject> events(Waz.Skill s, int slot) { return s.getPhasesInfo().get(0).getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream()).toList(); }
    private static <T extends SkillInfoObject> T event(Waz.Skill s, int slot, Class<T> type, int start, int end) { var found = events(s, slot).stream().filter(type::isInstance).map(type::cast).filter(e -> e.getStartFrame() == start && e.getEndFrame() == end).toList(); assertEquals(1, found.size(), "slot" + slot + " " + start + ".." + end); return found.get(0); }
    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, Waz.Skill straight, Mek.MekWeaponInfo weapon,
                           Object rawMek, Object rawWaz, JsonNode rawMekBefore, JsonNode rawWazBefore) { }
}
