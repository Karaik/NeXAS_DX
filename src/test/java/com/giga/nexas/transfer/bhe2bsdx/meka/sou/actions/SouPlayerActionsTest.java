package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponRoster;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SouPlayerActionsTest {
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    @TempDir Path temp;

    private Path assets(String stage) throws Exception {
        var path = Path.of("target", "bfe-" + stage + "-builds", "latest.json");
        assumeTrue(Files.isRegularFile(path));
        return Path.of(new ObjectMapper().readTree(path.toFile()).required("assetRoot").asText());
    }

    private <T> T read(Path file, Class<T> type) throws Exception {
        return type.cast(io.parse(file.toString(), ENCODING).getData());
    }

    private static List<SkillInfoObject> events(Waz.Skill skill, int phase, int kind) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == kind).findFirst().orElseThrow().getSkillInfoObjectList();
    }

    private static int bonus(Waz.Skill skill, int phase) {
        var fields = events(skill, phase, 48).stream().map(CEventEffect.class::cast)
                .flatMap(e -> e.getCeventEffectUnitList().stream())
                .filter(row -> row.getUnitSlotNum() == 37 && row.getBuffer() == 1)
                .map(row -> ((CEventVal) row.getData()).getInt4()).toList();
        assertEquals(1, fields.size());
        return fields.get(0);
    }

    private static void checkSword(Waz.Skill skill) {
        assertEquals("T_HANDER03", skill.getSkillNameEnglish());
        assertEquals(8, skill.getPhasesInfo().size());
        assertEquals(8, skill.getSkillSuffixList().size());
        var rules = events(skill, 1, 71).stream().map(CEventChange.class::cast).toList();
        assertEquals(List.of(5, 20, 50, 80), rules.stream().map(CEventChange::getStartFrame).toList());
        assertEquals(List.of(19, 49, 79, 80), rules.stream().map(CEventChange::getEndFrame).toList());
        assertEquals(List.of(List.of(), List.of(6), List.of(7), List.of(7)),
                rules.stream().map(rule -> rule.getBsdxInfoCollectionList2().get(0).getParamList()).toList());
        assertEquals(List.of(0, 25, 50), List.of(bonus(skill, 2), bonus(skill, 6), bonus(skill, 7)));
        for (int phase : List.of(6, 7)) {
            var hit = (CEventChange) events(skill, phase, 71).get(0);
            assertEquals(List.of(3), hit.getBsdxInfoCollectionList2().get(0).getParamList());
            assertEquals(phase, skill.getSkillSuffixList().get(phase).getInt1());
        }
    }

    @Test void previousEightRebuildExposesAllFeiAndPreservesOrdinaryMissiles() throws Exception {
        var mek = read(assets("eight").resolve("Sou.mek"), Mek.class);
        SouWeaponRoster.install(mek);
        var entries = mek.getMekWeaponInfoMap();
        assertEquals("T_HANDER", entries.get(37).getWeaponSequence());
        assertEquals("L_MISSILE", entries.get(83).getWeaponSequence());
        assertEquals(295, entries.get(83).getWazSequence());
        assertEquals(2, entries.get(174).getWeaponCategory());
        assertEquals("SP_TETUZANKOU", entries.get(177).getWeaponSequence());
        assertEquals("SP_BACKSTEP", entries.get(175).getWeaponSequence());
        assertEquals("SP_LOCK", entries.get(194).getWeaponSequence());
        assertEquals("SP_POINT_F", entries.get(210).getWeaponSequence());
        for (int id = 175; id <= 210; id++) {
            assertEquals(0, entries.get(id).getWeaponIdentifier() & 2);
            assertEquals(0, entries.get(id).getWeaponCategory());
        }
    }

    @Test void replayingTheUpgradeKeepsOtherActionsAndDoesNotDuplicateAnyStage() throws Exception {
        var src = assets("playable").resolve("Sou.waz");
        var waz = read(src, Waz.class);
        var skills = waz.getSkillList();
        var original = read(src, Waz.class);
        var mek = read(assets("eight").resolve("Sou.mek"), Mek.class);
        SouWeaponRoster.install(mek);
        SouPlayerActions.install(mek, waz);
        assertEquals(0, bonus(skills.get(140), 2));
        for (int phase = 1; phase <= 3; phase++) assertEquals(0, bonus(skills.get(234), phase));
        checkSword(skills.get(153));
        var route = events(skills.get(670), 0, 71);
        assertEquals(1, route.size());
        var immediate = (CEventChange) route.get(0);
        assertEquals(6, immediate.getStartFrame());
        assertEquals(List.of(0), immediate.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(2), immediate.getBsdxInfoCollectionList2().get(0).getParamList());
        assertEquals(23, events(skills.get(670), 2, 47).get(0).getStartFrame());
        assertEquals(5, events(skills.get(685), 1, 71).get(0).getStartFrame());
        assertEquals(47, events(skills.get(695), 0, 71).get(0).getStartFrame());
        assertEquals(2, events(skills.get(691), 1, 71).size());
        assertEquals(1, events(skills.get(691), 2, 71).size());
        assertEquals(70, events(skills.get(691), 2, 71).get(0).getStartFrame());
        var spin = events(skills.get(681), 0, 71);
        assertEquals(2, spin.size());
        assertEquals(List.of(2, 7, 16), ((CEventChange) spin.get(0)).getBsdxInfoCollectionList1().get(0).getTypeList());
        var file = temp.resolve("Sou.waz");
        io.generate(file.toString(), waz, ENCODING);
        var before = Files.readAllBytes(file);
        var loaded = read(file, Waz.class);
        checkSword(loaded.getSkillList().get(153));
        SouPlayerActions.install(mek, loaded);
        io.generate(file.toString(), loaded, ENCODING);
        assertArrayEquals(before, Files.readAllBytes(file));

        // Restoring the changed actions must restore every unrelated byte.
        for (int id : List.of(140, 153, 234, 670, 681, 685, 687, 691, 695)) skills.set(id, original.getSkillList().get(id));
        io.generate(file.toString(), waz, ENCODING);
        assertEquals(-1L, Files.mismatch(src, file));
    }
}
