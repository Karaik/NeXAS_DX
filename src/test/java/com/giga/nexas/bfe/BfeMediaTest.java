package com.giga.nexas.bfe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.dto.bfe.BfeCpu;
import com.giga.nexas.dto.bfe.BfeGrp;
import com.giga.nexas.dto.bfe.BfeSpr;
import com.giga.nexas.dto.bfe.BfeSpriteData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BfeMediaTest {
    private static final Path ROOT = Path.of("src/main/resources/game/bfe");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static <T extends Bfe> T json(T actual, Class<T> type) throws IOException {
        return MAPPER.readValue(MAPPER.writeValueAsBytes(actual), type);
    }

    private static byte[] bytes(String name) throws IOException {
        return Files.readAllBytes(ROOT.resolve(name));
    }

    @Test
    void cpuRoundTripsAllMoveComboAndCounterRows() throws IOException {
        for (String file : new String[]{"pc/cpu/genha.cpu", "ps2/cpu/TOORU.CPU"}) {
            byte[] data = bytes(file);
            BfeCpu cpu = json(BfeCpu.parse(data, Bfe.JAPANESE), BfeCpu.class);
            assertArrayEquals(data, cpu.toBytes());
            assertEquals(file.startsWith("pc") ? 10 : 13, cpu.getMoves().size());
            assertEquals(file.startsWith("pc") ? 28 : 86, cpu.getCombos().size());
            assertEquals(file.startsWith("pc") ? 5 : 3, cpu.getCounters().size());
            cpu.getCombos().get(0).getAttacks().get(0).setSkill((short) 42);
            BfeCpu changed = BfeCpu.parse(cpu.toBytes(), Bfe.JAPANESE);
            assertEquals(42, changed.getCombos().get(0).getAttacks().get(0).getSkill());
        }
    }

    @Test
    void linksPs2SpriteIndexAndItsDecompressedAnimationData() throws IOException {
        byte[] source = bytes("ps2/spr/TOORU.SPR");
        BfeSpr index = json(BfeSpr.parse(source, Bfe.JAPANESE), BfeSpr.class);
        assertArrayEquals(source, index.toBytes());
        assertEquals(80, index.getImages().size());
        assertEquals("tooru001", index.getImages().get(0));
        assertEquals(3960, index.getFrameCount());
        assertEquals(512, index.getPatternCounts().size());
        index.getImages().set(0, "test001");
        assertEquals("test001", BfeSpr.parse(index.toBytes(), Bfe.JAPANESE).getImages().get(0));
        BfeSpriteData sprite = BfeSpriteData.parse(bytes("ps2/spr/TOORU.MZX"), Bfe.JAPANESE);
        sprite.validate(index);
        assertEquals(848, sprite.getPatterns().size());
        assertEquals(8856, sprite.getParts().size());
        assertEquals(10201, sprite.getHitRectangles().size());
        assertEquals(24, sprite.getPatterns().get(0).getFrame());
        BfeSpriteData restored = BfeSpriteData.parse(json(sprite, BfeSpriteData.class).toBytes(), Bfe.JAPANESE);
        assertEquals(MAPPER.valueToTree(sprite), MAPPER.valueToTree(restored));
        restored.getParts().get(0).setImage(77);
        BfeSpriteData edited = BfeSpriteData.parse(restored.toBytes(), Bfe.JAPANESE);
        assertEquals(77, edited.getParts().get(0).getImage());
        edited.getParts().get(0).setImage(80);
        assertThrows(IllegalArgumentException.class, () -> edited.validate(index));
    }

    @Test
    void pcGr2PreservesPixelsAndPaletteAndAllowsAnEdit() throws IOException {
        for (String file : new String[]{"pc/grp/hell_Menu03.grp", "pc/grp/Font.grp"}) {
            byte[] data = bytes(file);
            BfeGrp grp = json(BfeGrp.parse(data, Bfe.JAPANESE), BfeGrp.class);
            assertArrayEquals(data, grp.toBytes());
            assertEquals(file.contains("Font") ? 24 : 8, grp.getBitsPerPixel());
            grp.getPixels()[15] ^= 0x7f;
            BfeGrp restored = BfeGrp.parse(grp.toBytes(), Bfe.JAPANESE);
            assertArrayEquals(grp.getPixels(), restored.getPixels());
            assertArrayEquals(grp.getPalette(), restored.getPalette());
            grp.setWidth(0);
            assertThrows(IllegalArgumentException.class, grp::toBytes);
        }
    }

    @Test
    void rejectsTruncatedMrgAndCorruptBackReferences() throws IOException {
        byte[] grp = bytes("ps2/grp/4336-TOORU001.GRP");
        grp[8] = 127;
        assertThrows(IllegalArgumentException.class, () -> BfeGrp.parse(grp, Bfe.JAPANESE));
        byte[] sprite = bytes("ps2/spr/TOORU.MZX");
        sprite[8] = 1;
        assertThrows(IllegalArgumentException.class, () -> BfeSpriteData.parse(sprite, Bfe.JAPANESE));
    }

    @Test
    void sameNamePs2SheetsKeepTheirOwnTileLayoutAndCanBeRepacked() throws IOException {
        for (int id : new int[]{4336, 4337}) {
            BfeGrp parsed = BfeGrp.parse(bytes("ps2/grp/" + id + "-TOORU001.GRP"), Bfe.JAPANESE);
            BfeGrp grp = json(parsed, BfeGrp.class);
            assertEquals(id == 4336 ? 640 : 320, grp.getWidth());
            assertEquals(2400, grp.getHeight());
            assertEquals(id == 4336 ? 95 : 57, grp.getTiles().size());
            assertEquals(6144, grp.getTiles().get(0).length);
            assertEquals(MAPPER.valueToTree(parsed), MAPPER.valueToTree(BfeGrp.parse(grp.toBytes(), Bfe.JAPANESE)));
            grp.getTiles().get(0)[7] = 62;
            BfeGrp changed = BfeGrp.parse(grp.toBytes(), Bfe.JAPANESE);
            assertEquals(62, changed.getTiles().get(0)[7]);
        }
    }
}
