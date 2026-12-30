package com.giga.nexas.stage.game;

import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MekaGroupGrpParser;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GameCompatibilityTest {
    private static final Path GAME = Path.of("target/bhe-user-playable/game");
    @TempDir Path temp;

    @Test void missingExeStillAllowsReadOnlyInspection() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(GAME);
        var report = GameCompatibility.inspect(temp, library.mod(), library.units());
        assertFalse(report.exportable());
        assertTrue(report.summary().contains("BaldrSky.exe"));
        assertThrows(IOException.class, () -> report.requireExport(101));
        assertEquals(library.mod().contains("bhe_mapB06_HellGate02.map") ? 114 : 112, report.radars());
        assertEquals(report.radars(), report.radarMaps());
        assertEquals(55, report.voiceGroups());
        assertTrue(report.foundClips() < report.registeredClips(), "A lone 05 lacks the BHE and Tooru banks");
        assertFalse(report.replayOption());
        assertFalse(report.paidUpgrades());
        assertFalse(report.combatCamera());
        assertEquals("Legacy", report.replaySettings());
    }

    @Test void actualGameAndIndependentHeaderDrift() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(GAME);
        var report = library.compatibility();
        assertTrue(report.exportable(), report.summary());
        assertEquals(127, report.capacity());
        assertEquals(94, report.players());
        assertEquals(256, report.stageLimit());
        boolean expanded = library.mod().contains("Kou.waz");
        assertEquals(expanded ? 256 : 153, report.weaponSlots());
        if (expanded) {
            for (int va : new int[]{0x4578bb, 0x457b51, 0x607bad, 0x4535f5,
                    0x622fe1, 0x62387b, 0x64c682, 0x614c8c}) {
                byte[] damaged = Files.readAllBytes(GAME.resolve("BaldrSky.exe"));
                damaged[va - 0x400c00 + 1] ^= 0x10;
                Files.write(temp.resolve("BaldrSky.exe"), damaged);
                assertFalse(GameCompatibility.inspect(temp, library.mod(), library.units()).exportable(),
                        Integer.toHexString(va));
            }
        }
        assertTrue(report.quickExit());
        assertEquals(library.mod().contains("【空中の自機追従】.png"), report.combatCamera());
        assertEquals(1029, report.registeredClips());
        assertEquals(report.registeredClips(), report.foundClips());
        if (library.mod().contains("NXBFHELL.ogg")) {
            assertEquals(514, report.mapRecords());
            assertTrue(report.paidUpgrades());
            assertTrue(report.replaySettings().contains("v2"));
            assertTrue(report.warnings().isEmpty(), report.warnings().toString());
            for (int site : new int[]{0x56ffc, 0x62d1c1 - 0x400c00, 0x52519a - 0x400c00, 0x51fc79 - 0x400c00}) {
                byte[] damaged = Files.readAllBytes(GAME.resolve("BaldrSky.exe"));
                damaged[site] ^= 4;
                Files.write(temp.resolve("BaldrSky.exe"), damaged);
                assertFalse(GameCompatibility.inspect(temp, library.mod(), library.units()).exportable());
            }
        } else {
            assertEquals(java.util.List.of("Map statistics need 509 slots. This EXE has 372."), report.warnings());
        }
        report.requireExport(256);
        assertThrows(IOException.class, () -> report.requireExport(257));
        var exe = Files.readAllBytes(GAME.resolve("BaldrSky.exe"));
        for (int site : new int[]{0x1e3f40, 0x56f45, 0x5498b, 0x276427, 0x2ec, 0x492600, 0x14e35c,
                0x552dca - 0x400c00, 0x54ff16 - 0x400c00, 0x7a8d1d - 0x400c00, 0x5528da - 0x400c00,
                0x79add7 - 0x400c00, 0x6ff1d1 - 0x400c00,
                0x6225d2 - 0x400c00}) {
            var damaged = exe.clone();
            damaged[site] ^= 4;
            Files.write(temp.resolve("BaldrSky.exe"), damaged);
            var rejected = GameCompatibility.inspect(temp, library.mod(), library.units());
            assertFalse(rejected.exportable(), "Accepted " + Integer.toHexString(site));
        }
    }

    @Test void activeInstallationsRequireCoreLayersButDoNotWalkMissingSpriteImages() throws Exception {
        assumeTrue(Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(GAME);
        var report = GameCompatibility.inspect(GAME, library.mod(), library.units(), java.util.List.of(library.mod()));
        assertFalse(report.exportable());
        assertTrue(report.summary().contains("Tooru.spm"));
        assertTrue(report.summary().contains("Bomb.waz"));
        var layers = java.util.List.of(library.mod(), PacIndex.open(GAME.resolve("03ModBfe.pac")),
                PacIndex.open(GAME.resolve("02ModBhe.pac")), PacIndex.open(GAME.resolve("01ModBhe.pac")));
        Files.copy(GAME.resolve("BaldrSky.exe"), temp.resolve("BaldrSky.exe"));
        Files.copy(GAME.resolve("Config.pac"), temp.resolve("Config.pac"));
        var partial = GameCompatibility.inspect(temp, library.mod(), library.units(), layers);
        assertFalse(partial.exportable());
        assertTrue(partial.summary().contains("02ModBhe.pac"));
        Files.writeString(temp.resolve("04ModBfe.pac"), "obsolete");
        var extra = GameCompatibility.inspect(temp, library.mod(), library.units(), layers);
        assertTrue(extra.warnings().stream().anyMatch(t -> t.contains("04ModBfe.pac")));
    }

    @Test void replayExtensionAndConfigAreCheckedIndependently() throws Exception {
        // Match the installed PAC to its own EXE, even when a newer menu is still in staging.
        Path image = GAME.resolve("BaldrSky.exe");
        assumeTrue(Files.isRegularFile(image) && Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(GAME);
        var exe = Files.copy(image, temp.resolve("BaldrSky.exe"));
        var report = GameCompatibility.inspect(temp, library.mod(), library.units());
        assertTrue(report.replayOption());
        assertFalse(report.warnings().isEmpty());
        byte[] bad = Files.readAllBytes(exe);
        bad[0x44622e - 0x400c00] ^= 32;
        Files.write(exe, bad);
        assertFalse(GameCompatibility.inspect(temp, library.mod(), library.units()).exportable());
        Files.copy(image, exe, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(temp.resolve("Config.pac"), "unknown");
        assertFalse(GameCompatibility.inspect(temp, library.mod(), library.units()).exportable());
    }

    @Test void assembledNightmarePackMatchesItsExecutableBeforeInstallation() throws Exception {
        Path pointer = Path.of("target/bfe-neko-builds/latest.json");
        assumeTrue(Files.isRegularFile(pointer));
        var receipt = new com.fasterxml.jackson.databind.ObjectMapper().readTree(pointer.toFile());
        var run = Path.of(receipt.required("buildRoot").asText());
        var pac = Path.of("target/bfe-second-tmp/named-delivery").resolve(run.getFileName())
                .resolve("combined/05ModBfe.pac");
        assumeTrue(Files.isRegularFile(pac));
        var mod = PacIndex.open(pac);
        assumeTrue(mod.contains("NXBFHELL.ogg"));
        var meka = (MekaGroupGrp) new MekaGroupGrpParser().parse(
                new BinaryReader(mod.read("MekaGroup.grp"), "windows-31j"));
        var units = meka.getMekaList().stream().map(m -> m.getMekaName()).toList();
        var image = Path.of(receipt.required("exe").asText());
        var report = GameCompatibility.inspect(image.getParent(), mod, units);
        assertTrue(report.exportable(), report.summary());
        assertEquals(256, report.weaponSlots());
        for (int site : new int[]{0x4578bb, 0x457b51, 0x456624, 0x676e7d, 0x622fe1, 0x62387b, 0x64c682, 0x614c8c}) {
            byte[] damaged = Files.readAllBytes(image);
            damaged[site - 0x400c00 + 1] ^= 1;
            Files.write(temp.resolve("BaldrSky.exe"), damaged);
            var rejected = GameCompatibility.inspect(temp, mod, units);
            assertFalse(rejected.exportable(), "Accepted player site " + Integer.toHexString(site));
        }
        assertEquals(514, report.mapRecords());
        assertEquals(114, report.radars());
        assertTrue(report.paidUpgrades());
        assertTrue(report.replaySettings().contains("v2"));
        var menuSize = mod.read("PlugInList.dat").length;
        assertEquals(menuSize == 8 + 311 * 4, report.combatCamera());
        if (report.combatCamera()) {
            for (int site : new int[]{0x45cb4e, 0x446638, 0x446652}) {
                byte[] damaged = Files.readAllBytes(image);
                damaged[site - 0x400c00] ^= 4;
                Files.write(temp.resolve("BaldrSky.exe"), damaged);
                var mismatch = GameCompatibility.inspect(temp, mod, units);
                assertFalse(mismatch.exportable());
                assertFalse(mismatch.combatCamera());
                assertTrue(mismatch.errors().contains("Incomplete combat camera controls"));
            }
            if (Files.isRegularFile(GAME.resolve("BaldrSky.exe"))) {
                var old = GameLibrary.open(GAME);
                if (old.compatibility().weaponSlots() == 153) {
                    var unsafe = GameCompatibility.inspect(GAME, mod, units);
                    assertFalse(unsafe.exportable());
                    assertTrue(unsafe.errors().stream().anyMatch(reason -> reason.contains("153-slot player table")));
                }
                if (old.mod().read("PlugInList.dat").length != menuSize) {
                    assertFalse(GameCompatibility.inspect(GAME, mod, units).exportable());
                    assertFalse(GameCompatibility.inspect(image.getParent(), old.mod(), old.units()).exportable());
                }
            }
        }
    }

    @Test void prior123ReleaseCanUseItsOwnStagesButNeverTheNewPac() throws Exception {
        var path = Path.of("target/bfe-second-tmp/named-delivery");
        assumeTrue(Files.isDirectory(path) && Files.isRegularFile(GAME.resolve("05ModBfe.pac")));
        var current = GameLibrary.open(GAME);
        int checked = 0;
        try (var dirs = Files.list(path)) {
            for (var dir : dirs.toList()) {
                var old = dir.resolve("rollback/game");
                if (!Files.isRegularFile(old.resolve("05ModBfe.pac"))) continue;
                var mod = PacIndex.open(old.resolve("05ModBfe.pac"));
                var meka = (MekaGroupGrp) new MekaGroupGrpParser().parse(
                        new BinaryReader(mod.read("MekaGroup.grp"), "windows-31j"));
                if (meka.getMekaList().size() != 123) continue;
                var units = meka.getMekaList().stream().map(m -> m.getMekaName()).toList();
                var legacy = GameCompatibility.inspect(old, mod, units);
                assertTrue(legacy.exportable(), legacy.summary());
                legacy.requireExport(139);
                assertThrows(IOException.class, () -> legacy.requireExport(140));
                var mixed = GameCompatibility.inspect(old, current.mod(), current.units());
                assertFalse(mixed.exportable(), mixed.summary());
                assertTrue(mixed.summary().contains("123") && mixed.summary().contains("127"), mixed.summary());
                checked++;
            }
        }
        assumeTrue(checked != 0, "Previous 123-unit distribution not installed");
    }
}
