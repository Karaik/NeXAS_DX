package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.bfe2bsdx.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.TooruBuild;
import org.junit.jupiter.api.Test;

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
