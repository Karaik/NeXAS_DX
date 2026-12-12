package com.giga.nexas.bfe;

import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.dto.bfe.BfeSpriteData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BfeTrioSpriteTest {
    private static BfeSpriteData example() throws IOException {
        Path path = Path.of("src/main/resources/game/bfe/ps2/spr/TOORU.MZX");
        return BfeSpriteData.parse(Files.readAllBytes(path), Bfe.JAPANESE);
    }

    @Test
    void acceptsCommonBasenamesButRejectsMixedOrReorderedDirectories() throws IOException {
        BfeSpriteData sprite = example();
        String old = sprite.getFileList();
        for (String base : new String[]{"genha", "yagisawa", "yagisawa_mogi", "bachelor", "bachelor_boss", "effect"}) {
            sprite.setFileList(old.replace("tooru", base));
            BfeSpriteData parsed = BfeSpriteData.parse(sprite.toBytes(), Bfe.JAPANESE);
            assertEquals(sprite.getFileList(), parsed.getFileList());
        }
        for (String invalid : new String[]{old.replaceFirst("tooru", "genha"), old.replace(".dat", ".hit"),
                old.replace("tooru", "../tooru"), old.stripTrailing(), old + "other.dat\r\n"}) {
            sprite.setFileList(invalid);
            assertThrows(IllegalArgumentException.class, sprite::toBytes);
        }
    }

    @Test
    void resolvesSparseAndDenseHitSlotsAndDetectsBrokenHitCounts() throws IOException {
        BfeSpriteData sprite = example();
        BfeSpriteData.Frame first = sprite.getFrames().get(0);
        assertEquals(5, first.hitCount());
        for (int i = 0; i < first.hitCount(); i++) {
            assertEquals(new int[]{0, 4, 13, 14, 15}[i], first.hitSlot(i));
        }
        assertEquals(1, sprite.getFrames().get(5).flip());
        BfeSpriteData.Frame dense = sprite.getFrames().get(1153);
        assertEquals(18, dense.hitCount());
        assertEquals(17, dense.hitSlot(17));
        assertThrows(IndexOutOfBoundsException.class, () -> dense.hitSlot(18));
        sprite.getHitRectangles().remove(0);
        assertThrows(IllegalArgumentException.class, sprite::toBytes);
    }
}
