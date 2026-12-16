package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 只在调用者选择的导出目录生成 05。先从原版重建关卡入口，再合并本地角色资源。 */
public final class StageExporter {
    private StageExporter() {}

    /** 流水线使用与工坊相同的编译器和 AI。散件归本次构建所有，避免从旧试玩包混入已迁移的机体号。 */
    public static void writeCampaign(Path stock, Path actors, StageProject project, Path output) throws IOException {
        var compiler = new HellStageCompiler();
        var stages = project.stages();
        compiler.compileAppended(stock, output, stages);
        var ids = stages.stream().map(HellStage::slot).toList();
        if (!stages.equals(compiler.readBackAppended(stock, output, ids))) {
            throw new IOException("Campaign readback differs from the project");
        }
        for (int id : HellPilotAi.mekaIds()) {
            String name = HellPilotAi.fileName(id);
            byte[] updated = HellPilotAi.patch(id, Files.readAllBytes(actors.resolve(name)));
            Files.write(output.resolve(name), updated, java.nio.file.StandardOpenOption.CREATE_NEW);
        }
    }

    public static Path export(GameLibrary game, StageProject project, Path directory, boolean append) throws IOException {
        var compiler = new HellStageCompiler();
        var rows = project.stages();
        List<String> issues = append ? compiler.validateAppended(rows) : compiler.validate(rows);
        if (!issues.isEmpty()) throw new IllegalArgumentException(String.join("\n", issues));
        validateMapBounds(game, rows);
        Path requested = directory.toAbsolutePath().normalize();
        Path parent = requested;
        while (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) parent = parent.getParent();
        if (parent.toRealPath().startsWith(game.game())) throw new IOException("Choose a folder outside the game directory.");
        Path output = Files.createDirectories(requested).toRealPath();
        if (output.startsWith(game.game())) throw new IOException("Choose a folder outside the game directory.");
        Path destination = output.resolve("05ModBfe.pac");
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) throw new IOException("This folder already contains 05ModBfe.pac. Choose a new folder.");
        Path work = Files.createTempDirectory(output, ".nexas-stage-");
        try {
            var base = original(game, work);
            var loose = work.resolve("05ModBfe");
            if (append) compiler.compileAppended(base, loose, rows);
            else compiler.compile(base, loose, rows);
            var ids = rows.stream().map(HellStage::slot).toList();
            var restored = append ? compiler.readBackAppended(base, loose, ids) : compiler.readBack(base, loose, ids);
            if (!rows.equals(restored)) throw new IOException("The compiled stages differ from the project.");
            for (String name : game.mod().names()) {
                // 不把上一次导出的自定义关卡混进本工程，原版 100 关始终来自 Update.pac。
                String key = name.toLowerCase(Locale.ROOT);
                if (key.equals("hell.bin") || key.equals("hellconfig.dat") || key.matches("hellex[0-9]{3}\\.bin")) continue;
                Path file = loose.resolve(name).normalize();
                if (!file.getParent().equals(loose)) throw new IOException("The pack contains an invalid filename.");
                byte[] data = game.mod().read(name);
                if (key.endsWith(".mek")) {
                    for (int id : HellPilotAi.mekaIds()) {
                        if (key.equals(HellPilotAi.fileName(id))) data = HellPilotAi.patch(id, data);
                    }
                }
                Files.write(file, data, java.nio.file.StandardOpenOption.CREATE_NEW);
            }
            game.mod().verifySource();
            PacDeliveryVerifier.pack(loose, "4");
            return Files.move(work.resolve("05ModBfe.pacNew"), destination);
        } finally {
            release(work);
        }
    }

    // 参数只来自本次 Files.createTempDirectory，删除时不跟随链接。
    static void release(Path work) throws IOException {
        try (var paths = Files.walk(work)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    static Path original(GameLibrary game, Path work) throws IOException {
        var base = work.resolve("original");
        Files.write(Files.createDirectories(base.resolve("bin")).resolve("Hell.bin"), game.update().read("Hell.bin"));
        Files.write(Files.createDirectories(base.resolve("dat")).resolve("HellConfig.dat"), game.update().read("HellConfig.dat"));
        return base;
    }

    static void validateMapBounds(GameLibrary game, List<HellStage> rows) throws IOException {
        for (var stage : rows) {
            var t = game.terrain(game.map(stage.mapId()));
            if (!t.contains(stage.centerX(), stage.centerY() + 400)) {
                throw new IllegalArgumentException("Stage " + stage.slot() + " · Player spawn lies outside the map.");
            }
            for (int i = 0; i < stage.opening().size(); i++) {
                var e = stage.opening().get(i);
                if (!t.contains(stage.centerX() + e.x(), stage.centerY() + e.y())) {
                    throw new IllegalArgumentException("Stage " + stage.slot() + " · Enemy " + (i + 1) + " lies outside the map.");
                }
            }
        }
    }
}
