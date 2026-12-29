package com.giga.nexas.transfer.bfe2bsdx.menu.plugins;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuickExitPluginTest {
    private static final Path BASE = Path.of("src/main/resources/game/bsdx/dat");
    @TempDir Path temp;
    private List<List<Object>> rows;
    private List<Integer> order;

    private static Dat read(Path file) throws IOException {
        return (Dat) new BsdxBinService().parse(file.toString(), "windows-31j").getData();
    }

    private static List<Integer> order(Path dir) throws IOException {
        return read(dir.resolve("PlugInList.dat")).getData().stream().map(row -> (Integer) row.get(0)).toList();
    }

    @BeforeEach
    void build() throws IOException {
        BattlePlugins.install(temp);
        rows = read(temp.resolve("PlugIn.dat")).getData();
        order = order(temp);
    }

    @Test
    void stockRowsAndSaveIdsRemainUntouched() throws IOException {
        var original = read(BASE.resolve("PlugIn.dat")).getData();
        assertEquals(315, rows.size());
        assertEquals(original, rows.subList(0, 306));
        assertEquals("オーバーキラー", rows.get(36).get(6));
        assertEquals(List.of(1, 1, 1, 1, 1, 0, "自機の早期退場"), rows.get(306).subList(0, 7));
        assertEquals(2, rows.get(306).get(7).toString().split("@n").length);
        assertEquals(311, order.size());
        assertEquals(order.size(), new HashSet<>(order).size());
        assertEquals(order(BASE), order.stream().filter(id -> id < 306).toList());
        assertFalse(Files.exists(temp.resolve("BQPlugInList.dat")));
        assertThrows(IOException.class, () -> BattlePlugins.install(temp));
    }

    @Test
    void paidItemsBecomeChildrenOfTheirActualNativeParent() {
        assertSequence(12, 13, 14, 15, 309, 310, 16);
        assertSequence(20, 21, 22, 23, 24, 307, 308, 25);
        assertSequence(36, 306, 37);
        for (int id = 307; id <= 310; id++) {
            var item = rows.get(id);
            int price = id % 2 == 1 ? 500 : 1000;
            assertEquals(List.of(3, 1, 0, 0, 0, price), item.subList(0, 6));
            assertTrue(item.get(7).toString().contains(price + "コイン"));
            assertEquals(id <= 308 ? 20 : 12, parent(id));
            assertFalse(Files.exists(temp.resolve("【" + item.get(6) + "】.png")));
        }
    }

    @Test
    void freeDistanceGroupIsExclusiveAndAirTrackingHasItsOwnSwitch() {
        assertSequence(42, 43, 44, 45, 311, 312, 313, 314, 46);
        assertEquals(2, rows.get(311).get(0));
        assertEquals(311, parent(312));
        assertEquals(311, parent(313));
        assertEquals(1, rows.get(314).get(0));
        for (int id = 311; id <= 314; id++) {
            assertEquals(List.of(1, 0, 0), rows.get(id).subList(3, 6));
        }
    }

    @Test
    void parentAndChildCaptionImagesAreActualGameArt() throws IOException {
        Path system = Path.of(System.getProperty("bsdx.systemPac", "src/main/resources/bsdx_game/System.pac"));
        var archive = Files.isRegularFile(system) ? PacIndex.open(system) : null;
        for (var item : BattlePlugin.values()) {
            int id = item.id();
            String file = "【" + rows.get(id).get(6) + "】.png";
            if (item.type() == 3) file = "【" + rows.get(parent(id)).get(6) + "】" + file;
            byte[] expected = archive == null ? Files.readAllBytes(Path.of(System.getProperty("bsdx.staticResourceRoot",
                    "D:/BDY/NeXAS_Resources/bsdx_resources")).resolve(item.sourceImage())) : archive.read(item.sourceImage());
            byte[] actual = Files.readAllBytes(temp.resolve(file));
            assertArrayEquals(expected, actual, file);
            try (var stream = new ByteArrayInputStream(actual)) {
                var image = ImageIO.read(stream);
                assertEquals(item.type() == 3 ? 64 : 80, image.getWidth());
                assertEquals(item.type() == 3 ? 48 : 60, image.getHeight());
            }
        }
    }

    private int parent(int id) {
        int position = order.indexOf(id);
        while (rows.get(order.get(position)).get(0).equals(3)) position--;
        return order.get(position);
    }

    private void assertSequence(Integer... ids) {
        int start = order.indexOf(ids[0]);
        assertEquals(List.of(ids), order.subList(start, start + ids.length));
    }
}
