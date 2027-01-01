package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.util.InitializerRadialLines;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MechModsTest {
    private static Path assets(String layer) throws IOException {
        var path = Path.of("target/bfe-" + layer + "-builds/latest.json");
        assumeTrue(Files.isRegularFile(path), "Build the three BFE layers before checking their registrations");
        return Path.of(new ObjectMapper().readTree(path.toFile()).required("assetRoot").asText());
    }

    private static <T> T read(Path folder, String file, Class<T> type) throws IOException {
        return type.cast(new BsdxBinService().parse(folder.resolve(file).toString(), "windows-31j").getData());
    }

    @Test void slotMapsAreBijectionsApartFromRensTwoExclusiveAttacks() {
        for (var pilot : V3Pilot.values()) {
            var slots = new HashSet<Integer>();
            for (int i = 0; i < pilot.sourceWeapons(); i++) {
                int slot = pilot.slot(i);
                if (slot < 0) {
                    assertEquals(V3Pilot.REIKA, pilot);
                    assertTrue(i == 9 || i == 15);
                } else {
                    assertTrue(slot < pilot.weapons && slots.add(slot), pilot + " slot " + slot);
                }
            }
            assertEquals(pilot.weapons, slots.size());
            assertThrows(IllegalArgumentException.class, () -> pilot.slot(-1));
            assertThrows(IllegalArgumentException.class, () -> pilot.slot(pilot.sourceWeapons()));
        }
        assertEquals(22, V3Pilot.GENHA.slot(17));
        assertEquals(12, V3Pilot.RENN.slot(15));
        assertEquals(15, V3Pilot.RENN.slot(9));
    }

    @Test void oldLoadoutsRemainValidAndOnlyFourFactoryRowsChange() throws IOException {
        Path original = assets("eight"), latest = assets("neko");
        var old = read(original, "WeaponEquip.dat", Dat.class).getData();
        var rows = read(latest, "WeaponEquip.dat", Dat.class).getData();
        assertEquals(127, rows.size());
        var changed = new HashSet<Integer>();
        for (int id = 0; id < old.size(); id++) if (!old.get(id).equals(rows.get(id))) changed.add(id);
        assertEquals(Set.of(103, 115, 121, 122), changed);
        for (var pilot : V3Pilot.values()) {
            String name = pilot.file + ".mek";
            var before = read(original, name, Mek.class);
            var active = read(latest, name, Mek.class);
            assertEquals(before.getMekWeaponInfoMap().keySet(), active.getMekWeaponInfoMap().keySet());
            assertEquals(pilot.action, active.getMekBasicInfo().getWazFileSequence());
            assertEquals(pilot.body, active.getMekBasicInfo().getSpmFileSequence());
            for (int i = 0; i < pilot.weapons; i++) {
                var oldItem = before.getMekWeaponInfoMap().get(i);
                var item = active.getMekWeaponInfoMap().get(i);
                assertEquals(oldItem.getWeaponSequence(), item.getWeaponSequence(), name + " " + i);
                assertEquals(oldItem.getWeaponName(), item.getWeaponName());
                assertEquals(oldItem.getWeaponCategory(), item.getWeaponCategory());
                assertEquals(oldItem.getWazSequence(), item.getWazSequence());
                assertEquals(oldItem.getWeaponIdentifier() & 2, item.getWeaponIdentifier() & 2);
            }
        }
        assertEquals(List.of(0, 1, 5, 2, 3, 6, 4, 7, 10, 11, 12, 13, 18, 21), rows.get(103));
        var akao = read(latest, "Akao.mek", Mek.class);
        akao.getMekWeaponInfoMap().forEach((id, weapon) ->
                assertEquals(id == 21 ? 1 : 0, weapon.getHeatMinConsumption()));
    }

    @Test void everyVoiceIsInTheCorrectBankAndPreloadedForTheSelectedMove() throws IOException {
        Path latest = assets("neko");
        var groups = read(latest, "BatVoice.grp", BatVoiceGrp.class).getVoiceList();
        assertEquals(55, groups.size());
        assertEquals("TOORU2", groups.get(50).getCharacterCodeName());
        for (var pilot : V3Pilot.values()) {
            var actor = read(latest, pilot.file + ".mek", Mek.class);
            var waz = read(latest, pilot.file + ".waz", Waz.class);
            assertFalse(InitializerRadialLines.addMissing(pilot.file + ".waz", waz));
            assertEquals(pilot.voice, actor.getMekVoiceInfo().getVersion());
            assertEquals(4, actor.getMekVoiceInfo().getTable().get(10).get(0).size());
            int count = 0;
            for (var pair : actor.getMekWeaponInfoMap().entrySet()) {
                var skill = waz.getSkillList().get(pair.getValue().getWazSequence());
                var material = actor.getMekMaterialBlock().getTrailingEntries().get(pair.getKey());
                assertEquals(166, material.getSpriteGroups().size());
                assertEquals(55, material.getVoiceGroups().size());
                int[] loaded = material.getVoiceGroups().get(pilot.voice);
                for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
                    for (var event : unit.getSkillInfoObjectList()) {
                        if (!(event instanceof CEventVoice voice)) continue;
                        count++;
                        for (var data : voice.getByteDataList()) {
                            var clip = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                            assertEquals(pilot.voice, clip.getInt());
                            int line = clip.getInt();
                            assertTrue(line >= 0 && line < groups.get(pilot.voice).getVoices().size());
                            assertTrue(Arrays.stream(loaded).anyMatch(n -> n == line));
                        }
                    }
                }
            }
            assertTrue(count > 0, pilot.file);
        }
    }

    @Test void bothBossesUseV3CombatAndTheirOwnShellTextures() throws IOException {
        Path latest = assets("neko");
        var shots = read(latest, "Tama04.waz", Waz.class).getSkillList();
        var sprites = read(latest, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        assertEquals(166, sprites.size());
        assertEquals("Leviathan2_Eft.spm", sprites.get(134).getSpriteFileName());
        var shells = new HashSet<Integer>();
        for (var pilot : List.of(V3Pilot.REIKA, V3Pilot.RENN)) {
            var mek = read(latest, pilot.file + ".mek", Mek.class);
            var basic = mek.getMekBasicInfo();
            assertEquals(600, basic.getBaseHealth());
            assertEquals(1, basic.getPermanentArmor());
            assertEquals(2, basic.getNormalDashSpeed());
            assertEquals(10, basic.getSearchDashSpeed());
            var main = read(latest, pilot.file + ".waz", Waz.class);
            var skill = main.getSkillList().get(mek.getMekWeaponInfoMap().get(7).getWazSequence());
            assertEquals("殻", skill.getSkillNameJapanese());
            var candidates = links(skill, 4).stream().filter(n -> shots.get(n).getSkillNameJapanese()
                    .startsWith("殻の破裂")).distinct().toList();
            assertEquals(1, candidates.size());
            assertTrue(shells.add(candidates.get(0)));
            var body = shots.get(candidates.get(0)).getPhasesInfo().stream()
                    .flatMap(p -> p.getSkillUnitCollection().stream())
                    .flatMap(u -> u.getSkillInfoObjectList().stream())
                    .filter(CEventSprite.class::isInstance).map(CEventSprite.class::cast)
                    .map(CEventSprite::getSpmFileSequence).distinct().toList();
            assertEquals(List.of(pilot.body), body);
        }
    }

    @Test void spearKeepsTheOldSharedProjectileAndOnlyRedirectsTheAirBranch() throws IOException {
        Path latest = assets("neko"), before = assets("playable");
        var common = before.resolve("Tama05.waz");
        assertEquals(Files.size(common), Files.mismatch(common, latest.resolve("Tama05.waz")));
        assertEquals(-1L, Files.mismatch(latest.resolve("Akao.waz"), latest.resolve("赤緒.waz")));
        var shots = read(latest, "Tama05.waz", Waz.class).getSkillList();
        int tail = shots.size() - 1;
        var main = read(latest, "Akao.waz", Waz.class).getSkillList().get(26);
        assertEquals(List.of(150, tail), links(main, 5));
        assertEquals("AKAO_V3_AIR_SPEAR", shots.get(tail).getSkillNameEnglish());
        assertEquals(List.of(135), links(shots.get(151), 7));
        assertEquals(List.of(0), links(shots.get(tail), 7));
    }

    private static List<Integer> links(Waz.Skill skill, int group) {
        var found = new ArrayList<Integer>();
        for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
            for (var event : unit.getSkillInfoObjectList()) {
                if (event instanceof CEventEffect effect) {
                    for (var piece : effect.getCeventEffectUnitList()) {
                        if (piece.getData() instanceof CEventWazaSelect ref && ref.getWazFileNo() == group) {
                            found.add(ref.getWazSequenceNo());
                        }
                    }
                }
            }
        }
        return found;
    }
}
