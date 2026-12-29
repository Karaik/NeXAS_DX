package com.giga.nexas.transfer.pipeline.bfe;

import com.giga.nexas.stage.archive.StageExporter;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.bfe2bsdx.batch.BfeBatchBuilder;
import com.giga.nexas.transfer.pipeline.build.BuildReceipt;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** 透之后的四个批次。只在全部机体登记完成后编译关卡，选机、CPU 和脚本共用同一份机体号。 */
public final class BfeStages {
    private BfeStages() {}

    public static void build(BfeBatch batch) throws Exception {
        Path root = Path.of("").toRealPath();
        String kind = batch.name().toLowerCase(Locale.ROOT);
        ManagedPlayableBuild.execute(root, "target/bfe-" + kind + "-builds", build -> {
            var previous = BatchHandoff.read(root, batch);
            Path output = build.runRoot().resolve(kind);
            var result = switch (batch) {
                case TRIO -> BfeBatchBuilder.build(previous.assets(), previous.source(), BatchInputs.media(), output);
                case SECOND -> BfeBatchBuilder.buildSecond(previous.assets(), previous.source(), BatchInputs.media(), output);
                case EIGHT -> BfeBatchBuilder.buildEight(previous.assets(), previous.source(), BatchInputs.media(),
                        output, previous.originalAssets(root), BatchInputs.PS2, BatchInputs.bosses(root, build.runRoot()));
                case NEKO -> BatchInputs.neko(root, previous, output);
            };
            if (batch == BfeBatch.NEKO) {
                StageExporter.writeCampaign(root.resolve("src/main/resources/game/bsdx"), result.assets(),
                        StageProject.nightmare(), output.resolve("overdrive"));
            }
            BuildReceipt.publish(build, previous.source(), previous.hash(), result.assets(), result.exe(),
                    result.pac(), Map.of("packageKind", kind, previous.upstreamField(), previous.owner().toString()));
        });
    }
}
