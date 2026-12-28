package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.ai.NightmareRoster;
import com.giga.nexas.stage.compiler.NightmareStages;
import com.giga.nexas.stage.compiler.DxNightmares;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacOverlay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
        if (stages.stream().anyMatch(NightmareStages::usesSpecialAi)) {
            for (int id : NightmareRoster.extraIds()) {
                String name = NightmareRoster.fileName(id);
                Files.write(output.resolve(name), NightmareRoster.patch(id, Files.readAllBytes(actors.resolve(name))),
                        java.nio.file.StandardOpenOption.CREATE_NEW);
            }
        }
    }

    public static Path export(GameLibrary game, StageProject project, Path directory, boolean append) throws IOException {
        var compiler = new HellStageCompiler();
        var rows = project.stages();
        List<String> issues = append ? compiler.validateAppended(rows) : compiler.validate(rows);
        if (!issues.isEmpty()) throw new IllegalArgumentException(String.join("\n", issues));
        if (append && rows.size() > HellStageCompiler.LEGACY_APPENDED_STAGES
                && game.units().size() < BfeRoster.CAPACITY) {
            throw new IllegalArgumentException("Stages after 139 require the matching 127-unit mod and game executable.");
        }
        int lastStage = 100 + (append ? rows.size() : 0);
        game.requireExport(lastStage);
        validateMapBounds(game, rows);
        boolean nightmare = append && rows.stream().anyMatch(NightmareStages::usesSpecialAi);
        if ((nightmare || rows.stream().anyMatch(s -> s.bgm() >= NightmareStages.FIRST_BHE_TRACK))
                && (!game.mod().contains("BGM.dat") || !game.mod().contains("NXBHE30.ogg"))) {
            throw new IOException("Connect the matching NIGHTMARE game for the extended AI and soundtrack.");
        }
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
            var changes = new LinkedHashMap<String, byte[]>();
            try (var scripts = Files.list(loose)) {
                for (Path file : scripts.toList()) changes.put(file.getFileName().toString(), Files.readAllBytes(file));
            }
            // 从原版重新分派。清除上一次工程的子脚本，寄存器、贴图和声音沿用原压缩数据。
            var retired = new HashSet<String>();
            for (String name : game.mod().names()) {
                if (name.toLowerCase(Locale.ROOT).matches("hellex[0-9]{3}\\.bin")) retired.add(name);
            }
            for (int id : HellPilotAi.mekaIds()) {
                String name = HellPilotAi.fileName(id);
                changes.put(name, HellPilotAi.patch(id, game.mod().read(name)));
            }
            if (nightmare) {
                for (int id : NightmareRoster.extraIds()) {
                    String name = NightmareRoster.fileName(id);
                    changes.put(name, NightmareRoster.patch(id, game.mod().read(name)));
                }
            }
            var archive = work.resolve("05ModBfe.pac");
            PacOverlay.write(game.mod(), archive, changes, retired);
            game.requireExport(lastStage);
            return Files.move(archive, destination);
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
        for (String file : DxNightmares.sources()) {
            if (game.update().contains(file)) Files.write(base.resolve("bin").resolve(file), game.update().read(file));
        }
        return base;
    }

    static List<String> validateMapBounds(GameLibrary game, List<HellStage> rows) throws IOException {
        var warnings = new java.util.ArrayList<String>();
        for (var stage : rows) {
            var units = java.util.stream.Stream.concat(stage.opening().stream(),
                    stage.waves().stream().flatMap(w -> w.enemies().stream()));
            if (units.anyMatch(e -> e.mekaId() >= game.units().size())) {
                throw new IllegalArgumentException("Stage " + stage.slot() + " needs a unit missing from this game.");
            }
            var t = game.terrain(game.map(stage.mapId()));
            if (!t.contains(stage.centerX(), stage.centerY() + 400) || t.flag(stage.centerX(), stage.centerY() + 400) < 0) {
                throw new IllegalArgumentException("Stage " + stage.slot() + " · Player spawn lies outside the map.");
            }
            for (int i = 0; i < stage.opening().size(); i++) {
                var e = stage.opening().get(i);
                if (!t.contains(stage.centerX() + e.x(), stage.centerY() + e.y())
                        || t.flag(stage.centerX() + e.x(), stage.centerY() + e.y()) < 0) {
                    throw new IllegalArgumentException("Stage " + stage.slot() + " · Enemy " + (i + 1) + " lies outside the map.");
                }
            }
            String warning = FormationPlacement.warning(t, stage);
            if (!warning.isEmpty()) warnings.add("Slot " + stage.slot() + " · " + warning);
        }
        return List.copyOf(warnings);
    }
}
