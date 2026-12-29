package com.giga.nexas.transfer.bfe2bsdx.campaign;

import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class BlackSoraSpriteTest {
    private static final Path STOCK = Path.of("src/main/resources/game/bsdx/spm");

    private static Map<String, Spm.SPMChipData> atlas(Spm spm) {
        var chips = new LinkedHashMap<String, Spm.SPMChipData>();
        for (int page = 0; page < spm.getPageData().size(); page++) {
            var row = spm.getPageData().get(page).getChipData();
            for (int chip = 0; chip < row.size(); chip++) {
                if (row.get(chip).getImageNo() == 42) chips.put(page + "/" + chip, row.get(chip));
            }
        }
        return chips;
    }

    @Test void onlyRedirectTheMatchedSharedAtlas(@TempDir Path temp) throws Exception {
        byte[] black = Files.readAllBytes(STOCK.resolve(BlackSoraSprite.FILE));
        var parser = new SpmParser();
        var sora = parser.parse(Files.readAllBytes(STOCK.resolve("sora.spm")), "sora.spm", "windows-31j");
        var before = parser.parse(black, BlackSoraSprite.FILE, "windows-31j");
        assertEquals("sora_032_0002.png", before.getImageData().get(42).getImageName());
        var chips = atlas(before);
        assertEquals(15, chips.size());
        assertEquals(atlas(sora), chips);
        var rect = chips.get("1776/1").getSrcRect();
        assertEquals(List.of(185, 95, 199, 127),
                List.of(rect.getLeft(), rect.getTop(), rect.getRight(), rect.getBottom()));
        BlackSoraSprite.install(temp);
        byte[] fixed = Files.readAllBytes(temp.resolve(BlackSoraSprite.FILE));
        assertEquals(black.length, fixed.length);
        assertEquals(2, IntStream.range(0, black.length).filter(i -> fixed[i] != black[i]).count());
        var after = parser.parse(fixed, BlackSoraSprite.FILE, "windows-31j");
        assertEquals("sora_033_0001.png", after.getImageData().get(42).getImageName());
        assertEquals(sora.getImageData().get(42), after.getImageData().get(42));
        assertEquals(before.getPageData(), after.getPageData());
        assertEquals(before.getAnimData(), after.getAnimData());
        assertThrows(IOException.class, () -> BlackSoraSprite.install(temp));
        assertThrows(IOException.class, () -> BlackSoraSprite.redirect(fixed));
        assertThrows(IOException.class, () -> BlackSoraSprite.redirect(new byte[8]));
    }
}
