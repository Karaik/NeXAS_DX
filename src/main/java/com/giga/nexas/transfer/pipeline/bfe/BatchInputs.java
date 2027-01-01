package com.giga.nexas.transfer.pipeline.bfe;

import com.giga.nexas.transfer.bfe2bsdx.batch.BfeBatchBuilder;
import com.giga.nexas.transfer.bfe2bsdx.tooru.SouBaseline;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 只从本机授权素材读取，限定外部转换器的临时目录、输入和交付位置。 */
final class BatchInputs {
    static final Path PS2 = Path.of("src/main/resources/game/bfe/ps2");

    private BatchInputs() {}

    static Path media() {
        return Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
    }

    static Path bosses(Path root, Path run) throws Exception {
        Path boss = run.resolve("boss");
        prepare(root, new ProcessBuilder("python", "-B", "tools/bfe_source/leviathan_boss.py",
                "--output", boss.toString(), "--media", media().toString()));
        return boss;
    }

    static BfeBatchBuilder.Result neko(Path root, BatchHandoff previous, Path output) throws Exception {
        var assets = BatchHandoff.tooruAssets(SouBaseline.receipt(), root.resolve("target/bfe-playable-builds"));
        var command = new ProcessBuilder("python", "-B", "tools/bfe_source/neko_bundle.py",
                "--tooru", assets.toString(), "--eight", previous.assets().toString());
        if (Boolean.getBoolean("mod.rebuildAssets")) command.command().add("--rebuild-assets");
        prepare(root, command);
        var mods = new ProcessBuilder("python", "-B", "tools/bfe_source/mech_mods.py",
                "--eight", previous.assets().toString());
        if (Boolean.getBoolean("mod.rebuildAssets")) mods.command().add("--rebuild-assets");
        prepare(root, mods);

        // 战役资源属于本批次，与可复用的 PS2 转换素材分开。
        Path campaign = output.resolveSibling("nightmare-input");
        Path bhe = Path.of(System.getProperty("bhe.staticResourceRoot", media().resolveSibling("bhe_resources").toString()));
        prepare(root, new ProcessBuilder("python", "-B", "tools/bfe_delivery/nightmare_assets.py",
                "--resources", bhe.toString(), "--out", campaign.toString()));
        return BfeBatchBuilder.buildNeko(previous.assets(), previous.source(),
                root.resolve("target/bfe-neko-input").toRealPath(), output, assets);
    }

    private static void prepare(Path root, ProcessBuilder command) throws IOException, InterruptedException {
        var temp = root.resolve("target/bhe-tmp");
        if (!Files.isDirectory(temp) || !temp.toRealPath().equals(temp)) {
            throw new IOException("Missing repository temporary directory " + temp);
        }
        for (String key : List.of("TEMP", "TMP", "TMPDIR")) {
            command.environment().put(key, temp.toString());
        }
        command.environment().put("PYTHONIOENCODING", "utf-8");
        command.redirectErrorStream(true);
        var python = command.start();
        try (var log = python.inputReader(StandardCharsets.UTF_8)) {
            log.lines().forEach(System.out::println);
        }
        int status = python.waitFor();
        if (status != 0) throw new IOException(command.command().get(2) + " exited with " + status);
    }
}
