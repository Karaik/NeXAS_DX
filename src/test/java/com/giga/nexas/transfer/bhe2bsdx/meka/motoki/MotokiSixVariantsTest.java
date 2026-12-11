package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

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
class MotokiSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j", ROLE = "motoki";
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
    void privateBeamCallerUsesIndependentHelperWithoutChangingSharedSource() throws Exception {
        Fixture f = fixture();
        Waz host = f.context.getBaseline().getWazByFileName().get("tama04.waz");
        JsonNode originalHost = tree(host);
        customize(f);
        Waz.Skill helper = skill(f.waz, "DX_MOTOKI_BEAM_PROJECTILE");
        Waz.Skill caller = skill(f.waz, "DX_MOTOKI_SHORT_BEAM");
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
    void equippedActionsAttackFromTheirEntryAndAllowAnOrdinaryFollowupOnMiss() throws Exception {
        Fixture f = fixture();
        customize(f);
        for (int row = f.weaponCount; row < f.mek.getMekWeaponInfoMap().size(); row++) {
            var weapon = f.mek.getMekWeaponInfoMap().get(row);
            var action = f.waz.getSkillList().get(weapon.getWazSequence());
            if (action.getSkillNameEnglish().equals("DX_FOCUSED_BOMB_RETURN"))
                action = skill(f.waz, "DX_FOCUSED_BOMB_EXECUTION");
            var hits = events(action, 0, 41, CEventHit.class);
            var shots = events(action, 0, 48, CEventEffect.class).stream().filter(e -> e.getInt1() == 1).toList();
            int first = java.util.stream.Stream.concat(
                    hits.stream().filter(h -> (h.getAttackTargetType() & 1) != 0), shots.stream())
                    .mapToInt(SkillInfoObject::getStartFrame).min().orElseThrow(() -> new AssertionError(weapon.getWeaponName()));
            int gate = events(action, 0, 47, CEventVal.class).stream()
                    .filter(v -> Integer.valueOf(1).equals(v.getInt4())).mapToInt(SkillInfoObject::getStartFrame)
                    .min().orElseThrow(() -> new AssertionError(weapon.getWeaponName()));
            assertTrue(first <= gate, weapon.getWeaponName());
            assertTrue(events(action, 0, 71, CEventChange.class).stream().anyMatch(c -> c.getStartFrame() > gate
                    && c.getBsdxInfoCollectionList2().stream().anyMatch(d -> List.of(0, 2).equals(d.getTypeList()))));
            if (hits.isEmpty() || !shots.isEmpty()) assertEquals(0, first, weapon.getWeaponName());
            else assertTrue(events(action, 0, 18, CEventValRandom.class).stream()
                    .anyMatch(v -> v.getStartFrame() <= first && v.getInt2() > 0), weapon.getWeaponName());
        }
    }

    @Test
    void onlyTheTripleBurstUsesThePrivateGroundReactionProjectile() throws Exception {
        var f = fixture();
        var originalCaller = skill(f.waz, "GATRING04");
        var sourceShot = events(originalCaller, 1, 48, CEventEffect.class).get(0);
        var sourceIndex = shotRef(sourceShot).getWazSequenceNo();
        var source = f.context.getBaseline().getWazByFileName().get("tama01.waz").getSkillList().get(sourceIndex);
        var originalReaction = reaction(events(source, 0, 41, CEventHit.class).get(0));
        JsonNode before = tree(originalReaction);
        customize(f);
        var burst = skill(f.waz, "DX_MOTOKI_THREE_SHOT_GUNPOD");
        var shots = events(burst, 0, 48, CEventEffect.class);
        assertEquals(3, shots.size());
        var first = shotRef(shots.get(0));
        assertEquals(f.mek.getMekBasicInfo().getWazFileSequence(), first.getWazFileNo());
        assertTrue(shots.stream().allMatch(s -> refers(s, first.getWazFileNo(), first.getWazSequenceNo())));
        var privateBody = f.waz.getSkillList().get(first.getWazSequenceNo());
        var privateHit = events(privateBody, 0, 41, CEventHit.class).get(0);
        var fixed = reaction(privateHit);
        var fromAirIntoGround = reaction(privateHit, 19);
        assertEquals(fixed.getInt3(), fromAirIntoGround.getInt3());
        assertTrue(fromAirIntoGround.getInt3() > 0);
        assertNotSame(fixed, fromAirIntoGround);
        var originalHit = events(source, 0, 41, CEventHit.class).get(0);
        assertEquals(tree(reaction(originalHit, 18)), tree(reaction(privateHit, 18)));
        var punch = skill(f.waz, "0017");
        var expected = reaction(events(punch, 1, 41, CEventHit.class).get(0));
        assertEquals(expected.getInt1(), fixed.getInt1());
        assertTrue(fixed.getInt3() > originalReaction.getInt3());
        assertTrue(fixed.getInt4() > originalReaction.getInt4());
        assertTrue(fixed.getInt8() <= expected.getInt8());
        assertEquals(originalReaction.getInt10(), fixed.getInt10());
        assertNotSame(expected, fixed);
        assertEquals(before, tree(originalReaction));
        assertTrue(refers(sourceShot, 11, sourceIndex));
        var bombing = skill(f.waz, "DX_FOCUSED_BOMB_EXECUTION");
        assertTrue(events(bombing, 0, 48, CEventEffect.class).stream().anyMatch(s -> refers(s, 11, sourceIndex)));
    }

    @Test
    void existingSixWeaponBatchAddsTheGunpodBodyAtTheEndWithoutRenumberingEquipment() throws Exception {
        var f = fixture();
        customize(f);
        var burst = skill(f.waz, "DX_MOTOKI_THREE_SHOT_GUNPOD");
        var oldPod = skill(f.waz, "GATRING04");
        var originalRef = shotRef(events(oldPod, 1, 48, CEventEffect.class).get(0));
        var sources = f.mek.getMekWeaponInfoMap().values().stream().map(Mek.MekWeaponInfo::getWazSequence).toList();
        var helper = f.waz.getSkillList().remove(f.waz.getSkillList().size() - 1);
        for (var shot : events(burst, 0, 48, CEventEffect.class)) {
            var ref = shotRef(shot);
            ref.setWazFileNo(originalRef.getWazFileNo());
            ref.setWazSequenceNo(originalRef.getWazSequenceNo());
        }
        customize(f);
        assertEquals(sources, f.mek.getMekWeaponInfoMap().values().stream().map(Mek.MekWeaponInfo::getWazSequence).toList());
        int added = f.waz.getSkillList().size() - 1;
        assertEquals(helper.getSkillNameEnglish(), f.waz.getSkillList().get(added).getSkillNameEnglish());
        assertTrue(events(skill(f.waz, "DX_MOTOKI_THREE_SHOT_GUNPOD"), 0, 48, CEventEffect.class).stream()
                .allMatch(s -> refers(s, f.mek.getMekBasicInfo().getWazFileSequence(), added)));
    }

    private static CEventWazaSelect shotRef(CEventEffect effect) {
        return effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect) u.getData()).findFirst().orElseThrow();
    }

    private static CEventNokezori reaction(CEventHit hit) {
        return reaction(hit, 17);
    }

    private static CEventNokezori reaction(CEventHit hit, int slot) {
        return hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == slot)
                .map(u -> (CEventNokezori) u.getData()).findFirst().orElseThrow();
    }

    private static void assertSix(Mek mek, Waz waz, int firstWeapon) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertTrue(count - firstWeapon >= 6);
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
            assertFalse(weapon.getWeaponDescription().isBlank());
            cp932(weapon.getWeaponName()); cp932(weapon.getWeaponDescription());
        }
        var block = mek.getMekMaterialBlock();
        assertEquals(count, block.getTrailingEntries().size());
        var combined = new ArrayList<>(block.getRegularEntries()); combined.addAll(block.getTrailingEntries());
        assertEquals(tree(combined), tree(block.getEntries()));
    }

    private static void customize(Fixture f) { MotokiCustomizer.INSTANCE.customizeBeforeWrite(f.context); }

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
        MotokiCommonFixture.attach(context);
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

    private static void clean(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset", "length", "slotNum", "unitDescription", "description")); n.forEach(MotokiSixVariantsTest::clean); }

    private static Waz.Skill skill(Waz waz, String english) { var a = waz.getSkillList().stream().filter(Objects::nonNull).filter(s -> english.equals(s.getSkillNameEnglish())).toList(); assertEquals(1, a.size(), "one WAZ identity " + english); return a.get(0); }

    private static boolean refers(CEventEffect e, int group, int sequence) { var a = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(3).equals(u.getUnitSlotNum()) && u.getBuffer() != 0).toList(); return a.size() == 1 && a.get(0).getData() instanceof CEventWazaSelect v && Integer.valueOf(group).equals(v.getWazFileNo()) && Integer.valueOf(sequence).equals(v.getWazSequenceNo()); }

    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, int weaponCount, int skillCount,
                           JsonNode weapons, JsonNode skills, JsonNode materials, JsonNode ai,
                           List<Object> raw, List<JsonNode> rawTrees, Map<Path, byte[]> files) { }
}
