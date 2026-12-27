package com.giga.nexas.bsdx;

import com.giga.nexas.controller.support.HellModPackService;
import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hell mod 打包服务的回归测试。
 *
 * <p>这组测试验证当前编辑器复用的 pac 打包逻辑：
 * `mod` 目录通过 `PacUtil.pack(...)` 生成 `.pacNew`，
 * 验证后再替换 `mod/pac/Update4.pac`。
 */
class HellModPackServiceTest {

    /**
     * 验证打包结果最终会落到 `mod/pac/Update4.pac`，
     * 并且 pac 内容 staging 只收 `mod` 根目录下的平铺非 `.pac` 文件。
     */
    @Test
    void packModDirectoryBuildsFlatStagingAndMovesPacIntoModPacFolder() throws Exception {
        Path root = Files.createTempDirectory("hell-mod-pack");
        try {
            Path mod = Files.createDirectories(root.resolve("mod"));
            Files.writeString(mod.resolve("Hell100.bin"), "data");
            Files.writeString(mod.resolve("HellConfig.dat"), "config");
            Files.writeString(mod.resolve("Update4.pac"), "old");
            Files.createDirectories(mod.resolve("pac"));
            Files.writeString(mod.resolve("pac").resolve("stale.bin"), "stale");
            Files.createDirectories(mod.resolve("nested"));
            Files.writeString(mod.resolve("nested").resolve("nested.dat"), "nested");

            HellModPackService service = new HellModPackService();
            service.setPackRunnerForTest((folderPath, compressMode) -> {
                Path sourceFolder = Path.of(folderPath);
                Assertions.assertTrue(Files.exists(sourceFolder.resolve("Hell100.bin")));
                Assertions.assertTrue(Files.exists(sourceFolder.resolve("HellConfig.dat")));
                Assertions.assertFalse(Files.exists(sourceFolder.resolve("Update4.pac")));
                Assertions.assertFalse(Files.exists(sourceFolder.resolve("nested.dat")));
                Assertions.assertFalse(Files.exists(sourceFolder.resolve("stale.bin")));
                Path pacNew = sourceFolder.resolveSibling(sourceFolder.getFileName().toString() + ".pacNew");
                Files.writeString(pacNew, "packed-" + compressMode);
                return "ok";
            });

            Path outputPac = service.packModDirectory(mod, "Update4.pac", "4");

            Assertions.assertEquals(mod.resolve("pac").resolve("Update4.pac").toAbsolutePath().normalize(), outputPac.toAbsolutePath().normalize());
            Assertions.assertTrue(Files.exists(outputPac));
            Assertions.assertEquals("packed-4", Files.readString(outputPac));
            Assertions.assertEquals("old", Files.readString(mod.resolve("Update4.pac")));
        } finally {
            deleteRecursively(root);
        }
    }

    @Test
    void failedOrEmptyPackNeverReplacesThePreviousArchive(@TempDir Path root) throws Exception {
        Path mod = Files.createDirectories(root.resolve("mod"));
        Path output = Files.createDirectories(mod.resolve("pac")).resolve("Update4.pac");
        Files.writeString(output, "known good");
        Files.writeString(mod.resolve("Hell.bin"), "source");
        var service = new HellModPackService();
        for (boolean fail : new boolean[]{true, false}) {
            service.setPackRunnerForTest((folder, compression) -> {
                Files.write(Path.of(folder + ".pacNew"), new byte[0]);
                if (fail) throw new java.io.IOException("packing failed");
                return "ok";
            });
            Assertions.assertThrows(IllegalStateException.class, () -> service.packModDirectory(mod, "Update4.pac", "4"));
            Assertions.assertEquals("known good", Files.readString(output));
            try (var entries = Files.list(output.getParent())) {
                Assertions.assertEquals(java.util.List.of(output), entries.toList());
            }
        }
    }

    @Test
    void rejectsPathsOutsideThePacFolder(@TempDir Path root) throws Exception {
        var mod = Files.createDirectory(root.resolve("mod"));
        Files.writeString(mod.resolve("Hell.bin"), "source");
        var service = new HellModPackService();
        service.setPackRunnerForTest((folder, compression) -> {
            Files.writeString(Path.of(folder + ".pacNew"), "unwanted");
            return "ok";
        });
        Assertions.assertThrows(IllegalArgumentException.class, () -> service.packModDirectory(mod, "../outside.pac", "4"));
        Assertions.assertFalse(Files.exists(mod.resolve("outside.pac")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void nativePackRoundTripsFlatResourcesAndCleansPrivateTools(@TempDir Path root) throws Exception {
        Path mod = Files.createDirectory(root.resolve("mod"));
        Path previous = Files.createDirectory(mod.resolve("pac")).resolve("Update4.pac");
        Files.writeString(previous, "old");
        Files.writeString(mod.resolve("stale.PACNEW"), "skip");
        Files.writeString(mod.resolve("writing.tmp"), "skip");
        Files.writeString(mod.resolve(".nexas-script-42.bin"), "skip");
        Path table = Files.writeString(mod.resolve("HellConfig.dat"), "test table".repeat(300));
        Path script = Files.write(mod.resolve("Hell001.bin"), new byte[]{5, 0, 3});
        var service = new HellModPackService();
        Path archive = service.packModDirectory(mod, "Update4.pac", "4");
        Assertions.assertEquals(previous, archive);
        try (var outputs = Files.list(archive.getParent())) {
            Assertions.assertEquals(java.util.List.of(archive), outputs.toList());
        }
        PacUtil.unpack(archive.toString(), root);
        Path extracted = archive.resolveSibling("Update4");
        try (var files = Files.list(extracted)) {
            Assertions.assertEquals(2, files.count());
        }
        Assertions.assertEquals(-1, Files.mismatch(table, extracted.resolve(table.getFileName())));
        Assertions.assertEquals(-1, Files.mismatch(script, extracted.resolve(script.getFileName())));
    }

    @Test
    void emptyOverlayDoesNotReplaceAnyOutput(@TempDir Path root) throws Exception {
        Path mod = Files.createDirectory(root.resolve("mod"));
        Path archive = Files.createDirectory(mod.resolve("pac")).resolve("Update4.pac");
        Files.writeString(archive, "old");
        var service = new HellModPackService();
        service.setPackRunnerForTest((folder, compression) -> Assertions.fail("Should not pack an empty directory"));
        Assertions.assertThrows(IllegalStateException.class, () -> service.packModDirectory(mod, "Update4.pac", "4"));
        Assertions.assertEquals("old", Files.readString(archive));
    }

    private void deleteRecursively(Path root) throws Exception {
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
