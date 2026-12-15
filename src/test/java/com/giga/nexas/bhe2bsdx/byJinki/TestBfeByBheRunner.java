package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.bfe2bsdx.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.TooruBuild;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;

public class TestBfeByBheRunner {
    @Test
    public void testRunBfeByBhe() throws Exception {
        new TestBheByJinkiRunner().runBheByJinki(true, (build, sou, source, sourceHash) -> {
            assertFalse(sou.getPacPackPlan().isPacked(), "The BFE stage owns the final archive");
            finish(build, new SouBaseline(sou.getImportedAssetSet().getOutputRootDir(),
                    sou.getExePatchPlan().getOutputExePath()), source, sourceHash, true);
        });
    }

    /** 复用上一批的蒼交接点。新一批独立持有输入副本，上一批成功回收后仍可继续接入透。 */
    void resumeFromTooru() throws Exception {
        var root = Path.of("").toRealPath();
        Path parent = root.resolve("target/bfe-playable-builds");
        Path latest = parent.resolve("latest.json");
        if (Files.notExists(latest)) {
            testRunBfeByBhe();
            return;
        }
        try (var build = ManagedPlayableBuild.start(root, parent.toString(), System.err::println)) {
            try {
                var previous = SouBaseline.fromReceipt(latest);
                var prior = new com.fasterxml.jackson.databind.ObjectMapper().readTree(latest.toFile());
                Path run = Path.of(prior.required("buildRoot").asText()).toRealPath();
                if (!parent.equals(run.getParent()) || !previous.assets().startsWith(run) || !previous.exe().startsWith(run))
                    throw new java.io.IOException("Unexpected Sou handoff location");
                Path stage = Files.createDirectory(build.runRoot().resolve("sou"));
                Path shared = Files.createDirectory(stage.resolve("assets"));
                try (var files = Files.list(previous.assets())) {
                    for (var input : files.toList()) {
                        if (!Files.isRegularFile(input, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                            throw new java.io.IOException("Unexpected Sou asset: " + input);
                        Files.copy(input, shared.resolve(input.getFileName()));
                    }
                }
                Path exe = Files.copy(previous.exe(), stage.resolve(previous.exe().getFileName()));
                finish(build, new SouBaseline(shared, exe), Path.of(prior.required("sourceExe").asText()),
                        prior.required("sourceExeSha256").asText(), true);
            } catch (Exception | Error failure) {
                try { build.failed(failure); }
                catch (Exception cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }
    }

    @Test
    public void testBuildTooruOverlay() throws Exception {
        var root = Path.of("").toAbsolutePath().normalize();
        try (var build = ManagedPlayableBuild.start(root, "target/bfe-overlay-builds", System.err::println)) {
            try {
                var previous = SouBaseline.fromReceipt(SouBaseline.receipt());
                finish(build, previous, previous.exe(), TestBheByJinkiRunner.sha256(previous.exe()), false);
            } catch (Exception | Error failure) {
                try { build.failed(failure); }
                catch (Exception cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }
    }

    private static void finish(ManagedPlayableBuild build, SouBaseline previous,
                               Path source, String sourceHash, boolean full) throws Exception {
        var input = new TooruBuild.Request(previous.assets(), previous.exe(),
                Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources")),
                Path.of("src/main/resources/game/bfe/ps2"), build.runRoot().resolve("tooru"));
        var result = TooruBuild.build(input, full);
        TestBheByJinkiRunner.finishBuild(build, source, sourceHash, result.assets(), result.exe(),
                result.pac(), true, Map.of(
                        "packageKind", full ? "full" : "overlay",
                        "souAssetRoot", previous.assets().toAbsolutePath().normalize().toString(),
                        "souExe", previous.exe().toAbsolutePath().normalize().toString(),
                        "souExeSha256", TestBheByJinkiRunner.sha256(previous.exe()),
                        "alternateVoicePac", result.alternate().toString(),
                        "alternateVoiceSha256", TestBheByJinkiRunner.sha256(result.alternate()),
                        "weaponSourceMap", result.sourceMap().toString()));
    }
}
