package com.giga.nexas.transfer.bfe2bsdx;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.menu.QuickExitPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuickExitPluginTest {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx/dat");

    private static Dat read(Path file) throws IOException {
        return (Dat) new BsdxBinService().parse(file.toString(), "windows-31j").getData();
    }

    @Test
    void keepsOverKillerAndEveryOriginalIdWithOneFreeOption(@TempDir Path temp) throws Exception {
        QuickExitPlugin.install(temp);
        var original = read(BASE.resolve("PlugIn.dat")).getData();
        var rows = read(temp.resolve("PlugIn.dat")).getData();
        assertEquals(307, rows.size());
        assertEquals(original, rows.subList(0, 306));
        assertEquals("オーバーキラー", rows.get(36).get(6));
        assertEquals(List.of(1, 1, 1, 1, 1, 0, "自機の早期退場"), rows.get(306).subList(0, 7));
        var order = new ArrayList<>(read(temp.resolve("PlugInList.dat")).getData());
        assertEquals(List.of(36), order.get(36));
        assertEquals(List.of(306), order.remove(37));
        assertEquals(read(BASE.resolve("PlugInList.dat")).getData(), order);
        assertFalse(Files.exists(temp.resolve("BQPlugInList.dat")));
        var icon = ImageIO.read(temp.resolve("【自機の早期退場】.png").toFile());
        assertEquals(80, icon.getWidth());
        assertEquals(60, icon.getHeight());
        assertEquals(2, rows.get(306).get(7).toString().split("@n").length);
        assertThrows(IOException.class, () -> QuickExitPlugin.install(temp));
    }
}
