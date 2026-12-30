package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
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

class SouFeiActionsTest {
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

    @Test void previousEightRebuildKeepsTheMissileAndHidesBothExcludedFei() throws Exception {
        var mek = read(assets("eight").resolve("Sou.mek"), Mek.class);
        SouWeaponRoster.install(mek);
        var entries = mek.getMekWeaponInfoMap();
        assertEquals("T_HANDER", entries.get(34).getWeaponSequence());
        assertEquals("L_MISSILE", entries.get(70).getWeaponSequence());
        assertEquals(295, entries.get(70).getWazSequence());
        assertEquals(2, entries.get(136).getWeaponCategory());
        assertEquals("SP_TETUZANKOU", entries.get(137).getWeaponSequence());
        assertEquals("SP_SHIELD_P", entries.get(152).getWeaponSequence());
        for (String code : List.of("SP_BACKSTEP", "SP_LOCK")) {
            var hidden = entries.entrySet().stream().filter(e -> code.equals(e.getValue().getWeaponSequence()))
                    .findFirst().orElseThrow();
            assertTrue(hidden.getKey() >= 153);
            assertEquals(2, hidden.getValue().getWeaponIdentifier() & 2);
            assertEquals(3, hidden.getValue().getWeaponCategory());
        }
    }

    @Test void preserveOtherActionsAndReapplyWithoutDuplicatingTheGyroOrShoulder() throws Exception {
        var src = assets("playable").resolve("Sou.waz");
        var waz = read(src, Waz.class);
        var skills = waz.getSkillList();
        var original = read(src, Waz.class);
        SouFeiActions.install(waz);
        var route = events(skills.get(670), 0, 71);
        assertEquals(1, route.size());
        var immediate = (CEventChange) route.get(0);
        assertEquals(6, immediate.getStartFrame());
        assertEquals(List.of(0), immediate.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(2), immediate.getBsdxInfoCollectionList2().get(0).getParamList());
        assertEquals(23, events(skills.get(670), 2, 47).get(0).getStartFrame());
        var spin = events(skills.get(681), 0, 71);
        assertEquals(2, spin.size());
        assertEquals(List.of(2, 7, 16), ((CEventChange) spin.get(0)).getBsdxInfoCollectionList1().get(0).getTypeList());
        var file = temp.resolve("Sou.waz");
        io.generate(file.toString(), waz, ENCODING);
        var before = Files.readAllBytes(file);
        var loaded = read(file, Waz.class);
        SouFeiActions.install(loaded);
        io.generate(file.toString(), loaded, ENCODING);
        assertArrayEquals(before, Files.readAllBytes(file));

        // Restoring precisely the two changed actions must also restore every unrelated byte.
        for (int id : List.of(670, 681)) skills.set(id, original.getSkillList().get(id));
        io.generate(file.toString(), waz, ENCODING);
        assertEquals(-1L, Files.mismatch(src, file));
    }
}
