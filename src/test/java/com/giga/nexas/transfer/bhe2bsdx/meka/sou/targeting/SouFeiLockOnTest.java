package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SouFeiLockOnTest {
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

    private static void contains(List<int[]> target, List<int[]> source) {
        assertEquals(source.size(), target.size());
        for (int i = 0; i < source.size(); i++) {
            var preloaded = target.get(i);
            for (int id : source.get(i)) assertTrue(Arrays.stream(preloaded).anyMatch(n -> n == id));
        }
    }

    @Test void reusedEightAndFreshWazKeepTheOriginalPoseAndLoadTheSightWithoutEquippingMissiles() throws Exception {
        var mek = read(assets("eight").resolve("Sou.mek"), Mek.class);
        var waz = read(assets("playable").resolve("Sou.waz"), Waz.class);
        SouWeaponRoster.install(mek);
        var entries = mek.getMekWeaponInfoMap();
        var missile = entries.entrySet().stream().filter(e -> "L_MISSILE".equals(e.getValue().getWeaponSequence()))
                .findFirst().orElseThrow().getKey();
        assertEquals(83, missile);
        assertEquals("SP_LOCK", entries.get(194).getWeaponSequence());
        var materials = mek.getMekMaterialBlock().getTrailingEntries();
        var base = materials.get(194);
        var added = materials.get(missile);
        var skills = waz.getSkillList();
        var lock = skills.get(entries.get(194).getWazSequence());
        var poses = List.copyOf(SouLockSampling.unit(lock.getPhasesInfo().get(1), 0).getSkillInfoObjectList());
        int count = skills.size();
        SouPlayerActions.install(mek, waz);
        var shoulder = skills.get(entries.get(177).getWazSequence());
        var route = SouLockSampling.unit(shoulder.getPhasesInfo().get(0), 71).getSkillInfoObjectList();
        assertEquals(1, route.size());
        var immediate = (CEventChange) route.get(0);
        assertEquals(6, immediate.getStartFrame());
        assertEquals(List.of(0), immediate.getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(List.of(2), immediate.getBsdxInfoCollectionList2().get(0).getParamList());
        assertEquals(23, SouLockSampling.unit(shoulder.getPhasesInfo().get(2), 47)
                .getSkillInfoObjectList().get(0).getStartFrame());
        var gyro = skills.get(entries.get(188).getWazSequence());
        var spin = SouLockSampling.unit(gyro.getPhasesInfo().get(0), 71).getSkillInfoObjectList();
        assertEquals(2, spin.size());
        assertEquals(List.of(2, 7, 16), ((CEventChange) spin.get(0)).getBsdxInfoCollectionList1().get(0).getTypeList());
        assertEquals(count, skills.size());
        var merged = materials.get(194);
        for (var part : List.of(base, added)) {
            contains(merged.getSpriteGroups(), part.getSpriteGroups());
            contains(merged.getSeGroups(), part.getSeGroups());
            contains(merged.getVoiceGroups(), part.getVoiceGroups());
        }
        assertSame(merged, mek.getMekMaterialBlock().getEntries().get(mek.getMekMaterialBlock().getRegularCount() + 194));
        assertEquals(poses, SouLockSampling.unit(lock.getPhasesInfo().get(1), 0).getSkillInfoObjectList());
        var launch = SouLockSampling.unit(lock.getPhasesInfo().get(1), 48).getSkillInfoObjectList();
        assertEquals(1, launch.size());
        CEventEffect effect = (CEventEffect) launch.get(0);
        assertEquals(10, effect.getStartFrame());
        var ref = (CEventWazaSelect) effect.getCeventEffectUnitList().stream()
                .filter(row -> row.getUnitSlotNum() == 3).findFirst().orElseThrow().getData();
        assertEquals(mek.getMekBasicInfo().getWazFileSequence(), ref.getWazFileNo());
        assertEquals("DX_SOU_LMISSILE_SIGHT3", skills.get(ref.getWazSequenceNo()).getSkillNameEnglish());
        var dispatch = SouLockSampling.unit(lock.getPhasesInfo().get(0), 71).getSkillInfoObjectList();
        assertEquals(1, dispatch.size());
        assertEquals(List.of(1), ((CEventChange) dispatch.get(0)).getBsdxInfoCollectionList2().get(0).getParamList());

        var file = temp.resolve("Sou.waz");
        io.generate(file.toString(), waz, ENCODING);
        var before = Files.readAllBytes(file);
        var loaded = read(file, Waz.class);
        SouPlayerActions.install(mek, loaded);
        io.generate(file.toString(), loaded, ENCODING);
        assertArrayEquals(before, Files.readAllBytes(file));
        assertTrue(Arrays.deepEquals(merged.getSpriteGroups().toArray(), materials.get(194).getSpriteGroups().toArray()));
    }
}
