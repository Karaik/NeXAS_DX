package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiImportedAssetSet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * 一次串行移植共用的平铺资源目录。只在受管构建的新目录中创建，首次复制 JINKI，
 * 此后直接在同一份资源上叠加下一名角色。单独运行某个角色时仍输出独立副本。
 */
public final class BheAssetWorkspace {
    private final Path directory;
    private final BaselineAssetComparison originals = new BaselineAssetComparison(new BsdxBinService());
    private boolean started;

    private BheAssetWorkspace(Path directory) {
        this.directory = directory;
    }

    public static BheAssetWorkspace create(Path directory) throws IOException {
        return new BheAssetWorkspace(Files.createDirectory(directory).toAbsolutePath().normalize());
    }

    public static BaselineAssetComparison originals(TsukuyomiGraftRequest request, BsdxBinService service) {
        return request != null && request.getWorkspace() != null
                ? request.getWorkspace().originals : new BaselineAssetComparison(service);
    }

    public static Path prepare(TsukuyomiGraftRequest request, TsukuyomiImportedAssetSet assets,
                               Path standaloneDirectory) throws IOException {
        var workspace = request.getWorkspace();
        Path source = request.getJinkiGeneratedAssetDir();
        if (source != null) source = source.toAbsolutePath().normalize();
        Path output = workspace == null ? Files.createDirectories(standaloneDirectory) : workspace.directory;
        // 续跑时已先把上一份快照恢复到了这次新建的目录。
        boolean reuse = workspace != null && (workspace.started || output.equals(source));
        if (reuse && (!output.equals(source) || !Files.isDirectory(output) || !output.toRealPath().equals(output))) {
            throw new IOException("上一阶段资源不属于本次串行构建: " + source);
        }
        assets.setOutputRootDir(output);
        if (source != null && Files.isDirectory(source)) {
            // 重新登记实际存在的资源，保留前一轮菜单处理和客制步骤直接写出的文件。
            try (var files = Files.walk(source)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String name = file.getFileName().toString();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".pac") || lower.endsWith(".exe")) continue;
                    Path dest = output.resolve(name);
                    if (!reuse) Files.copy(file, dest, StandardCopyOption.REPLACE_EXISTING);
                    register(assets, dest, lower);
                }
            }
        }
        if (workspace != null) workspace.started = true;
        return output;
    }

    private static void register(TsukuyomiImportedAssetSet assets, Path file, String name) {
        if (name.endsWith(".png")) assets.getCopiedImageFiles().add(file);
        else if (name.endsWith(".ogg") || name.endsWith(".wav")) assets.getCopiedAudioFiles().add(file);
        else if (name.endsWith(".spm")) assets.getCopiedSpmFiles().add(file);
        else if (name.endsWith(".mek")) assets.getGeneratedMekFiles().add(file);
        else if (name.endsWith(".waz")) assets.getGeneratedWazFiles().add(file);
        else if (name.endsWith(".dat")) assets.getGeneratedDatFiles().add(file);
        else if (name.endsWith(".grp")) assets.getGeneratedGrpFiles().add(file);
    }
}
