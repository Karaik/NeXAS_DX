package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle;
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
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real source integration contracts only; three equipment STARTs and actual hits need runtime evidence. */
class NaotoSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j", FOLLOWUP = "DX_CLAW_DEPLOY_RISE_FOLLOWUP";
    @TempDir Path output;

    @Test
    void sixEquipmentEntriesAndOnePrivateFollowupPreserveOtherOriginals() throws Exception {
        Fixture f = fixture();
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSix(f.mek(), f.waz(), f.weaponCount());
        assertOriginals(f);
        assertSources(f);
        Waz.Skill helper = skill(f.waz(), FOLLOWUP);
        assertTrue(f.mek().getMekWeaponInfoMap().values().stream()
                .noneMatch(w -> Integer.valueOf(f.waz().getSkillList().indexOf(helper)).equals(w.getWazSequence())));
    }

    @Test
    void burstKeepsTheRecoveryRouteWhenTheDonorLoopTimingChanges() throws Exception {
        Fixture f = fixture();
        Waz.Skill donor = skill(f.waz(), "GATRING4");
        var routes = events(donor, 1, 71, CEventChange.class);
        for (var route : routes) {
            route.setStartFrame(route.getStartFrame() + 2);
            route.setEndFrame(route.getEndFrame() + 2);
        }
        JsonNode donorBefore = tree(donor);
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        var burstRoutes = events(skill(f.waz(), "DX_MACHINEGUN_THREE_BURST"), 1, 71, CEventChange.class);
        assertEquals(1, burstRoutes.size());
        assertEquals(tree(routes.get(1).getBsdxInfoCollectionList2()), tree(burstRoutes.get(0).getBsdxInfoCollectionList2()));
        assertEquals(donorBefore, tree(donor));
    }

    @Test
    void allSixAndPrivateRiseSurviveReapplyCp932AndRealGenerateParse() throws Exception {
        Fixture f = fixture(); NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        BsdxBinService service = new BsdxBinService();
        Path m = output.resolve("naoto.mek"), w = output.resolve("naoto.waz");
        service.generate(m.toString(), f.mek(), CS); service.generate(w.toString(), f.waz(), CS);
        Mek parsedMek = (Mek) service.parse(m.toString(), CS).getData();
        Waz parsedWaz = (Waz) service.parse(w.toString(), CS).getData();
        assertSix(parsedMek, parsedWaz, f.weaponCount());
        Path m2 = output.resolve("naoto-again.mek"), w2 = output.resolve("naoto-again.waz");
        service.generate(m2.toString(), parsedMek, CS); service.generate(w2.toString(), parsedWaz, CS);
        assertArrayEquals(Files.readAllBytes(m), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w), Files.readAllBytes(w2));
        assertSources(f);
    }

    @Test
    void clawsReachAnActiveHitQuicklyAndGunsFireBeforeTheyCanBeCancelled() throws Exception {
        Fixture f = fixture();
        NaotoCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        var jab = skill(f.waz, "DX_HIT_CONFIRM_ONE_TWO");
        var hook = skill(f.waz, "DX_HOOK_RETURN");
        var rise = skill(f.waz, FOLLOWUP);
        var down = skill(f.waz, "DX_DOWN_NAIL_RETRACT");
        for (var melee : List.of(jab, hook, rise, down)) {
            assertTrue(events(melee, 0, 41, CEventHit.class).get(0).getStartFrame() <= 7, melee.getSkillNameJapanese());
            assertTrue(events(melee, 0, 47, CEventVal.class).stream()
                    .anyMatch(gate -> gate.getStartFrame() <= 13 && gate.getInt4() == 1));
        }
        var deploy = skill(f.waz, "DX_CLAW_DEPLOY_RISE");
        for (int p : List.of(0, 1)) {
            var entry = events(deploy, p, 71, CEventChange.class);
            assertEquals(1, entry.size());
            assertEquals(List.of(0), entry.get(0).getBsdxInfoCollectionList1().get(0).getTypeList());
            assertEquals(List.of(233, f.waz.getSkillList().indexOf(rise)), entry.get(0).getBsdxInfoCollectionList2().get(0).getParamList());
            assertTrue(entry.get(0).getStartFrame() <= 3);
        }
        for (String id : List.of("DX_MACHINEGUN_THREE_BURST", "DX_EXPLOSIVE_STAGGER")) {
            var gun = skill(f.waz, id);
            assertTrue(events(gun, 0, 71, CEventChange.class).get(0).getStartFrame() <= 5);
            var rounds = events(gun, 1, 48, CEventEffect.class);
            assertEquals(0, rounds.get(0).getStartFrame());
            var ref = rounds.get(0).getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                    .map(u -> (CEventWazaSelect)u.getData()).findFirst().orElseThrow();
            assertEquals(f.mek.getMekBasicInfo().getWazFileSequence(), ref.getWazFileNo());
            var bullet = f.waz.getSkillList().get(ref.getWazSequenceNo());
            var impact = events(bullet, 0, 41, CEventHit.class).get(0);
            var ground = impact.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 17)
                    .map(u -> (CEventNokezori)u.getData()).findFirst().orElseThrow();
            assertTrue(ground.getInt3() >= 16);
            var airborneEmitter = impact.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 19)
                    .map(u -> (CEventNokezori)u.getData()).findFirst().orElseThrow();
            assertEquals(ground.getInt3(), airborneEmitter.getInt3());
            assertTrue(airborneEmitter.getInt2() > 0);
            var hookHit = events(hook, 0, 41, CEventHit.class).get(0);
            assertEquals(hookHit.getInt3(), impact.getInt3());
            assertEquals(hookHit.getInt2(), impact.getInt2());
            assertEquals(0, impact.getInt13().intValue());
            assertEquals(0, impact.getInt16().intValue());
            assertTrue(events(gun, 1, 47, CEventVal.class).get(0).getStartFrame() >= rounds.get(rounds.size() - 1).getStartFrame());
            assertTrue(events(gun, 2, 71, CEventChange.class).get(0).getStartFrame() <= 8);
        }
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
        Path mp = Path.of("src/main/resources/game/bhe/mek/naoto/naoto.mek"), wp = Path.of("src/main/resources/game/bhe/waz/naoto/naoto.waz");
        Map<Path, byte[]> files = new LinkedHashMap<>(); for (Path p : List.of(mp, wp)) files.put(p, Files.readAllBytes(p));
        BheBinService service = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mp.toString(), CS).getData(); var rawWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wp.toString(), CS).getData();
        List<Object> raw = List.of(rawMek, rawWaz); List<JsonNode> rawTrees = raw.stream().map(NaotoSixVariantsTest::tree).toList();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek); Waz waz = new BheToBsdxWazConverter().convert(rawWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "NaotoSixVariantsTest");
        // Move the existing Straight, Rise and storage; every new route must use real identities.
        Collections.swap(waz.getSkillList(), 12, 13); Collections.swap(waz.getSkillList(), 18, 19);
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(moved(weapon.getWazSequence()));
        for (var s : waz.getSkillList()) if (s != null) for (int p = 0; p < s.getPhasesInfo().size(); p++) for (var c : events(s, p, 71, CEventChange.class)) for (var target : c.getBsdxInfoCollectionList2())
            if (List.of(1).equals(target.getTypeList()) && target.getParamList().size() == 2 && Integer.valueOf(15).equals(target.getParamList().get(0))) target.setParamList(new ArrayList<>(List.of(233, moved(target.getParamList().get(1)))));
        mek.getMekBasicInfo().setWazFileSequence(233);
        FollowupMekaContext context = new FollowupMekaContext(); context.setReboundMek(mek); context.setReboundWaz(waz);
        attachAmmunition(context);
        return new Fixture(mek, waz, context, mek.getMekWeaponInfoMap().size(), waz.getSkillList().size(), tree(mek.getMekWeaponInfoMap()), tree(waz.getSkillList()), tree(mek.getMekMaterialBlock().getTrailingEntries()), raw, rawTrees, files);
    }

    static void attachAmmunition(FollowupMekaContext context) throws Exception {
        var path = "src/main/resources/game/bhe/waz/tama01.waz";
        var raw = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse(path, CS).getData();
        var rounds = new BheToBsdxWazConverter().convert(raw);
        new BheInfoCollectionObjectGraphRewriter().rewrite(rounds, "Naoto common ammunition");
        var baseline = new TsukuyomiBsdxBaselineBundle();
        baseline.getWazByFileName().put("tama01.waz", rounds);
        var plan = new BheCommonProjectileAppendPlan();
        plan.getSourceWazIndexToTargetIndex().put(1, 1);
        plan.getSourceWazIndexToTargetFileName().put(1, "tama01.waz");
        var converted = new TsukuyomiConvertedBundle();
        converted.setCommonProjectileAppendPlan(plan);
        context.setBaseline(baseline);
        context.setConvertedBundle(converted);
    }

    private static void assertOriginals(Fixture f) {
        int straight = f.waz().getSkillList().indexOf(skill(f.waz(), "STRAIGHT04"));
        for (int i = 0; i < f.weaponCount(); i++) {
            var weapon = f.mek().getMekWeaponInfoMap().get(i);
            if (weapon.getWazSequence() != straight) assertEquals(f.weapons().get("" + i), tree(weapon));
        }
        for (int i = 0; i < f.skillCount(); i++) if (i != straight)
            assertEquals(f.skills().get(i), tree(f.waz().getSkillList().get(i)));
        assertEquals(f.materials(), tree(f.mek().getMekMaterialBlock().getTrailingEntries().subList(0, f.weaponCount())));
    }

    private static void assertSources(Fixture f) throws Exception { for (int i = 0; i < f.raw.size(); i++) assertEquals(f.rawTrees.get(i), tree(f.raw.get(i))); for (var e : f.files.entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }

    private static void cp932(String value) throws Exception { Charset cs = Charset.forName(CS); assertEquals(value, cs.decode(cs.newEncoder().encode(CharBuffer.wrap(value))).toString()); }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill s, int p, int slot, Class<T> type) { return s.getPhasesInfo().get(p).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream()).filter(type::isInstance).map(type::cast).toList(); }

    private static JsonNode tree(Object value) { JsonNode n = JSON.valueToTree(value); clean(n); return n; }

    private static void clean(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset", "length", "slotNum", "unitDescription", "description")); n.forEach(NaotoSixVariantsTest::clean); }

    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, int weaponCount, int skillCount, JsonNode weapons, JsonNode skills, JsonNode materials, List<Object> raw, List<JsonNode> rawTrees, Map<Path, byte[]> files) { }

    private static int moved(int index) { return switch (index) { case 12 -> 13; case 13 -> 12; case 18 -> 19; case 19 -> 18; default -> index; }; }

    private static Waz.Skill skill(Waz waz, String en) { var found = waz.getSkillList().stream().filter(Objects::nonNull).filter(s -> en.equals(s.getSkillNameEnglish())).toList(); assertEquals(1, found.size(), "one WAZ identity: " + en); return found.get(0); }

}
