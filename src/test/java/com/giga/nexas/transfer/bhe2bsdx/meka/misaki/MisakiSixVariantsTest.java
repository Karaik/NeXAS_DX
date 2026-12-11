package com.giga.nexas.transfer.bhe2bsdx.meka.misaki;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real source integration contracts only; emitted timelines are not gameplay validation. */
class MisakiSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j";
    @TempDir Path output;

    @Test
    void sixEquipableEntriesKeepEveryOriginalAndIndependentMaterial() throws Exception {
        Fixture f = fixture();
        MisakiCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSix(f.mek(), f.waz(), f.weaponCount());
        assertOriginals(f);
        assertSources(f);
    }

    @Test
    void generateParseAndReapplyKeepAllSixAndThePublicRepair() throws Exception {
        Fixture f = fixture(); MisakiCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        MisakiCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        BsdxBinService service = new BsdxBinService();
        Path m = output.resolve("misaki.mek"), w = output.resolve("misaki.waz");
        service.generate(m.toString(), f.mek(), CS); service.generate(w.toString(), f.waz(), CS);
        Mek parsedMek = (Mek) service.parse(m.toString(), CS).getData();
        Waz parsedWaz = (Waz) service.parse(w.toString(), CS).getData();
        assertSix(parsedMek, parsedWaz, f.weaponCount());
        Path m2 = output.resolve("misaki-again.mek"), w2 = output.resolve("misaki-again.waz");
        service.generate(m2.toString(), parsedMek, CS); service.generate(w2.toString(), parsedWaz, CS);
        assertArrayEquals(Files.readAllBytes(m), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w), Files.readAllBytes(w2));
        assertSources(f);
    }

    @Test
    void bothHandWeaponsStrikeWithThePrivateChopAndSwordReachesItsGroundStrike() throws Exception {
        Fixture f = fixture();
        MisakiCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        var group = f.mek.getMekBasicInfo().getWazFileSequence();
        var skills = f.waz.getSkillList();
        var chop = skills.stream().filter(s -> "DX_MISAKI_QUICK_CHOP".equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
        assertTrue(events(chop, 1, 41, CEventHit.class).get(0).getStartFrame() <= 8);
        for (int offset : List.of(0, 2)) {
            var parent = skills.get(f.mek.getMekWeaponInfoMap().get(f.weaponCount + offset).getWazSequence());
            var entry = events(parent, 0, 71, CEventChange.class).get(0);
            assertEquals(List.of(0), entry.getBsdxInfoCollectionList1().get(0).getTypeList());
            assertTrue(entry.getStartFrame() <= 4);
            var shot = events(parent, 1, 48, CEventEffect.class).get(0);
            assertEquals(group, select(shot).getWazFileNo());
            assertEquals(skills.indexOf(chop), select(shot).getWazSequenceNo());
            assertEquals(0, ((CEventValRandom)effectData(shot, 10)).getInt5());
        }
        var sword = skills.get(f.mek.getMekWeaponInfoMap().get(f.weaponCount + 4).getWazSequence());
        var attack = events(sword, 0, 71, CEventChange.class).get(0);
        assertEquals(List.of(0), attack.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(3), attack.getBsdxInfoCollectionList2().get(0).getParamList());
        assertTrue(attack.getStartFrame() <= 3);
        assertTrue(events(sword, 3, 48, CEventEffect.class).get(0).getStartFrame() <= 5);
        var ore = skills.get(f.mek.getMekWeaponInfoMap().get(f.weaponCount + 1).getWazSequence());
        var spear = skills.get(f.mek.getMekWeaponInfoMap().get(f.weaponCount + 3).getWazSequence());
        var spearRef = select(events(spear, 1, 48, CEventEffect.class).get(0));
        assertEquals(group, spearRef.getWazFileNo());
        var spearBody = skills.get(spearRef.getWazSequenceNo());
        var spearHit = events(spearBody, 5, 41, CEventHit.class).get(0);
        var ground = (CEventNokezori)spearHit.getCeventHitUnitList().stream()
                .filter(u -> u.getUnitSlotNum() == 17).findFirst().orElseThrow().getData();
        assertTrue(ground.getInt3() >= 16);
        var airborneEmitter = spearHit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 19)
                .map(u -> (CEventNokezori)u.getData()).findFirst().orElseThrow();
        assertEquals(ground.getInt3(), airborneEmitter.getInt3());
        assertTrue(airborneEmitter.getInt2() > 0);
        assertTrue(ground.getInt2() > 0);
        var chopHit = events(chop, 1, 41, CEventHit.class).get(0);
        assertEquals(chopHit.getInt3(), spearHit.getInt3());
        assertEquals(chopHit.getInt2(), spearHit.getInt2());
        for (var parent : List.of(ore, spear)) {
            assertTrue(events(parent, 0, 71, CEventChange.class).get(0).getStartFrame() <= 4);
        }
        var floor = skills.get(f.mek.getMekWeaponInfoMap().get(f.weaponCount + 5).getWazSequence());
        var marks = events(floor, 0, 48, CEventEffect.class);
        assertEquals(2, marks.size());
        assertTrue(marks.get(0).getStartFrame() <= 5);
    }

    private static void assertSix(Mek mek, Waz waz, int originalWeapons) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertEquals(6, count - originalWeapons);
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
            assertTrue(weapon.getHeatMaxConsumption() <= 3, weapon.getWeaponName());
            assertFalse(skill.getPhasesInfo().stream().flatMap(phase -> phase.getSkillUnitCollection().stream())
                    .filter(unit -> unit.getUnitQuantity() == 40)
                    .flatMap(unit -> unit.getSkillInfoObjectList().stream()).map(CEventVal.class::cast)
                    .anyMatch(heat -> heat.getInt2() > 0 || heat.getInt4() > 0));
            assertFalse(weapon.getWeaponDescription().isBlank());
            cp932(weapon.getWeaponName()); cp932(weapon.getWeaponDescription());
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
        assertEquals(tree(views), tree(block.getEntries()));
    }

    private static Fixture fixture() throws Exception {
        Path mp = Path.of("src/main/resources/game/bhe/mek/misaki/misaki.mek"), wp = Path.of("src/main/resources/game/bhe/waz/misaki/misaki.waz"), cp = Path.of("src/main/resources/game/bhe/waz/tama05.waz");
        Map<Path, byte[]> files = new LinkedHashMap<>(); for (Path p : List.of(mp, wp, cp)) files.put(p, Files.readAllBytes(p));
        BheBinService service = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mp.toString(), CS).getData();
        var rawWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wp.toString(), CS).getData();
        var rawCommon = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(cp.toString(), CS).getData();
        List<Object> raw = List.of(rawMek, rawWaz, rawCommon); List<JsonNode> rawTrees = raw.stream().map(MisakiSixVariantsTest::tree).toList();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek); Waz waz = new BheToBsdxWazConverter().convert(rawWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "MisakiSixVariantsTest"); mek.getMekBasicInfo().setWazFileSequence(233);
        for (var s : waz.getSkillList()) if (s != null) for (int p = 0; p < s.getPhasesInfo().size(); p++) for (var e : events(s, p, 48, CEventEffect.class)) {
            CEventWazaSelect target = select(e); if (Integer.valueOf(5).equals(target.getWazFileNo())) { target.setWazFileNo(9); target.setWazSequenceNo(32 + target.getWazSequenceNo()); }
        }
        Waz common = new BheToBsdxWazConverter().convert(rawCommon);
        new BheInfoCollectionObjectGraphRewriter().rewrite(common, "Misaki prepared common projectiles");
        TsukuyomiRawSourceBundle rawBundle = new TsukuyomiRawSourceBundle(); rawBundle.getCommonProjectileWazByFileName().put("tama05.waz", rawCommon);
        TsukuyomiPackageBundle bundle = new TsukuyomiPackageBundle(); bundle.getWazByFileName().put("tama05.waz", common);
        BheCommonProjectileAppendPlan plan = new BheCommonProjectileAppendPlan();
        plan.getSourceWazIndexToTargetIndex().put(5, 9); plan.getSourceWazIndexToTargetSkillBase().put(5, 32);
        plan.getSourceWazIndexToTargetSkillCount().put(5, common.getSkillList().size()); plan.getSourceWazIndexToTargetFileName().put(5, "tama05.waz");
        TsukuyomiConvertedBundle converted = new TsukuyomiConvertedBundle(); converted.setRawSourceBundle(rawBundle); converted.setCommonProjectileResourceBundle(bundle); converted.setCommonProjectileAppendPlan(plan);
        Waz host = new Waz(); for (int i = 0; i < 32; i++) host.getSkillList().add(new Waz.Skill()); host.getSkillList().addAll(common.getSkillList());
        TsukuyomiBsdxBaselineBundle baseline = new TsukuyomiBsdxBaselineBundle(); baseline.getWazByFileName().put("tama05.waz", host);
        FollowupMekaContext context = new FollowupMekaContext(); context.setConvertedBundle(converted); context.setBaseline(baseline);
        // Existing both-null public-only callers must still repair and return normally.
        MisakiCustomizer.INSTANCE.customizeBeforeWrite(context);
        context.setReboundMek(mek); context.setReboundWaz(waz);
        return new Fixture(mek, waz, host, context, mek.getMekWeaponInfoMap().size(), waz.getSkillList().size(), tree(mek.getMekWeaponInfoMap()), tree(waz.getSkillList()), tree(mek.getMekMaterialBlock().getTrailingEntries()), raw, rawTrees, files);
    }

    private static void assertOriginals(Fixture f) {
        for (int i = 0; i < f.weaponCount; i++) assertEquals(f.weapons.get("" + i), tree(f.mek.getMekWeaponInfoMap().get(i)));
        assertEquals(f.skills, tree(f.waz.getSkillList().subList(0, f.skillCount)));
        assertEquals(f.materials, tree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, f.weaponCount)));
    }

    private static void assertSources(Fixture f) throws Exception { for (int i = 0; i < f.raw.size(); i++) assertEquals(f.rawTrees.get(i), tree(f.raw.get(i))); for (var e : f.files.entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }

    private static void cp932(String value) throws Exception { Charset cs = Charset.forName(CS); assertEquals(value, cs.decode(cs.newEncoder().encode(CharBuffer.wrap(value))).toString()); }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill s, int p, int slot, Class<T> type) { return s.getPhasesInfo().get(p).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream()).filter(type::isInstance).map(type::cast).toList(); }

    private static JsonNode tree(Object value) { JsonNode n = JSON.valueToTree(value); clean(n); return n; }

    private static void clean(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset", "length", "slotNum", "unitDescription", "description")); n.forEach(MisakiSixVariantsTest::clean); }

    private record Fixture(Mek mek, Waz waz, Waz host, FollowupMekaContext context, int weaponCount, int skillCount, JsonNode weapons, JsonNode skills, JsonNode materials, List<Object> raw, List<JsonNode> rawTrees, Map<Path, byte[]> files) { }

    private static CEventWazaSelect select(CEventEffect e) { return assertInstanceOf(CEventWazaSelect.class, effectData(e, 3)); }

    private static SkillInfoObject effectData(CEventEffect effect, int slot) { var found = effect.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum()) && u.getBuffer() != 0).toList(); assertEquals(1, found.size()); return found.get(0).getData(); }
}
