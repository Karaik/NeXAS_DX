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
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real source fixtures: append isolation, reference binding, idempotence and binary round-trip. */
class NagiSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j", ROLE = "nagi";
    @TempDir Path output;

    @Test
    void sixOrdinaryEquipmentRowsHaveUniqueFinalWazIdentitiesAndPreserveEveryOriginal() throws Exception {
        Fixture f = fixture();
        customize(f);
        assertSix(f.mek, f.waz, f.weaponCount);
        assertOriginals(f);
        assertSources(f);
    }

    @Test
    void materialIsIndependentIdempotentAndGeneratedCp932BinaryRegeneratesExactly() throws Exception {
        Fixture f = fixture(); customize(f);
        JsonNode onceMek = tree(f.mek), onceWaz = tree(f.waz);
        customize(f);
        assertEquals(onceMek, tree(f.mek)); assertEquals(onceWaz, tree(f.waz));
        var service = new BsdxBinService();
        Path m1 = output.resolve("first.mek"), w1 = output.resolve("first.waz");
        Path m2 = output.resolve("second.mek"), w2 = output.resolve("second.waz");
        service.generate(m1.toString(), f.mek, CS); service.generate(w1.toString(), f.waz, CS);
        Mek mek = (Mek) service.parse(m1.toString(), CS).getData();
        Waz waz = (Waz) service.parse(w1.toString(), CS).getData();
        assertSix(mek, waz, f.weaponCount);
        service.generate(m2.toString(), mek, CS); service.generate(w2.toString(), waz, CS);
        assertArrayEquals(Files.readAllBytes(m1), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w1), Files.readAllBytes(w2));
        for (int target = f.weaponCount; target < f.mek.getMekWeaponInfoMap().size(); target++) {
            var copy = material(f.mek, target);
            for (int donor = 0; donor < f.weaponCount; donor++) {
                var original = material(f.mek, donor);
                independent(copy.getSpriteGroups(), original.getSpriteGroups());
                independent(copy.getSeGroups(), original.getSeGroups());
                independent(copy.getVoiceGroups(), original.getVoiceGroups());
            }
        }
        assertOriginals(f);
        assertSources(f);
    }

    @Test
    void privateTransferCallerUsesIndependentHelperWithoutChangingSharedSource() throws Exception {
        Fixture f = fixture();
        Waz host = f.context.getBaseline().getWazByFileName().get("tama05.waz");
        JsonNode originalHost = tree(host);
        customize(f);
        Waz.Skill helper = skill(f.waz, "DX_NAGI_TRANSFER_PROJECTILE");
        Waz.Skill caller = skill(f.waz, "DX_NAGI_TRANSFER_LINK");
        int helperIndex = f.waz.getSkillList().indexOf(helper);
        assertTrue(events(caller, 0, 48, CEventEffect.class).stream()
                .anyMatch(effect -> refers(effect, f.mek.getMekBasicInfo().getWazFileSequence(), helperIndex)));
        assertTrue(f.mek.getMekWeaponInfoMap().values().stream().noneMatch(w -> w.getWazSequence() == helperIndex));
        assertNotSame(host.getSkillList(), f.waz.getSkillList());
        assertEquals(originalHost, tree(host));
        assertOriginals(f);
        assertSources(f);
    }

    @Test
    void reflectedShotPinsGroundTargetsWithoutChangingTheOriginalShield() throws Exception {
        Fixture f = fixture();
        Waz common = f.context.getBaseline().getWazByFileName().get("tama04.waz");
        Waz.Skill shared = skill(common, "HADOUHOU10");
        JsonNode oldShared = tree(shared);
        customize(f);

        var pin = skill(f.waz, "DX_NAGI_PIN_RETURN");
        var shield = skill(f.waz, "DX_NAGI_SINGLE_REFLECT");
        int group = f.mek.getMekBasicInfo().getWazFileSequence();
        assertTrue(events(shield, 1, 48, CEventEffect.class).stream().anyMatch(effect ->
                refers(effect, group, f.waz.getSkillList().indexOf(pin))));
        CEventChange fire = events(shield, 0, 71, CEventChange.class).get(0);
        assertEquals(List.of(0), fire.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertTrue(fire.getStartFrame() <= 2);
        CEventChange activate = events(pin, 0, 71, CEventChange.class).get(0);
        assertEquals(List.of(0), activate.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(2), activate.getBsdxInfoCollectionList2().get(0).getParamList());
        assertTrue(events(pin, 2, 18, CEventValRandom.class).stream().anyMatch(speed -> speed.getInt5() > 0));
        assertEquals(1, events(pin, 2, 71, CEventChange.class).size());
        var ground = groundReaction(pin);
        var originalGround = groundReaction(shared);
        assertTrue(ground.getInt3() > originalGround.getInt3());
        assertTrue(ground.getInt8() < originalGround.getInt8());
        assertEquals(originalGround.getInt4(), ground.getInt4());
        assertEquals(oldShared, tree(shared));
        assertOriginals(f);
    }

    @Test
    void thrustAndShieldBashAttackOnTheFirstPressInAirOrOnTheGround() throws Exception {
        Fixture f = fixture();
        customize(f);
        Waz.Skill bash = skill(f.waz, "DX_NAGI_BASH_CONFIRM");
        var entry = events(bash, 0, 71, CEventChange.class);
        assertEquals(1, entry.size());
        assertEquals(List.of(0), entry.get(0).getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(3), entry.get(0).getBsdxInfoCollectionList2().get(0).getParamList());
        assertTrue(events(bash, 3, 41, CEventHit.class).get(0).getStartFrame() <= 5);
        var thrust = skill(f.waz, "DX_NAGI_THREE_THRUST");
        assertTrue(events(thrust, 0, 71, CEventChange.class).get(0).getStartFrame() <= 2);
        assertEquals(3, events(thrust, 2, 48, CEventEffect.class).size());
        var transfer = skill(f.waz, "DX_NAGI_TRANSFER_LINK");
        assertTrue(events(transfer, 0, 48, CEventEffect.class).get(0).getStartFrame() <= 5);
        var launch = skill(f.waz, "DX_NAGI_CLOSE_LAUNCH");
        assertTrue(events(launch, 0, 71, CEventChange.class).stream().anyMatch(route ->
                route.getStartFrame() <= 4 && List.of(0).equals(route.getBsdxInfoCollectionList1().get(0).getTypeList())
                        && List.of(0, 0).equals(route.getBsdxInfoCollectionList2().get(0).getTypeList())));
    }

    private static CEventNokezori groundReaction(Waz.Skill projectile) {
        return events(projectile, 2, 41, CEventHit.class).get(0).getCeventHitUnitList().stream()
                .filter(u -> u.getUnitSlotNum() == 17 && u.getBuffer() != 0)
                .map(u -> (CEventNokezori)u.getData()).findFirst().orElseThrow();
    }

    private static void assertSix(Mek mek, Waz waz, int firstWeapon) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertEquals(6, count - firstWeapon);
        assertTrue(count <= 153);
        Set<Integer> targets = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int row = firstWeapon; row < count; row++) {
            var weapon = mek.getMekWeaponInfoMap().get(row);
            int target = weapon.getWazSequence();
            assertTrue(target >= 0 && target < waz.getSkillList().size());
            assertTrue(targets.add(target));
            var skill = waz.getSkillList().get(target);
            assertEquals(weapon.getWeaponName(), skill.getSkillNameJapanese());
            assertTrue(names.add(skill.getSkillNameEnglish()));
            assertEquals(0, weapon.getWeaponCategory());
            assertTrue(weapon.getHeatMaxConsumption() <= 3, weapon.getWeaponName());
            assertFalse(skill.getPhasesInfo().stream().flatMap(phase -> phase.getSkillUnitCollection().stream())
                    .filter(unit -> unit.getUnitQuantity() == 40)
                    .flatMap(unit -> unit.getSkillInfoObjectList().stream()).map(CEventVal.class::cast)
                    .anyMatch(heat -> heat.getInt2() > 0 || heat.getInt4() > 0));
            assertFalse(weapon.getWeaponDescription().isBlank());
            cp932(weapon.getWeaponName()); cp932(weapon.getWeaponDescription());
        }
        var block = mek.getMekMaterialBlock();
        assertEquals(count, block.getTrailingEntries().size());
        var combined = new ArrayList<>(block.getRegularEntries()); combined.addAll(block.getTrailingEntries());
        assertEquals(tree(combined), tree(block.getEntries()));
    }

    private static void customize(Fixture f) { NagiCustomizer.INSTANCE.customizeBeforeWrite(f.context); }

    private static Fixture fixture() throws Exception {
        Path mekPath = Path.of("src/main/resources/game/bhe/mek/" + ROLE + "/" + ROLE + ".mek");
        Path wazPath = Path.of("src/main/resources/game/bhe/waz/" + ROLE + "/" + ROLE + ".waz");
        BheBinService service = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mekPath.toString(), CS).getData();
        var rawWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wazPath.toString(), CS).getData();
        List<Object> raw = List.of(rawMek, rawWaz);
        List<JsonNode> rawTrees = raw.stream().map(v -> (JsonNode) JSON.valueToTree(v)).toList();
        Map<Path, byte[]> files = new LinkedHashMap<>();
        for (Path p : List.of(mekPath, wazPath)) files.put(p, Files.readAllBytes(p));
        for (String name : List.of("bomb.waz", "effect.waz", "laser.waz", "tama01.waz", "tama02.waz", "tama03.waz", "tama04.waz", "tama05.waz")) {
            Path p = Path.of("src/main/resources/game/bhe/waz", name); files.put(p, Files.readAllBytes(p));
        }
        Mek mek = new BheToBsdxMekConverter().convert(rawMek);
        Waz waz = new BheToBsdxWazConverter().convert(rawWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, ROLE + "SixVariantsTest");
        int sourceGroup = mek.getMekBasicInfo().getWazFileSequence();
        mek.getMekBasicInfo().setWazFileSequence(233);
        waz.getSkillList().add(0, new Waz.Skill());
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(weapon.getWazSequence() + 1);
        for (var s : waz.getSkillList()) for (int p = 0; p < s.getPhasesInfo().size(); p++)
            for (var c : events(s, p, 71, CEventChange.class)) for (var d : c.getBsdxInfoCollectionList2())
                if (Integer.valueOf(16).equals(d.getInt1()) && List.of(1).equals(d.getTypeList())
                        && d.getParamList().size() == 2 && Integer.valueOf(sourceGroup).equals(d.getParamList().get(0)))
                    d.setParamList(new ArrayList<>(List.of(233, d.getParamList().get(1) + 1)));
        FollowupMekaContext context = new FollowupMekaContext(); context.setReboundMek(mek); context.setReboundWaz(waz);
        NagiCommonFixture.attach(context);
        return new Fixture(mek, waz, context, mek.getMekWeaponInfoMap().size(), waz.getSkillList().size(),
                tree(mek.getMekWeaponInfoMap()), tree(waz.getSkillList()), tree(mek.getMekMaterialBlock().getTrailingEntries()),
                tree(mek.getMekAiInfoList()), raw, rawTrees, files);
    }

    private static void assertOriginals(Fixture f) {
        for (int i = 0; i < f.weaponCount; i++) assertEquals(f.weapons.get("" + i), tree(f.mek.getMekWeaponInfoMap().get(i)));
        assertEquals(f.skills, tree(f.waz.getSkillList().subList(0, f.skillCount)));
        assertEquals(f.materials, tree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, f.weaponCount)));
        assertEquals(f.ai, tree(f.mek.getMekAiInfoList()));
    }

    private static void assertSources(Fixture f) throws Exception {
        for (int i = 0; i < f.raw.size(); i++) assertEquals(f.rawTrees.get(i), JSON.valueToTree(f.raw.get(i)));
        for (var e : f.files.entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey()), e.getKey().toString());
    }

    private static void independent(List<int[]> copy, List<int[]> donor) {
        assertNotSame(copy, donor);
        for (int[] a : copy) for (int[] b : donor) assertNotSame(a, b);
    }

    private static Mek.MekMaterialBlock.PluginEntry material(Mek mek, int row) { return mek.getMekMaterialBlock().getTrailingEntries().get(row); }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill s, int p, int slot, Class<T> type) { return s.getPhasesInfo().get(p).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream()).filter(type::isInstance).map(type::cast).toList(); }

    private static void cp932(String value) throws Exception { Charset cs = Charset.forName(CS); assertEquals(value, cs.decode(cs.newEncoder().encode(CharBuffer.wrap(value))).toString()); }

    private static JsonNode tree(Object value) { JsonNode n = JSON.valueToTree(value); clean(n); return n; }

    private static void clean(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset", "length", "slotNum", "unitDescription", "description")); n.forEach(NagiSixVariantsTest::clean); }

    private static Waz.Skill skill(Waz waz, String english) { var a = waz.getSkillList().stream().filter(Objects::nonNull).filter(s -> english.equals(s.getSkillNameEnglish())).toList(); assertEquals(1, a.size(), "one WAZ identity " + english); return a.get(0); }

    private static boolean refers(CEventEffect e, int group, int sequence) { var a = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(3).equals(u.getUnitSlotNum()) && u.getBuffer() != 0).toList(); return a.size() == 1 && a.get(0).getData() instanceof CEventWazaSelect v && Integer.valueOf(group).equals(v.getWazFileNo()) && Integer.valueOf(sequence).equals(v.getWazSequenceNo()); }

    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, int weaponCount, int skillCount,
                           JsonNode weapons, JsonNode skills, JsonNode materials, JsonNode ai,
                           List<Object> raw, List<JsonNode> rawTrees, Map<Path, byte[]> files) { }
}
