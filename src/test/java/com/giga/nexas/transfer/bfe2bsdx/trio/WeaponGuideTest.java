package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.HellPilotAi;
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

    @Test void visibleRowsAreCompleteAndScriptIdsAndOtherBlocksStayExact() throws Exception {
        Path dir = base();
        int filled = 0, scripts = 0, fixed = 0;
        for (int id = 104; id <= 114; id++) {
            var name = HellPilotAi.fileName(id);
            byte[] original = Files.readAllBytes(dir.resolve(name));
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
        assertEquals(303, filled);
        assertEquals(7, scripts);
        assertEquals(11, fixed);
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
