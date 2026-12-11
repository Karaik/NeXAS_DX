package com.giga.nexas.transfer.bhe2bsdx.meka.katou;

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

/** Real source integration contracts only; a legal event graph does not prove an in-game combo. */
class KatouSixVariantsTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CS = "windows-31j";
    @TempDir Path output;

    @Test
    void sixDistinctOrdinaryEntriesPreserveOriginalAttacksAndMaterialPrefixes() throws Exception {
        Fixture f = fixture();
        KatouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertSix(f.mek(), f.waz(), f.weaponCount());
        assertOriginals(f);
        assertSources(f);
    }

    @Test
    void sixEntriesAreIdempotentCp932SafeAndSurviveRealGenerateParse() throws Exception {
        Fixture f = fixture(); KatouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        JsonNode onceMek = JSON.valueToTree(f.mek()), onceWaz = JSON.valueToTree(f.waz());
        KatouCustomizer.INSTANCE.customizeBeforeWrite(f.context());
        assertEquals(onceMek, JSON.valueToTree(f.mek()));
        assertEquals(onceWaz, JSON.valueToTree(f.waz()));
        BsdxBinService service = new BsdxBinService();
        Path m = output.resolve("katou.mek"), w = output.resolve("katou.waz");
        service.generate(m.toString(), f.mek(), CS); service.generate(w.toString(), f.waz(), CS);
        Mek parsedMek = (Mek) service.parse(m.toString(), CS).getData();
        Waz parsedWaz = (Waz) service.parse(w.toString(), CS).getData();
        assertSix(parsedMek, parsedWaz, f.weaponCount());
        Path m2 = output.resolve("katou-again.mek"), w2 = output.resolve("katou-again.waz");
        service.generate(m2.toString(), parsedMek, CS); service.generate(w2.toString(), parsedWaz, CS);
        assertArrayEquals(Files.readAllBytes(m), Files.readAllBytes(m2));
        assertArrayEquals(Files.readAllBytes(w), Files.readAllBytes(w2));
        assertSources(f);
    }

    @Test
    void equippedActionsAttackFromTheirEntryAndAllowAnOrdinaryFollowupOnMiss() throws Exception {
        Fixture f = fixture();
        KatouCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        for (int row = f.weaponCount; row < f.mek.getMekWeaponInfoMap().size(); row++) {
            var weapon = f.mek.getMekWeaponInfoMap().get(row);
            var action = f.waz.getSkillList().get(weapon.getWazSequence());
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
            if (hits.isEmpty()) assertEquals(0, first, weapon.getWeaponName());
            else assertTrue(events(action, 0, 18, CEventValRandom.class).stream()
                    .anyMatch(v -> v.getStartFrame() <= first && v.getInt2() > 0), weapon.getWeaponName());
        }
    }

    @Test
    void twoStageLauncherOpensWithTheReboundStraightShellAndThenFiresItsMissile() throws Exception {
        Fixture f = fixture();
        KatouCustomizer.INSTANCE.customizeBeforeWrite(f.context);
        var launcher = named(f.waz, "DX_MISSILE_TWO_BURST");
        var cannon = named(f.waz, "N_MISSILE04");
        var missile = named(f.waz, "0002");
        var shots = events(launcher, 0, 48, CEventEffect.class);
        assertEquals(2, shots.size());
        assertTrue(shots.get(0).getStartFrame() < shots.get(1).getStartFrame());
        var straight = events(cannon, 2, 48, CEventEffect.class).get(0);
        var guided = events(missile, 1, 48, CEventEffect.class).get(0);
        assertEquals(projectile(straight), projectile(shots.get(0)));
        assertEquals(projectile(guided), projectile(shots.get(1)));
    }

    private static Waz.Skill named(Waz waz, String english) {
        return waz.getSkillList().stream().filter(s -> english.equals(s.getSkillNameEnglish())).findFirst().orElseThrow();
    }

    private static List<Integer> projectile(CEventEffect effect) {
        var reference = effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect) u.getData()).findFirst().orElseThrow();
        return List.of(reference.getWazFileNo(), reference.getWazSequenceNo());
    }

    private static void assertSix(Mek mek, Waz waz, int originalWeapons) throws Exception {
        int count = mek.getMekWeaponInfoMap().size();
        assertTrue(count - originalWeapons >= 6);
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
        Path mp = Path.of("src/main/resources/game/bhe/mek/katou/katou.mek"), wp = Path.of("src/main/resources/game/bhe/waz/katou/katou.waz");
        Map<Path, byte[]> files = new LinkedHashMap<>(); for (Path p : List.of(mp, wp)) files.put(p, Files.readAllBytes(p));
        BheBinService service = new BheBinService();
        var rawMek = (com.giga.nexas.dto.bhe.mek.Mek) service.parse(mp.toString(), CS).getData(); var rawWaz = (com.giga.nexas.dto.bhe.waz.Waz) service.parse(wp.toString(), CS).getData();
        List<Object> raw = List.of(rawMek, rawWaz); List<JsonNode> rawTrees = raw.stream().map(KatouSixVariantsTest::tree).toList();
        Mek mek = new BheToBsdxMekConverter().convert(rawMek); Waz waz = new BheToBsdxWazConverter().convert(rawWaz);
        new BheInfoCollectionObjectGraphRewriter().rewrite(waz, "KatouSixVariantsTest");
        Collections.swap(waz.getSkillList(), 15, 17);
        for (var weapon : mek.getMekWeaponInfoMap().values()) weapon.setWazSequence(moved(weapon.getWazSequence()));
        for (var s : waz.getSkillList()) if (s != null) for (int p = 0; p < s.getPhasesInfo().size(); p++) for (var c : events(s, p, 71, CEventChange.class)) for (var target : c.getBsdxInfoCollectionList2())
            if (List.of(1).equals(target.getTypeList()) && target.getParamList().size() == 2 && Integer.valueOf(19).equals(target.getParamList().get(0))) target.setParamList(new ArrayList<>(List.of(233, moved(target.getParamList().get(1)))));
        mek.getMekBasicInfo().setWazFileSequence(233);
        FollowupMekaContext context = new FollowupMekaContext(); context.setReboundMek(mek); context.setReboundWaz(waz);
        return new Fixture(mek, waz, context, mek.getMekWeaponInfoMap().size(), waz.getSkillList().size(), tree(mek.getMekWeaponInfoMap()), tree(waz.getSkillList()), tree(mek.getMekMaterialBlock().getTrailingEntries()), raw, rawTrees, files);
    }

    private static void assertOriginals(Fixture f) { for (int i = 0; i < f.weaponCount; i++) assertEquals(f.weapons.get("" + i), tree(f.mek.getMekWeaponInfoMap().get(i))); assertEquals(f.skills, tree(f.waz.getSkillList().subList(0, f.skillCount))); assertEquals(f.materials, tree(f.mek.getMekMaterialBlock().getTrailingEntries().subList(0, f.weaponCount))); }

    private static void assertSources(Fixture f) throws Exception { for (int i = 0; i < f.raw.size(); i++) assertEquals(f.rawTrees.get(i), tree(f.raw.get(i))); for (var e : f.files.entrySet()) assertArrayEquals(e.getValue(), Files.readAllBytes(e.getKey())); }

    private static void cp932(String value) throws Exception { Charset cs = Charset.forName(CS); assertEquals(value, cs.decode(cs.newEncoder().encode(CharBuffer.wrap(value))).toString()); }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill s, int p, int slot, Class<T> type) { return s.getPhasesInfo().get(p).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).flatMap(u -> u.getSkillInfoObjectList().stream()).filter(type::isInstance).map(type::cast).toList(); }

    private static JsonNode tree(Object value) { JsonNode n = JSON.valueToTree(value); clean(n); return n; }

    private static void clean(JsonNode n) { if (n instanceof ObjectNode o) o.remove(List.of("offset", "length", "slotNum", "unitDescription", "description")); n.forEach(KatouSixVariantsTest::clean); }

    private record Fixture(Mek mek, Waz waz, FollowupMekaContext context, int weaponCount, int skillCount, JsonNode weapons, JsonNode skills, JsonNode materials, List<Object> raw, List<JsonNode> rawTrees, Map<Path, byte[]> files) { }

    private static int moved(int index) { return index == 15 ? 17 : index == 17 ? 15 : index; }

}
