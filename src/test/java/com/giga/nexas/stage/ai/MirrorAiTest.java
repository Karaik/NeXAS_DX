package com.giga.nexas.stage.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MekaGroupGrpParser;
import com.giga.nexas.dto.bsdx.grp.parser.impl.SpriteGroupGrpParser;
import com.giga.nexas.dto.bsdx.grp.parser.impl.WazaGroupGrpParser;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import com.giga.nexas.stage.ai.tactics.ImportedPilot;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MirrorAiTest {
    private static final String ENCODING = "windows-31j";
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private static final Set<Integer> STOCK = Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14,
            15, 16, 17, 21, 22, 24, 25, 50, 54, 91);

    @Test
    void checksEveryDxWeaponAgainstItsActualMekWazAndSpriteGroups() throws Exception {
        var units = (MekaGroupGrp) new MekaGroupGrpParser().parse(group("MekaGroup.grp"));
        var attacks = (WazaGroupGrp) new WazaGroupGrpParser().parse(group("WazaGroup.grp"));
        var sprites = (SpriteGroupGrp) new SpriteGroupGrpParser().parse(group("SpriteGroup.grp"));
        Set<String> sheets;
        try (var files = Files.list(DX.resolve("spm"))) {
            sheets = files.map(f -> f.getFileName().toString().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        }
        assertEquals(28, MirrorAi.mekaIds().size());
        for (int id : STOCK) {
            assertTrue(MirrorAi.supports(id));
            String file = units.getMekaList().get(id).getMekaName() + ".mek";
            assertEquals(file.toLowerCase(Locale.ROOT), MirrorAi.fileName(id));
            byte[] data = Files.readAllBytes(DX.resolve("mek").resolve(file));
            var original = parse(id, data);
            var info = original.getMekBasicInfo();
            String spm = sprites.getSpriteList().get(info.getSpmFileSequence()).getSpriteFileName();
            assertTrue(sheets.contains(spm.toLowerCase(Locale.ROOT)), spm);
            String waz = attacks.getWazaList().get(info.getWazFileSequence()).getWazaDisplayName() + ".waz";
            var source = original.getMekAiInfoList().get(0).getCpuEventList().stream()
                    .filter(e -> eligible(original, e)).toList();
            check(id, data, source, DX.resolve("waz").resolve(waz));
        }
    }

    private static boolean eligible(Mek mek, CCpuEvent event) {
        if (!(event instanceof CCpuEventAttack attack)) return true;
        var weapon = mek.getMekWeaponInfoMap().get(attack.getMekWeaponInfoMapNo());
        return weapon.getWeaponCategory() <= 1 && (weapon.getWeaponIdentifier() & 2) == 0;
    }

    private static Path latestAssets() throws IOException {
        var receipt = Path.of("target/bfe-neko-builds/latest.json");
        assumeTrue(Files.isRegularFile(receipt), "Build Neko to test the assembled 127-unit roster");
        return Path.of(new ObjectMapper().readTree(receipt.toFile()).required("assetRoot").asText());
    }

    @Test
    void stockActorsInTheFullRosterRetainEveryPaddedMaterialAndOriginalAiByte() throws Exception {
        Path assets = latestAssets();
        var units = (MekaGroupGrp) new MekaGroupGrpParser().parse(
                new BinaryReader(Files.readAllBytes(assets.resolve("MekaGroup.grp")), ENCODING));
        var attacks = (WazaGroupGrp) new WazaGroupGrpParser().parse(
                new BinaryReader(Files.readAllBytes(assets.resolve("WazaGroup.grp")), ENCODING));
        assertEquals(127, units.getMekaList().size());
        for (int id : MirrorAi.mekaIds()) {
            String name = units.getMekaList().get(id).getMekaName() + ".mek";
            assertEquals(MirrorAi.fileName(id), name.toLowerCase(Locale.ROOT));
            if (!STOCK.contains(id)) continue; // The four guests have their own tactical check below.
            byte[] data = Files.readAllBytes(assets.resolve(name));
            var unit = parse(id, data);
            int group = unit.getMekBasicInfo().getWazFileSequence();
            String waz = attacks.getWazaList().get(group).getWazaDisplayName() + ".waz";
            var source = unit.getMekAiInfoList().get(0).getCpuEventList().stream()
                    .filter(e -> eligible(unit, e)).toList();
            check(id, data, source, DX.resolve("waz").resolve(waz));
        }
    }

    @Test
    void ps2CampaignUsesTheExistingPerCharacterTacticsAndKeepsBothStockTables() throws Exception {
        var assets = latestAssets();
        for (var pilot : List.of(ImportedPilot.SHINDOU, ImportedPilot.KIYOKA,
                                 ImportedPilot.HIYORI, ImportedPilot.FAU)) {
            int id = pilot.id();
            assertTrue(MirrorAi.supports(id));
            assertEquals(2, MirrorAi.profileIndex(id));
            String file = MirrorAi.fileName(id);
            byte[] data = Files.readAllBytes(assets.resolve(file));
            var source = pilot.events(parse(id, data), true);
            check(id, data, source, assets.resolve(file.replace(".mek", ".waz")));
        }
    }

    private static void check(int id, byte[] data, List<CCpuEvent> source, Path waz) throws Exception {
        String name = MirrorAi.fileName(id);
        var original = parse(id, data);
        int slot = MirrorAi.profileIndex(id);
        assertEquals(slot, original.getMekAiInfoList().size(), name);
        byte[] backup = data.clone();
        var out = MirrorAi.patch(id, data);
        assertArrayEquals(backup, data);
        assertArrayEquals(out, MirrorAi.patch(id, out));
        var updated = parse(id, out);
        var result = updated.getMekAiInfoList();
        assertEquals(slot + 1, result.size());
        assertEquals("HELL_EX", result.get(slot).getAiTypeEnglish());

        // Remove exactly the added table and reverse only the two offsets and table count.
        var old = original.getMekHead();
        int delta = out.length - data.length;
        assertTrue(delta > 0);
        var restored = ByteBuffer.allocate(data.length).order(ByteOrder.LITTLE_ENDIAN);
        restored.put(out, 0, old.getSequence5());
        restored.put(out, old.getSequence5() + delta, data.length - old.getSequence5());
        restored.putInt(16, old.getSequence5()).putInt(20, old.getSequence6()).putInt(old.getSequence4(), slot);
        assertArrayEquals(backup, restored.array(), name);

        var actions = new WazParser().parse(Files.readAllBytes(waz), waz.getFileName().toString(), ENCODING).getSkillList();
        var actual = result.get(slot).getCpuEventList();
        assertEquals(source.size(), actual.size(), name);
        boolean mobile = false, stronger = false;
        for (int i = 0; i < actual.size(); i++) {
            var event = actual.get(i);
            var baseline = source.get(i);
            int chance = event.getActivationProbability();
            int reaction = event.getActivationProbabilityWhenCounter();
            assertTrue(chance >= baseline.getActivationProbability() && chance <= 10_000);
            assertEquals(Math.min(10_000, baseline.getActivationProbabilityWhenCounter() * 4), reaction);
            if (baseline.getActivationProbability() == 0) assertEquals(0, chance);
            if (event instanceof CCpuEventMove) {
                mobile |= chance > 0;
            } else if (event instanceof CCpuEventAttack attack) {
                int row = attack.getMekWeaponInfoMapNo();
                var weapon = updated.getMekWeaponInfoMap().get(row);
                assertTrue(eligible(updated, attack));
                assertTrue(actions.get(weapon.getWazSequence()).getPhaseQuantity() > 0, name + "/" + row);
                assertNotNull(updated.getMekMaterialBlock().getTrailingEntries().get(row));
                stronger |= weapon.getWeaponCategory() == 0 && chance > baseline.getActivationProbability();
            }
            // Every other condition, including child/parent selection and hidden gates, stays exact.
            event.setActivationProbability(baseline.getActivationProbability());
            event.setActivationProbabilityWhenCounter(baseline.getActivationProbabilityWhenCounter());
            assertEquals(baseline.getType(), event.getType());
            assertArrayEquals(encoded(baseline), encoded(event), name + " condition changed " + i);
        }
        assertTrue(mobile && stronger, name);
    }

    @Test
    void rejectsWrongVariantEvenWithIdenticalEnglishNamesAndRejectsAnUnrelatedTail() throws Exception {
        for (int id : List.of(-1, 0, 18, 19, 20, 23, 26, 103, 113, 122, 127)) {
            assertFalse(MirrorAi.supports(id));
            assertThrows(IllegalArgumentException.class, () -> MirrorAi.profileIndex(id));
        }
        byte[] source = Files.readAllBytes(DX.resolve("mek/Sora.mek"));
        assertThrows(IOException.class, () -> MirrorAi.patch(10, source));
        var patch = MirrorAi.patch(9, source);
        int begin = parse(9, source).getMekHead().getSequence5();
        int end = parse(9, patch).getMekHead().getSequence5();
        var changed = Arrays.copyOf(patch, patch.length);
        for (int offset = begin; offset < end; offset++) {
            if (changed[offset] == 'H') {
                changed[offset] = 'X';
                break;
            }
        }
        assertThrows(IOException.class, () -> MirrorAi.patch(9, changed));
    }

    private static byte[] encoded(CCpuEvent event) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var writer = new BinaryWriter(buffer, ENCODING)) {
            event.writeInfo(writer);
        }
        return buffer.toByteArray();
    }

    private static BinaryReader group(String name) throws IOException {
        return new BinaryReader(Files.readAllBytes(DX.resolve("grp").resolve(name)), ENCODING);
    }

    private static Mek parse(int id, byte[] source) {
        return new MekParser().parse(source, MirrorAi.fileName(id), ENCODING);
    }
}
