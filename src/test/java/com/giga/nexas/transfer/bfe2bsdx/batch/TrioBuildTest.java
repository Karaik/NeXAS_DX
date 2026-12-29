package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.runtime.RosterExpansion;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Re-read the completed overlay and its own input, without rebuilding or changing either. */
class TrioBuildTest {
    private final BsdxBinService io = new BsdxBinService();
    private final ObjectMapper json = new ObjectMapper();

    private <T> T read(Path root, String file, Class<T> type) throws IOException {
        return type.cast(io.parse(root.resolve(file).toString(), "windows-31j").getData());
    }

    @Test
    void appendsThreeIdsAndKeepsExistingPlayers() throws IOException {
        var build = json.readTree(Path.of("target/bfe-trio-builds/latest.json").toFile());
        var before = json.readTree(Path.of(build.required("tooruBuild").asText()).resolve("build.json").toFile());
        Path in = Path.of(before.required("assetRoot").asText());
        Path out = Path.of(build.required("assetRoot").asText());
        var expected = Map.of(115, "Genha", 116, "Yagisawa", 117, "Bachelor");
        var original = read(in, "MekaGroup.grp", MekaGroupGrp.class).getMekaList();
        var roster = read(out, "MekaGroup.grp", MekaGroupGrp.class).getMekaList();
        var prevGear = read(in, "WeaponEquip.dat", Dat.class).getData();
        var gear = read(out, "WeaponEquip.dat", Dat.class).getData();
        var menu = read(out, "SelectMekaMenu.dat", Dat.class).getData();
        var pilots = read(out, "MekaPilot.dat", Dat.class).getData();
        assertEquals(118, roster.size());
        assertEquals(original.size() + 3, roster.size());
        assertEquals(prevGear.size() + 3, gear.size());
        assertEquals(85, pilots.size());
        assertEquals(114, menu.size());
        assertEquals(menu.size(), menu.stream().map(row -> row.get(0)).distinct().count());
        assertEquals(pilots.stream().map(row -> row.get(0)).map(Integer.class::cast).sorted().toList(),
                menu.subList(0, 85).stream().map(row -> row.get(0)).map(Integer.class::cast).sorted().toList());
        var sprites = read(out, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        var actions = read(out, "WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var voices = read(out, "BatVoice.grp", BatVoiceGrp.class).getVoiceList();
        for (int id = 0; id < roster.size(); id++) {
            var name = roster.get(id).getMekaName();
            var actor = read(out, name + ".mek", Mek.class);
            if (!expected.containsKey(id)) {
                assertEquals(original.get(id), roster.get(id), name);
                assertEquals(prevGear.get(id), gear.get(id), name);
                var previous = read(in, name + ".mek", Mek.class);
                assertEquals(previous.getMekBasicInfo(), actor.getMekBasicInfo(), name);
                assertEquals(previous.getMekWeaponInfoMap(), actor.getMekWeaponInfoMap(), name);
                var oldMaterials = previous.getMekMaterialBlock().getEntries();
                var materials = actor.getMekMaterialBlock().getEntries();
                assertEquals(oldMaterials.size(), materials.size(), name);
                for (int i = 0; i < oldMaterials.size(); i++) {
                    var old = oldMaterials.get(i);
                    var row = materials.get(i);
                    assertPadded(old.getSpriteGroups(), row.getSpriteGroups(), sprites.size(), name);
                    assertPadded(old.getVoiceGroups(), row.getVoiceGroups(), voices.size(), name);
                    assertPadded(old.getSeGroups(), row.getSeGroups(), 82, name);
                }
                continue;
            }
            for (var entry : actor.getMekMaterialBlock().getEntries()) {
                assertEquals(sprites.size(), entry.getSpriteGroups().size(), name);
                assertEquals(voices.size(), entry.getVoiceGroups().size(), name);
            }
            assertEquals(expected.get(id), name);
            var basic = actor.getMekBasicInfo();
            var group = actions.get(basic.getWazFileSequence());
            assertEquals(name, group.getWazaDisplayName());
            assertEquals(name + ".spm", sprites.get(basic.getSpmFileSequence()).getSpriteFileName());
            assertEquals(name.toUpperCase(java.util.Locale.ROOT),
                    voices.get(actor.getMekVoiceInfo().getVersion()).getCharacterCodeName());
            var skills = read(out, name + ".waz", Waz.class).getSkillList();
            assertEquals(group.getParam().intValue(), skills.size());
            for (var weapon : actor.getMekWeaponInfoMap().values()) {
                var skill = skills.get(weapon.getWazSequence());
                assertEquals(weapon.getWeaponName(), skill.getSkillNameJapanese());
                assertFalse(weapon.getWeaponDescription().isBlank());
            }
            assertEquals(14, gear.get(id).size());
            for (int slot = 0; slot < 14; slot++) {
                var weapon = actor.getMekWeaponInfoMap().get(gear.get(id).get(slot));
                assertNotNull(weapon);
                assertEquals(Math.max(0, slot - 11), weapon.getWeaponCategory());
            }
        }
        for (String shared : List.of("Tama02.waz", "Tama04.waz", "Laser.waz")) {
            assertEquals(Files.size(in.resolve(shared)), Files.mismatch(in.resolve(shared), out.resolve(shared)));
        }
        byte[] source = Files.readAllBytes(Path.of(before.required("exe").asText()));
        byte[] patched = Files.readAllBytes(Path.of(build.required("exe").asText()));
        assertEquals(source.length, patched.length);
        assertArrayEquals(RosterExpansion.expand(source, 115, 118), patched);
    }

    private static void assertPadded(List<int[]> old, List<int[]> current, int width, String name) {
        assertEquals(Math.max(width, old.size()), current.size(), name);
        for (int i = 0; i < old.size(); i++) assertArrayEquals(old.get(i), current.get(i), name);
        for (int i = old.size(); i < current.size(); i++) assertEquals(0, current.get(i).length, name);
    }
}
