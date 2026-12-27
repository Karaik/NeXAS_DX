package com.giga.nexas.controller.support;

import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** 只打包 mod 根目录的平铺资源，输出到 mod/pac。 */
public class HellModPackService {
    private static final PacPackRunner VERIFIED_PACK = (folder, mode) -> PacDeliveryVerifier.pack(Path.of(folder), mode);
    private PacPackRunner packRunner = VERIFIED_PACK;

    public Path packModDirectory(Path modDirectory, String outputPacFileName, String compressMode) {
        if (modDirectory == null || !Files.isDirectory(modDirectory, NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Expected a mod directory: " + modDirectory);
        }
        if (outputPacFileName == null || outputPacFileName.length() <= 4
                || !outputPacFileName.toLowerCase(Locale.ROOT).endsWith(".pac")
                || outputPacFileName.contains("/") || outputPacFileName.contains("\\")
                || outputPacFileName.contains(":")) {
            throw new IllegalArgumentException("Expected a single .pac file name.");
        }
        Path mod = modDirectory.toAbsolutePath().normalize();
        Path output = mod.resolve("pac");
        try {
            Files.createDirectories(output);
            try (var write = new HellOverlayWrite(output)) {
                Path input = Files.createDirectory(write.stage("files"));
                copyPackableFlatFiles(mod, input);
                // 原生打包和逐项读回均成功后才替换旧包。工具文件及 .pacNew 留在本轮工作目录内。
                packRunner.pack(input.toString(), compressMode);
                Files.move(write.stage("files.pacNew"), write.stage(outputPacFileName));
                write.publish(outputPacFileName);
            }
            return output.resolve(outputPacFileName);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to pack " + outputPacFileName + ": " + ex.getMessage(), ex);
        }
    }

    public void setPackRunnerForTest(PacPackRunner packRunner) {
        this.packRunner = packRunner == null ? VERIFIED_PACK : packRunner;
    }

    private void copyPackableFlatFiles(Path mod, Path input) throws IOException {
        boolean copied = false;
        try (var files = Files.list(mod)) {
            for (Path file : files.filter(f -> Files.isRegularFile(f, NOFOLLOW_LINKS)).toList()) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".pac") || name.endsWith(".pacnew") || name.endsWith(".tmp")
                        || (name.startsWith(".nexas-script-") && name.endsWith(".bin"))) continue;
                HellOverlayWrite.copyContents(file, input.resolve(file.getFileName()));
                copied = true;
            }
        }
        if (!copied) throw new IOException("No files to pack in " + mod);
    }

    @FunctionalInterface
    public interface PacPackRunner {
        String pack(String folderPath, String compressMode) throws IOException;
    }
}
