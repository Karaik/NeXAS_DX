package com.giga.nexas.transfer.bfe2bsdx.weapons;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions.SouPlayerActions;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponRoster;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrueStrikesTest {
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    @TempDir Path temp;

    private static Path assets(String source) throws Exception {
        Path receipt = Path.of("target/bfe-" + source + "-builds/latest.json");
        return Path.of(new ObjectMapper().readTree(receipt.toFile()).required("assetRoot").asText());
    }

    private <T> T read(Path file, Class<T> type) throws Exception {
        return type.cast(io.parse(file.toString(), ENCODING).getData());
    }

    private static List<SkillInfoObject> events(Waz.Skill skill, int phase, int slot) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream()).toList();
    }

    @Test void kouAppendsThreeTrueLevelsAndKeepsTheScriptSlot() throws Exception {
        verify(TrueStrikes.Pilot.KOU);
    }

    @Test void souAppendsTwoActionsAfterTheCompleteFeiBank() throws Exception {
        verify(TrueStrikes.Pilot.SOU);
    }

    private void verify(TrueStrikes.Pilot pilot) throws Exception {
        boolean kou = pilot == TrueStrikes.Pilot.KOU;
        var name = kou ? "Kou" : "Sou";
        var source = kou ? Path.of("src/main/resources/game/bsdx/waz") : assets("playable");
        var mek = read(assets("eight").resolve(name + ".mek"), Mek.class);
        var waz = read(source.resolve(name + ".waz"), Waz.class);
        if (!kou) {
            SouWeaponRoster.install(mek);
            SouPlayerActions.install(mek, waz);
        }
        var originalMek = temp.resolve(name + ".mek");
        var originalWaz = temp.resolve(name + ".waz");
        io.generate(originalMek.toString(), mek, ENCODING);
        io.generate(originalWaz.toString(), waz, ENCODING);
        if (kou) assertEquals(-1L, Files.mismatch(source.resolve("Kou.waz"), originalWaz));
        var old = Files.readAllBytes(originalWaz);
        var first = waz.getSkillList().size();
        int tail = mek.getMekMaterialBlock().getTrailingEntries().size();
        assertEquals(kou ? 381 : 211, tail);
        var initial = mek.getMekWeaponInfoMap();
        var blocked = waz.getSkillList().get(kou ? 176 : 92);
        var code = blocked.getSkillNameEnglish();
        blocked.setSkillNameEnglish("UNEXPECTED");
        assertThrows(IllegalStateException.class, () -> TrueStrikes.append(pilot, mek, waz));
        assertEquals(first, waz.getSkillList().size());
        assertSame(initial, mek.getMekWeaponInfoMap());
        assertEquals(tail, mek.getMekMaterialBlock().getTrailingEntries().size());
        blocked.setSkillNameEnglish(code);
        TrueStrikes.append(pilot, mek, waz);
        assertThrows(IllegalStateException.class, () -> TrueStrikes.append(pilot, mek, waz));
        var dir = Files.createDirectory(temp.resolve("output"));
        var resultMek = dir.resolve(name + ".mek");
        var resultWaz = dir.resolve(name + ".waz");
        io.generate(resultMek.toString(), mek, ENCODING);
        io.generate(resultWaz.toString(), waz, ENCODING);
        var binary = Files.readAllBytes(resultWaz);
        assertArrayEquals(Arrays.copyOfRange(old, 4, old.length), Arrays.copyOfRange(binary, 4, old.length));
        var decoded = read(resultMek, Mek.class);
        var skills = read(resultWaz, Waz.class).getSkillList();
        assertEquals(first + 2 * pilot.levels, skills.size());
        var weapons = decoded.getMekWeaponInfoMap();
        assertEquals(pilot.first + 2, weapons.size());
        var materials = decoded.getMekMaterialBlock().getTrailingEntries();
        assertEquals(tail + 2 * pilot.levels, materials.size());
        if (kou) {
            assertEquals("SCRIPT:ガトリング", weapons.get(152).getWeaponName());
            assertEquals(2, weapons.get(152).getWeaponIdentifier() & 2);
        } else assertEquals("SP_POINT_F", weapons.get(210).getWeaponSequence());
        for (int i = 0; i < 2; i++) {
            var next = weapons.get(pilot.first + i);
            var base = weapons.get(i == 0 ? pilot.shoulder : pilot.kick);
            assertEquals(i == 0 ? "真・鉄山靠" : "真・カイザーキック", next.getWeaponName());
            assertEquals(base.getHeatMinConsumption(), next.getHeatMinConsumption());
            assertEquals(base.getHeatMaxConsumption(), next.getHeatMaxConsumption());
            assertEquals(first + i * pilot.levels, next.getWazSequence());
            assertEquals(0, next.getWeaponIdentifier() & 2);
            assertEquals(0, next.getWeaponCategory());
            for (int level = 0; level < pilot.levels; level++) {
                int offset = (i == 0 ? pilot.shoulder : pilot.kick) * pilot.levels + level;
                var before = materials.get(offset);
                var after = materials.get(tail + i * pilot.levels + level);
                assertTrue(Arrays.deepEquals(before.getSpriteGroups().toArray(), after.getSpriteGroups().toArray()));
                assertTrue(Arrays.deepEquals(before.getVoiceGroups().toArray(), after.getVoiceGroups().toArray()));
                assertTrue(Arrays.deepEquals(before.getSeGroups().toArray(), after.getSeGroups().toArray()));
                var action = skills.get(next.getWazSequence() + level);
                for (int phase = 0; phase < (i == 0 ? 6 : 4); phase++) {
                    var armor = events(action, phase, 36);
                    assertEquals(1, armor.size());
                    assertEquals(0, armor.get(0).getStartFrame());
                    assertEquals(i == 0 ? 16 : 2, ((CEventVal) armor.get(0)).getInt4());
                }
                if (i == 0) verifyShoulder(action, kou, level);
                else verifyKick(action, skills.get(base.getWazSequence() + level));
            }
        }
        // Strip just the appended tails. All original MEK bytes must be reproducible.
        weapons.remove(pilot.first + 1);
        weapons.remove(pilot.first);
        materials.subList(tail, materials.size()).clear();
        var block = decoded.getMekMaterialBlock();
        block.getEntries().subList(block.getRegularCount() + tail, block.getEntries().size()).clear();
        io.generate(resultMek.toString(), decoded, ENCODING);
        assertEquals(-1L, Files.mismatch(originalMek, resultMek));
    }

    private static void verifyShoulder(Waz.Skill skill, boolean kou, int level) {
        int last = kou ? List.of(34, 30, 28).get(level) : 28;
        int first = kou ? List.of(17, 13, 11).get(level) : 11;
        var routes = events(skill, 0, 71);
        assertEquals(3, routes.size());
        assertEquals(6, skill.getPhaseQuantity());
        assertEquals(List.of(0, 1, 2, 3, 4, 5), skill.getSkillSuffixList().stream()
                .map(Waz.Skill.SkillSuffix::getInt1).toList());
        // The last windup frame and first stock guard frame must never share a branch.
        verifyRoute(routes.get(0), 0, first - 1, 1);
        verifyRoute(routes.get(1), first, last, 4);
        verifyRoute(routes.get(2), last + 1, last + 1, 3);
        for (int pause : List.of(1, 4)) {
            var next = (CEventChange) events(skill, pause, 71).get(0);
            assertEquals(14, next.getStartFrame());
            assertEquals(List.of(0, 0), next.getBsdxInfoCollectionList2().get(0).getTypeList());
        }
        var plain = (CEventHit) events(skill, 3, 41).get(0);
        assertEquals(StrikeActions.BREAK, plain.getInt11());
        assertEquals(kou ? -20 : -15, plain.getStartComboCorrection());
        assertEquals(plain.getStartComboCorrection(), plain.getMidComboCorrection());
        assertTrue(events(skill, 3, 43).isEmpty());
        verifyCounter(skill, plain, 2, StrikeActions.GATHER, 2);
        verifyCounter(skill, plain, 5, StrikeActions.TIMED_GATHER, 3);
    }

    private static void verifyRoute(SkillInfoObject event, int start, int end, int target) {
        var route = (CEventChange) event;
        assertEquals(start, route.getStartFrame());
        assertEquals(end, route.getEndFrame());
        assertEquals(target == 3 ? List.of(0) : List.of(2, 6, 6),
                route.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(target), route.getBsdxInfoCollectionList2().get(0).getParamList());
    }

    private static void verifyCounter(Waz.Skill skill, CEventHit plain, int phase, int tag, int multiplier) {
        var strong = (CEventHit) events(skill, phase, 41).get(0);
        assertEquals(tag, strong.getInt11());
        assertEquals(plain.getStartFrame(), strong.getStartFrame());
        assertEquals(plain.getEndFrame(), strong.getEndFrame());
        assertEquals(plain.getMinDamage(), strong.getMinDamage());
        assertEquals(plain.getStartComboCorrection() * multiplier, strong.getStartComboCorrection());
        assertEquals(plain.getMidComboCorrection() * multiplier, strong.getMidComboCorrection());
        var reactions = strong.getCeventHitUnitList().stream().map(entry -> entry.getData())
                .filter(CEventNokezori.class::isInstance).map(CEventNokezori.class::cast).toList();
        assertEquals(4, reactions.size());
        for (var reaction : reactions) {
            assertEquals(60, reaction.getInt3());
            assertEquals(100, reaction.getInt4());
            assertEquals(0, reaction.getInt8());
            assertEquals(0, reaction.getInt10());
        }
        assertTrue(events(skill, phase, 43).isEmpty());
    }

    private static void verifyKick(Waz.Skill skill, Waz.Skill base) {
        var attack = (CEventHit) events(skill, 1, 41).get(0);
        var original = (CEventHit) events(base, 1, 41).get(0);
        assertEquals(StrikeActions.BREAK, attack.getInt11());
        assertEquals(100, original.getInt11());
        assertEquals(original.getStartFrame(), attack.getStartFrame());
        assertEquals(original.getEndFrame(), attack.getEndFrame());
        assertEquals(original.getStartComboCorrection(), attack.getStartComboCorrection());
        assertEquals(original.getMidComboCorrection(), attack.getMidComboCorrection());
        assertEquals(original.getMinDamage(), attack.getMinDamage());
        for (int i = 0; i < 4; i++) assertTrue(events(base, i, 36).isEmpty());
    }
}
