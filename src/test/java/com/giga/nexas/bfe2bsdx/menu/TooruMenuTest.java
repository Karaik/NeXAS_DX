package com.giga.nexas.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.menu.TooruMenu;
import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TooruMenuTest {
    private static final Path IMAGES = Path.of("D:/BDY/NeXAS_Resources/bfe_resources/image");
    private static final List<String> TABLES = List.of("Meka.dat", "WeaponEquip.dat", "SelectMekaMenu.dat",
            "MekaPilot.dat", "MekaPilot.spm", "SelectMekaMenuMeka.spm");
    private static final BsdxBinService SERVICE = new BsdxBinService();

    private static Dat dat(Path folder, String name) throws IOException {
        return (Dat) SERVICE.parse(folder.resolve(name + ".dat").toString(), "windows-31j").getData();
    }

    private static Spm spm(Path folder, String name) throws IOException {
        return (Spm) SERVICE.parse(folder.resolve(name + ".spm").toString(), "windows-31j").getData();
    }

    private static String image(Spm spm, int anim, int pattern) {
        int page = spm.getAnimData().get(anim).getPatData().get(pattern).getPageNo().get(0);
        int image = spm.getPageData().get(page).getChipData().get(0).getImageNo();
        return spm.getImageData().get(image).getImageName();
    }

    @Test
    void mergesIntoIndependentTablesAndRerunsWithoutDuplicatingRows(@TempDir Path temp) throws IOException {
        Path baseline = Files.createDirectory(temp.resolve("baseline"));
        for (String file : TABLES) {
            Path root = Path.of("src/main/resources/game/bsdx", file.endsWith(".spm") ? "spm" : "dat");
            Path input = Path.of(System.getProperty("bfe.menu.baseline", root.toString())).resolve(file);
            Files.copy(input, baseline.resolve(file));
        }
        Path donor = temp.resolve("Update3");
        Path archive = Path.of("D:/Code/BsdxMechMods/release/v1.1.0/Update3.pac");
        Files.copy(archive, temp.resolve("Update3.pac"));
        PacUtil.unpack(temp.resolve("Update3.pac").toString(), temp);
        Path output = temp.resolve("output");
        TooruMenu.apply(baseline, donor, IMAGES, output);
        var menu = spm(output, "SelectMekaMenuMeka");
        var oldMenu = spm(baseline, "SelectMekaMenuMeka");
        int animation = oldMenu.getNumAnimData();
        assertEquals(animation + 1, menu.getNumAnimData());
        assertEquals(oldMenu.getAnimData(), menu.getAnimData().subList(0, animation));
        assertEquals(oldMenu.getPageData(), menu.getPageData().subList(0, oldMenu.getNumPageData()));
        assertEquals(oldMenu.getImageData(), menu.getImageData().subList(0, oldMenu.getNumImageData()));
        assertEquals("s_tooru_1.png", image(menu, animation, 0));
        assertEquals("s_tooru_2.png", image(menu, animation, 1));
        var icon = spm(output, "C_Tooru");
        assertEquals("C_TOORU.png", image(icon, 0, 0));
        assertEquals("C_TOORU.png", image(icon, 1, 0));
        var eyes = spm(output, "G_Tooru");
        assertEquals("MG_Tooru.png", image(eyes, 0, 0));
        assertEquals("SG_Tooru.png", image(eyes, 1, 0));
        assertEquals("M_Tooru.png", image(spm(output, "M_Tooru"), 0, 0));
        for (String file : List.of("C_TOORU.png", "MG_Tooru.png", "SG_Tooru.png", "M_Tooru.png")) {
            assertEquals(-1L, Files.mismatch(IMAGES.resolve(file), output.resolve(file)), file);
        }
        assertEquals(List.of(10, animation, -1), dat(output, "SelectMekaMenu").getData().get(35));
        assertEquals(List.of(10), dat(output, "MekaPilot").getData().get(26));
        assertEquals(List.of(0, 1, 2, 3, 4, 8, 10, 12, 18, 19, 32, 39, 66, 87),
                dat(output, "WeaponEquip").getData().get(10));
        var oldMeka = dat(baseline, "Meka").getData();
        var meka = dat(output, "Meka").getData();
        assertEquals(oldMeka, meka.subList(0, oldMeka.size()));
        assertEquals(List.of(10, 150), meka.get(oldMeka.size()));
        var pilot = spm(output, "MekaPilot");
        assertEquals("TOORU_STAND.png", image(pilot, 26, 0));
        assertEquals("TOORU_MEKA.png", image(pilot, 26, 1));
        for (int pattern = 0; pattern < 2; pattern++) {
            String name = image(pilot, 26, pattern);
            assertEquals(-1L, Files.mismatch(IMAGES.resolve(name), output.resolve(name)));
            int page = pilot.getAnimData().get(26).getPatData().get(pattern).getPageNo().get(0);
            var frame = pilot.getPageData().get(page);
            var chip = frame.getChipData().get(0);
            assertEquals(frame.getPageRect(), chip.getDstRect());
            assertTrue(chip.getChipHeight() >= 400, "portrait should use the full-size artwork");
            assertTrue(chip.getDstRect().getTop() < -400 && chip.getDstRect().getBottom() >= 0);
        }
        var oldPilot = spm(baseline, "MekaPilot");
        for (int i = 0; i < oldPilot.getNumAnimData(); i++) {
            if (i != 26) assertEquals(oldPilot.getAnimData().get(i), pilot.getAnimData().get(i));
        }
        for (String table : List.of("SelectMekaMenu", "MekaPilot", "WeaponEquip")) {
            int replaced = switch (table) {
                case "SelectMekaMenu" -> 35;
                case "MekaPilot" -> 26;
                default -> 10;
            };
            var old = dat(baseline, table).getData();
            var updated = dat(output, table).getData();
            assertEquals(old.size(), updated.size());
            for (int i = 0; i < old.size(); i++) {
                if (i != replaced) assertEquals(old.get(i), updated.get(i));
            }
        }
        Path second = temp.resolve("second");
        TooruMenu.apply(output, donor, IMAGES, second);
        for (String file : TABLES) assertEquals(-1L, Files.mismatch(output.resolve(file), second.resolve(file)), file);
        Path linked = Files.createDirectory(temp.resolve("linked"));
        Files.createLink(linked.resolve("MekaPilot.spm"), baseline.resolve("MekaPilot.spm"));
        assertThrows(IllegalStateException.class, () -> TooruMenu.apply(baseline, donor, IMAGES, linked));
        assertFalse(Files.exists(linked.resolve("Meka.dat")));
        var collision = dat(baseline, "MekaPilot");
        collision.getData().set(26, List.of(55));
        SERVICE.generate(baseline.resolve("MekaPilot.dat").toString(), collision, "windows-31j");
        Path invalid = temp.resolve("invalid");
        assertThrows(IllegalStateException.class, () -> TooruMenu.apply(baseline, donor, IMAGES, invalid));
        assertFalse(Files.exists(invalid.resolve("Meka.dat")));
    }
}
