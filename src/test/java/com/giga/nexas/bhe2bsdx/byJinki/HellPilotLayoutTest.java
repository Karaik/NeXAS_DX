package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuLayoutPolicy;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuSpmImageChainRebuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HellPilotLayoutTest {
    @Test
    void largePortraitsIgnoreOldSlotBoundsAndKeepTheSourcePixels(@TempDir Path temp) throws IOException {
        var io = new BsdxBinService();
        var spm = (Spm) io.parse("src/main/resources/game/bsdx/spm/MekaPilot.spm", "windows-31j").getData();
        var layout = new MenuSpmImageChainRebuilder();
        var images = Path.of(System.getProperty("bhe.staticResourceRoot", "D:/BDY/NeXAS_Resources/bhe_resources"));
        var slots = List.of(40, 41, 30, 39, 31, 42, 33, 24, 32, 25);
        var names = List.of("TSUKUYOMI", "YURI", "FREJA", "NAGI", "MISAKI",
                "NAOTO", "KATOU", "WILHELM", "MOTOKI", "SOU");
        for (int i = 0; i < slots.size(); i++) {
            String name = names.get(i);
            var files = List.of("MOD_001_HELL_" + name + "_001.png", "MOD_001_HELL_MEKA_" + name + "_001.png");
            layout.rebuild(spm, slots.get(i), files, images, MenuLayoutPolicy.valueOf("HELL_" + name));
        }
        var path = temp.resolve("MekaPilot.spm").toString();
        io.generate(path, spm, "windows-31j");
        var result = (Spm) io.parse(path, "windows-31j").getData();
        for (int slot : slots) {
            for (int pageNo : layout.collectAnimPageIndices(result.getAnimData().get(slot))) {
                var page = result.getPageData().get(pageNo);
                var chip = layout.firstChip(page);
                String name = result.getImageData().get(chip.getImageNo()).getImageName();
                var size = layout.readPngSize(images.resolve(name));
                assertEquals(size.width(), chip.getSrcRect().getRight());
                assertEquals(size.height(), chip.getSrcRect().getBottom());
                var box = chip.getDstRect();
                assertEquals(box, page.getPageRect(), name);
                assertTrue(box.getLeft() < 0 && box.getRight() > 0, name);
                assertTrue(box.getTop() < -400 && box.getBottom() >= -30, name);
                assertEquals((double) size.width() / size.height(),
                        (double) (box.getRight() - box.getLeft()) / (box.getBottom() - box.getTop()), 0.005, name);
            }
        }
    }
}
