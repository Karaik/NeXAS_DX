package com.giga.nexas.transfer.pipeline;

import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.pipeline.bfe.BfeStages;
import com.giga.nexas.transfer.pipeline.bfe.TooruStage;
import com.giga.nexas.transfer.pipeline.local.ActorUpdate;

import java.nio.file.Path;
import lombok.extern.slf4j.Slf4j;

/** 正式 MOD 构建入口。各阶段串行交接，首个失败会阻止后续打包。 */
@Slf4j
public final class ModPipeline {
    private ModPipeline() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected assemble <stage> or validate-actor <code>");
        switch (args[0]) {
            case "assemble" -> assemble(args[1]);
            case "validate-actor" -> ActorUpdate.validate(args[1]);
            default -> throw new IllegalArgumentException("Unknown pipeline command " + args[0]);
        }
    }

    public static void assemble(String from) throws Exception {
        var plan = ModPipelinePlan.availableFrom(Path.of("target"), from);
        if (!plan.get(0).equalsIgnoreCase(from)) log.info("未找到上游构建，从 {} 补齐", plan.get(0));
        for (String stage : plan) {
            long start = System.nanoTime();
            switch (stage) {
                case "TOORU" -> TooruStage.resume();
                case "TRIO", "SECOND", "EIGHT", "NEKO" -> BfeStages.build(BfeBatch.valueOf(stage));
                default -> TooruStage.afterBhe(stage);
            }
            log.info("阶段 {} 完成，耗时 {} ms", stage, (System.nanoTime() - start) / 1_000_000);
        }
    }
}
