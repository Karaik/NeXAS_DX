package com.giga.nexas.bhe2bsdx.byJinki;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bfe2bsdx.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.trio.TrioBuild;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Install the BFE trio on the verified Tooru result without rebuilding the earlier eleven stages. */
public class TestBfeTrioRunner {
    @Test
    void testBuildBfeTrio() throws Exception {
        var root = Path.of("").toRealPath();
        try (var build = ManagedPlayableBuild.start(root, "target/bfe-trio-builds", System.err::println)) {
            try {
                Path input = root.resolve("target/bfe-playable-builds/latest.json");
                SouBaseline.fromReceipt(input);
                var previous = new ObjectMapper().readTree(input.toFile());
                assertEquals("full", previous.required("packageKind").asText());
                var source = Path.of(previous.required("exe").asText()).toRealPath();
                var baseline = Path.of(previous.required("assetRoot").asText()).toRealPath();
                var owner = Path.of(previous.required("buildRoot").asText()).toRealPath();
                assertTrue(source.startsWith(owner) && baseline.startsWith(owner));
                var hash = previous.required("exeSha256").asText();
                assertEquals(hash, TestBheByJinkiRunner.sha256(source));
                var media = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
                var result = TrioBuild.build(baseline, source, media, build.runRoot().resolve("trio"));
                TestBheByJinkiRunner.finishBuild(build, source, hash, result.assets(), result.exe(),
                        result.pac(), true, Map.of(
                                "packageKind", "trio",
                                "tooruBuild", owner.toString(),
                                "alternateVoicePac", result.alternate().toString(),
                                "alternateVoiceSha256", TestBheByJinkiRunner.sha256(result.alternate())));
            } catch (Exception | Error failure) {
                try { build.failed(failure); }
                catch (Exception cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }
    }
}
