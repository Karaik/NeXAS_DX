package com.giga.nexas.bsdx;

import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * `root + mod` 覆盖会话的回归测试。
 */
class BsdxOverlayResourceSessionTest {

    @Test
    void writableCopiesStayFlatAndNeverReplaceAnUnindexedMod(@org.junit.jupiter.api.io.TempDir Path root)
            throws Exception {
        Path input = Files.writeString(root.resolve("Intro.bin"), "original");
        var session = BsdxOverlayResourceSession.open(root);
        var mod = session.getModDirectory();
        var late = Files.writeString(mod.resolve("New.bin"), "external edit");
        Assertions.assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> session.copyIntoMod("Intro.bin", "New.bin"));
        Assertions.assertEquals("external edit", Files.readString(late));
        for (String invalid : java.util.List.of("nested/Intro.bin", ".", "..", "  ", "x:tag")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> session.copyIntoMod("Intro.bin", invalid));
        }
        Assertions.assertEquals("original", Files.readString(input));
        Path result = session.copyIntoMod("Intro.bin", "Copy.bin");
        Assertions.assertEquals(-1, Files.mismatch(input, result));
        Assertions.assertEquals(result, session.resolveReadPath("COPY.BIN").orElseThrow());
        Assertions.assertThrows(java.io.IOException.class, () -> BsdxOverlayResourceSession.open(root.resolve("missing")));
        Assertions.assertFalse(Files.exists(root.resolve("missing")));
    }

    /**
     * 验证读取优先级与可写路径策略：
     * 读取优先命中 `mod`，写入始终落到 `mod`。
     */
    @Test
    void modLayerOverridesRootAndBecomesWritableTarget() throws Exception {
        Path root = Files.createTempDirectory("bsdx-overlay-root");
        try {
            Files.writeString(root.resolve("Hell.bin"), "root", StandardCharsets.UTF_8);

            BsdxOverlayResourceSession session = BsdxOverlayResourceSession.open(root);
            Assertions.assertEquals(root.resolve("Hell.bin").toAbsolutePath().normalize(), session.resolveReadPath("Hell.bin").orElseThrow());

            Path writable = session.prepareWritablePath("Hell.bin");
            Assertions.assertTrue(writable.startsWith(root.resolve("mod")));
            Assertions.assertTrue(Files.exists(writable));

            Files.writeString(writable, "mod", StandardCharsets.UTF_8);
            BsdxOverlayResourceSession refreshed = session.refresh();
            Assertions.assertTrue(refreshed.isOverridden("Hell.bin"));
            Assertions.assertEquals(writable.toAbsolutePath().normalize(), refreshed.resolveReadPath("Hell.bin").orElseThrow());
        } finally {
            try (var files = Files.walk(root)) {
                for (var path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    /**
     * 验证 `mod` 覆盖规则对所有平铺文件生效，不只针对 `bin`。
     */
    @Test
    void modLayerOverridesNonBinFilesToo() throws Exception {
        Path root = Files.createTempDirectory("bsdx-overlay-root-all-files");
        try {
            Files.writeString(root.resolve("HellConfig.dat"), "root-dat", StandardCharsets.UTF_8);
            Path modDir = Files.createDirectories(root.resolve("mod"));
            Files.writeString(modDir.resolve("HellConfig.dat"), "mod-dat", StandardCharsets.UTF_8);

            BsdxOverlayResourceSession session = BsdxOverlayResourceSession.open(root);

            Assertions.assertTrue(session.isOverridden("HellConfig.dat"));
            Assertions.assertEquals(
                    modDir.resolve("HellConfig.dat").toAbsolutePath().normalize(),
                    session.resolveReadPath("HellConfig.dat").orElseThrow()
            );
        } finally {
            try (var files = Files.walk(root)) {
                for (var path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
