package com.giga.nexas.transfer.pipeline.bfe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bfe2bsdx.tooru.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.tooru.TooruBuild;
import com.giga.nexas.transfer.pipeline.bhe.BheAssembly;
import com.giga.nexas.transfer.pipeline.build.BuildReceipt;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;

import static com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild.sha256;

/** 透接在蒼之后。全量、续跑和单独差分共用相同的素材转换与回执格式。 */
public final class TooruStage {
    private TooruStage() {}

    public static void afterBhe(String from) throws Exception {
        BheAssembly.run(from, (build, sou, source, hash) -> {
            var baseline = new SouBaseline(sou.getImportedAssetSet().getOutputRootDir(),
                    sou.getExePatchPlan().getOutputExePath());
            finish(build, baseline, source, hash, true);
        });
    }

    /** 将蒼的交接点复制进新批次，旧批次回收后仍可继续从透重建。 */
    public static void resume() throws Exception {
        Path root = Path.of("").toRealPath();
        Path parent = root.resolve("target/bfe-playable-builds");
        Path latest = parent.resolve("latest.json");
        if (Files.notExists(latest)) {
            afterBhe("JINKI");
            return;
        }
        ManagedPlayableBuild.execute(root, parent.toString(), build -> {
            var previous = SouBaseline.fromReceipt(latest);
            var prior = new ObjectMapper().readTree(latest.toFile());
            Path run = Path.of(prior.required("buildRoot").asText()).toRealPath();
            if (!parent.equals(run.getParent()) || !previous.assets().startsWith(run) || !previous.exe().startsWith(run)) {
                throw new IOException("Unexpected Sou handoff location");
            }
            Path stage = Files.createDirectory(build.runRoot().resolve("sou"));
            Path shared = Files.createDirectory(stage.resolve("assets"));
            try (var files = Files.list(previous.assets())) {
                for (var input : files.toList()) {
                    if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Unexpected Sou asset: " + input);
                    }
                    Files.copy(input, shared.resolve(input.getFileName()));
                }
            }
            Path exe = Files.copy(previous.exe(), stage.resolve(previous.exe().getFileName()));
            finish(build, new SouBaseline(shared, exe), Path.of(prior.required("sourceExe").asText()),
                    prior.required("sourceExeSha256").asText(), true);
        });
    }

    public static void overlay() throws Exception {
        ManagedPlayableBuild.execute(Path.of("").toRealPath(), "target/bfe-overlay-builds", build -> {
            var previous = SouBaseline.fromReceipt(SouBaseline.receipt());
            finish(build, previous, previous.exe(), sha256(previous.exe()), false);
        });
    }

    private static void finish(ManagedPlayableBuild build, SouBaseline previous,
                               Path source, String sourceHash, boolean full) throws Exception {
        var input = new TooruBuild.Request(previous.assets(), previous.exe(), BatchInputs.media(),
                BatchInputs.PS2, build.runRoot().resolve("tooru"));
        var result = TooruBuild.build(input, full);
        BuildReceipt.publish(build, source, sourceHash, result.assets(), result.exe(), result.pac(), Map.of(
                "packageKind", full ? "full" : "overlay",
                "souAssetRoot", previous.assets().toAbsolutePath().normalize().toString(),
                "souExe", previous.exe().toAbsolutePath().normalize().toString(),
                "souExeSha256", sha256(previous.exe()),
                "weaponSourceMap", result.sourceMap().toString()));
    }
}
