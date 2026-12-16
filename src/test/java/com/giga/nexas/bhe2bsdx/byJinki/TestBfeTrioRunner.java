package com.giga.nexas.bhe2bsdx.byJinki;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.studio.StageExporter;
import com.giga.nexas.stage.studio.StageProject;
import com.giga.nexas.transfer.bfe2bsdx.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.trio.TrioBuild;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 从上一阶段的受管回执继续构建。每个入口只写自己的输出目录。 */
public class TestBfeTrioRunner {
    @Test
    void testBuildBfeTrio() throws Exception {
        buildBatch(TrioBuild.Batch.TRIO);
    }

    @Test
    void testBuildSecond() throws Exception {
        buildBatch(TrioBuild.Batch.SECOND);
    }

    @Test
    void testBuildEight() throws Exception {
        buildBatch(TrioBuild.Batch.EIGHT);
    }

    private void buildBatch(TrioBuild.Batch batch) throws Exception {
        var root = Path.of("").toRealPath();
        String kind = batch.name().toLowerCase(java.util.Locale.ROOT);
        String prior = switch (batch) {
            case TRIO -> "full";
            case SECOND -> "trio";
            case EIGHT -> "second";
        };
        String parent = "bfe-" + (prior.equals("full") ? "playable" : prior) + "-builds";
        try (var build = ManagedPlayableBuild.start(root, "target/bfe-" + kind + "-builds", System.err::println)) {
            try {
                Path input = root.resolve("target").resolve(parent).resolve("latest.json");
                if (batch == TrioBuild.Batch.TRIO) SouBaseline.fromReceipt(input);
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
                    case TRIO -> TrioBuild.build(baseline, source, media, destination);
                    case SECOND -> TrioBuild.buildSecond(baseline, source, media, destination);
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
                        yield TrioBuild.buildEight(baseline, source, media, destination, assets,
                                Path.of("src/main/resources/game/bfe/ps2"));
                    }
                };
                if (batch == TrioBuild.Batch.EIGHT) {
                    StageExporter.writeCampaign(root.resolve("src/main/resources/game/bsdx"), result.assets(),
                            StageProject.example(), destination.resolve("overdrive"));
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
