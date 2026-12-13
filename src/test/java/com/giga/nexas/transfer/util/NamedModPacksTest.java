package com.giga.nexas.transfer.util;

import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NamedModPacksTest {
    @Test
    void everyManagedStageCanSupplyTheSecondPassAndKeepsInheritedBytes(
            @org.junit.jupiter.api.io.TempDir Path assets) throws IOException {
        assertEquals("01ModBhe.pac", NamedModPacks.BHE);
        assertEquals("03ModBfe.pac", NamedModPacks.TOORU);
        assertEquals("04ModBfe.pac", NamedModPacks.ALTERNATE);
        assertEquals("05ModBfe.pac", NamedModPacks.CUMULATIVE);
        Path system = assets.resolve("system.dat");
        NamedModPacks.install(assets);
        byte[] first = Files.readAllBytes(system);
        NamedModPacks.install(assets);
        assertArrayEquals(first, Files.readAllBytes(system));
        Files.writeString(system, "foreign table");
        assertThrows(IOException.class, () -> NamedModPacks.install(assets));
        assertEquals("foreign table", Files.readString(system));
    }

    @Test
    void secondPassPreservesTheOfficial108TableOutsideTheFiveNames() throws Exception {
        byte[] source = Files.readAllBytes(Path.of("src/main/resources/game/bsdx/dat/system.dat"));
        byte[] output = NamedModPacks.rename(source);
        assertEquals(4863, output.length);
        assertEquals("8d37293c26e7df29e0c1b0c0cd059ca9cfb6f2a6ec469f3c5f693758fcaa6da4",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(output)));
        var row = new DatParser().parse(output, "system", "windows-31j").getData().get(0);
        assertEquals(List.of("Update", "Update2", "01ModBhe", "02ModBhe", "03ModBfe", "04ModBfe", "05ModBfe"),
                row.subList(81, 88));
        // 两轮使用不同版本的表。拒绝把旧 Config 或第三方改动当作 v1.08 覆盖。
        source[0] ^= 1;
        assertThrows(IOException.class, () -> NamedModPacks.rename(source));
    }
}
