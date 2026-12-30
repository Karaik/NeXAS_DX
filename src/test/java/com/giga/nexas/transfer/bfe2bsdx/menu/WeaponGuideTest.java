package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.generator.MekGenerator;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponRoster;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WeaponGuideTest {
    private static Path base() throws Exception {
        Path receipt = Path.of("target/bfe-eight-builds/latest.json");
        assumeTrue(Files.isRegularFile(receipt));
        return Path.of(new ObjectMapper().readTree(receipt.toFile()).get("assetRoot").asText());
    }

    @Test void visibleRowsAreCompleteAndScriptIdsAndOtherBlocksStayExact(
            @org.junit.jupiter.api.io.TempDir Path output) throws Exception {
        Path dir = base();
        int filled = 0, scripts = 0, fixed = 0;
        for (int id = 104; id <= 114; id++) {
            var name = HellPilotAi.fileName(id);
            byte[] original = Files.readAllBytes(dir.resolve(name));
            if (id == 113) {
                // Neko 可从旧 Eight 缓存接入，先模拟该阶段真正交给 WeaponGuide 的武装和素材顺序。
                var sou = new MekParser().parse(original, name, "windows-31j");
                SouWeaponRoster.install(sou);
                Path file = output.resolve(name);
                new MekGenerator().generate(file.toString(), sou, "windows-31j");
                original = Files.readAllBytes(file);
            }
            byte[] result = WeaponGuide.apply(id, original);
            assertArrayEquals(result, WeaponGuide.apply(id, result));
            var before = new MekParser().parse(original, name, "windows-31j");
            var after = new MekParser().parse(result, name, "windows-31j");
            assertEquals(before.getMekWeaponInfoMap().keySet(), after.getMekWeaponInfoMap().keySet());
            assertArrayEquals(Arrays.copyOf(original, 12), Arrays.copyOf(result, 12));
            assertArrayEquals(Arrays.copyOfRange(original, 24, before.getMekHead().getSequence3()),
                    Arrays.copyOfRange(result, 24, after.getMekHead().getSequence3()));
            assertArrayEquals(Arrays.copyOfRange(original, before.getMekHead().getSequence4(), original.length),
                    Arrays.copyOfRange(result, after.getMekHead().getSequence4(), result.length));
            for (var entry : before.getMekWeaponInfoMap().entrySet()) {
                var old = entry.getValue();
                var row = after.getMekWeaponInfoMap().get(entry.getKey());
                if (old.getWeaponDescription().isBlank() && (old.getWeaponIdentifier() & 2) == 0) filled++;
                if (old.getWeaponDescription().contains("レベル") && old.getUpgradeExp() == 0
                        && (old.getWeaponIdentifier() & 2) == 0) fixed++;
                if (old.getWeaponName().startsWith("SCRIPT:")) {
                    scripts++;
                    assertFalse(row.getWeaponName().contains("SCRIPT"));
                    assertTrue(row.getWeaponName().contains("派生"));
                } else if (id == 113 && entry.getKey() >= 175 && entry.getKey() < 211) {
                    assertEquals("FEI " + old.getWeaponName(), row.getWeaponName());
                    assertEquals(0, row.getWeaponCategory());
                } else assertEquals(old.getWeaponName(), row.getWeaponName());
                if ((row.getWeaponIdentifier() & 2) == 0) {
                    assertFalse(row.getWeaponDescription().isBlank(), name + " " + entry.getKey());
                    if (row.getUpgradeExp() == 0) assertFalse(row.getWeaponDescription().contains("レベル"));
                }
                old.setWeaponDescription(row.getWeaponDescription());
                old.setWeaponName(row.getWeaponName());
                old.setOffset(row.getOffset());
                assertEquals(old, row);
            }
        }
        assertEquals(361, filled);
        assertEquals(7, scripts);
        assertEquals(11, fixed);
    }

    @Test void allVisibleWeaponsResolveInTheActualFinalLayers() throws Exception {
        Path receipt = Path.of("target/bfe-neko-builds/latest.json");
        assumeTrue(Files.isRegularFile(receipt));
        var json = new ObjectMapper();
        Path finalLayer = Path.of(json.readTree(receipt.toFile()).get("assetRoot").asText());
        Path first = Path.of(json.readTree(Path.of("target/bfe-playable-builds/latest.json").toFile()).get("assetRoot").asText());
        var heats = new java.util.HashSet<java.util.List<Integer>>();
        int total = 0;
        for (int id = 103; id <= 126; id++) {
            var name = HellPilotAi.fileName(id);
            var meka = new MekParser().parse(Files.readAllBytes(finalLayer.resolve(name)), name, "windows-31j");
            var waz = name.replace(".mek", ".waz");
            var path = Files.isRegularFile(finalLayer.resolve(waz)) ? finalLayer.resolve(waz) : first.resolve(waz);
            var actions = new com.giga.nexas.dto.bsdx.waz.parser.WazParser()
                    .parse(Files.readAllBytes(path), waz, "windows-31j").getSkillList();
            int count = 0;
            var heat = new java.util.ArrayList<Integer>();
            for (var entry : meka.getMekWeaponInfoMap().entrySet()) {
                var weapon = entry.getValue();
                if ((weapon.getWeaponIdentifier() & 2) != 0) continue;
                String key = name + "/" + entry.getKey();
                assertTrue(entry.getKey() < com.giga.nexas.transfer.bfe2bsdx.runtime.WeaponBank.CAPACITY, key);
                assertFalse(weapon.getWeaponName().startsWith("SCRIPT:"), key);
                assertFalse(weapon.getWeaponDescription().isBlank(), key);
                if (weapon.getUpgradeExp() == 0) assertFalse(weapon.getWeaponDescription().contains("レベル"), key);
                assertTrue(actions.get(weapon.getWazSequence()).getPhaseQuantity() > 0, key);
                heat.add(weapon.getHeatMaxConsumption());
                count++;
            }
            if (id == 113) assertEquals(213, count);
            if (id >= 123) {
                assertEquals(86, count);
                assertTrue(heats.add(heat), "Identical bonus heat profile · " + name);
            }
            total += count;
        }
        assertEquals(1088, total);
    }

    @Test void unexpectedWeaponIdentityRefusesBeforeAnyMutation() throws Exception {
        byte[] source = Files.readAllBytes(base().resolve("Tsukuyomi.mek"));
        int equipment = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN).getInt(8);
        source[equipment + 8] = 'Z';
        var retained = source.clone();
        assertThrows(IOException.class, () -> WeaponGuide.apply(104, source));
        assertArrayEquals(retained, source);
    }
}
