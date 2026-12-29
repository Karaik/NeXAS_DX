package com.giga.nexas.bhe2bsdx.byJinki;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.archive.StageExporter;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.bfe2bsdx.batch.BfeBatchBuilder;
import com.giga.nexas.transfer.bfe2bsdx.tooru.SouBaseline;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 从上一阶段的受管回执继续构建。每个入口只写自己的输出目录。 */
public class TestBfeTrioRunner {
    @Test
    void testBuildBfeTrio() throws Exception {
        buildBatch(BfeBatch.TRIO);
    }

    @Test
    void testBuildSecond() throws Exception {
        buildBatch(BfeBatch.SECOND);
    }

    @Test
    void testBuildEight() throws Exception {
        buildBatch(BfeBatch.EIGHT);
    }

    @Test
    void testBuildNeko() throws Exception {
        buildBatch(BfeBatch.NEKO);
    }

    /** 准备独立的 PS2 特典输入。只读上游交接点，所有缓存、临时文件与产物都在 target 内。 */
    private static BfeBatchBuilder.Result buildNeko(Path root, Path baseline, Path exe, Path output) throws Exception {
        var tooru = SouBaseline.receipt();
        SouBaseline.fromReceipt(tooru);
        var full = new ObjectMapper().readTree(tooru.toFile());
        var assets = Path.of(full.required("assetRoot").asText()).toRealPath();
        assertTrue(assets.startsWith(root.resolve("target/bfe-playable-builds")));
        var command = new ProcessBuilder("python", "-B", "tools/bfe_source/neko_bundle.py",
                "--tooru", assets.toString(), "--eight", baseline.toString());
        if (Boolean.getBoolean("mod.rebuildAssets")) command.command().add("--rebuild-assets");
        prepare(root, command);
        // Music is read only from the user's existing BHE installation. Keep
        // all generated inputs in this managed run, separate from the PS2 cache.
        Path campaign = output.resolveSibling("nightmare-input");
        Path media = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
        Path bhe = Path.of(System.getProperty("bhe.staticResourceRoot", media.resolveSibling("bhe_resources").toString()));
        prepare(root, new ProcessBuilder("python", "-B", "tools/bfe_delivery/nightmare_assets.py",
                "--resources", bhe.toString(), "--out", campaign.toString()));
        return BfeBatchBuilder.buildNeko(baseline, exe, root.resolve("target/bfe-neko-input").toRealPath(),
                output, assets);
    }

    private static void prepare(Path root, ProcessBuilder command) throws Exception {
        var temp = root.resolve("target/bhe-tmp");
        java.nio.file.Files.createDirectories(temp);
        for (String key : java.util.List.of("TEMP", "TMP", "TMPDIR")) {
            command.environment().put(key, temp.toString());
        }
        command.environment().put("PYTHONIOENCODING", "utf-8");
        command.redirectErrorStream(true);
        var python = command.start();
        try (var log = python.inputReader(java.nio.charset.StandardCharsets.UTF_8)) {
            log.lines().forEach(System.out::println);
        }
        assertEquals(0, python.waitFor(), "MOD input preparation failed: " + command.command().get(2));
    }

    private void buildBatch(BfeBatch batch) throws Exception {
        var root = Path.of("").toRealPath();
        String kind = batch.name().toLowerCase(java.util.Locale.ROOT);
        String prior = switch (batch) {
            case TRIO -> "full";
            case SECOND -> "trio";
            case EIGHT -> "second";
            case NEKO -> "eight";
        };
        String parent = "bfe-" + (prior.equals("full") ? "playable" : prior) + "-builds";
        try (var build = ManagedPlayableBuild.start(root, "target/bfe-" + kind + "-builds", System.err::println)) {
            try {
                Path input = root.resolve("target").resolve(parent).resolve("latest.json");
                if (batch == BfeBatch.TRIO) SouBaseline.fromReceipt(input);
                var json = new ObjectMapper();
                var previous = json.readTree(input.toFile());
                assertEquals(prior, previous.required("packageKind").asText());
                var source = Path.of(previous.required("exe").asText()).toRealPath();
                var baseline = Path.of(previous.required("assetRoot").asText()).toRealPath();
                var owner = Path.of(previous.required("buildRoot").asText()).toRealPath();
                assertEquals(input.getParent().toRealPath(), owner.getParent());
                var marker = json.readTree(owner.resolve(".bhe-playable-owned.json").toFile());
                assertEquals("COMPLETE", marker.required("state").asText());
                assertEquals(marker.required("receiptSha256").asText(),
                        TestBheByJinkiRunner.sha256(owner.resolve("build.json")));
                assertEquals(previous, json.readTree(owner.resolve("build.json").toFile()));
                assertTrue(source.startsWith(owner) && baseline.startsWith(owner));
                var hash = previous.required("exeSha256").asText();
                assertEquals(hash, TestBheByJinkiRunner.sha256(source));
                var media = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
                Path destination = build.runRoot().resolve(kind);
                var result = switch (batch) {
                    case TRIO -> BfeBatchBuilder.build(baseline, source, media, destination);
                    case SECOND -> BfeBatchBuilder.buildSecond(baseline, source, media, destination);
                    case NEKO -> buildNeko(root, baseline, source, destination);
                    case EIGHT -> {
                        // 透和赤緒的散件来自同一条链的全量包，不能误用另一套安装目录。
                        Path first = Path.of(previous.required("trioBuild").asText()).toRealPath();
                        assertEquals(root.resolve("target/bfe-trio-builds"), first.getParent());
                        var trio = json.readTree(first.resolve("build.json").toFile());
                        Path tooru = Path.of(trio.required("tooruBuild").asText()).toRealPath();
                        assertEquals(root.resolve("target/bfe-playable-builds"), tooru.getParent());
                        var full = tooru.resolve("build.json");
                        SouBaseline.fromReceipt(full);
                        Path assets = Path.of(json.readTree(full.toFile()).required("assetRoot").asText()).toRealPath();
                        assertTrue(assets.startsWith(tooru));
                        // Rebuild both boss sheets from the original full-resolution
                        // cuts. None of the older 3/8-scale inputs are overwritten.
                        Path boss = build.runRoot().resolve("boss");
                        prepare(root, new ProcessBuilder("python", "-B", "tools/bfe_source/leviathan_boss.py",
                                "--output", boss.toString(), "--media", media.toString()));
                        yield BfeBatchBuilder.buildEight(baseline, source, media, destination, assets,
                                Path.of("src/main/resources/game/bfe/ps2"), boss);
                    }
                };
                if (batch == BfeBatch.NEKO) {
                    StageExporter.writeCampaign(root.resolve("src/main/resources/game/bsdx"), result.assets(),
                            StageProject.nightmare(), destination.resolve("overdrive"));
                }
                TestBheByJinkiRunner.finishBuild(build, source, hash, result.assets(), result.exe(),
                        result.pac(), true, Map.of(
                                "packageKind", kind,
                                prior.equals("full") ? "tooruBuild" : prior + "Build", owner.toString()));
            } catch (Exception | Error failure) {
                try { build.failed(failure); }
                catch (Exception cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }
    }
}
