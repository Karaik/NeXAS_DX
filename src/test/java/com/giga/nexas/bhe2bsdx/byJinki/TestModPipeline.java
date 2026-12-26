package com.giga.nexas.bhe2bsdx.byJinki;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

/** 一次编译、同一 JVM 串行执行。每一段仍通过自己的构建回执向下一段交付。 */
@Slf4j
class TestModPipeline {
    @Test
    void assemble() throws Exception {
        var batches = new TestBfeTrioRunner();
        String from = System.getProperty("mod.from", "Jinki");
        var plan = ModPipelinePlan.availableFrom(Path.of("target"), from);
        if (!plan.get(0).equalsIgnoreCase(from)) log.info("未找到上游构建，从 {} 补齐", plan.get(0));
        for (String stage : plan) {
            long start = System.nanoTime();
            switch (stage) {
                case "TOORU" -> new TestBfeByBheRunner().resumeFromTooru();
                case "TRIO" -> batches.testBuildBfeTrio();
                case "SECOND" -> batches.testBuildSecond();
                case "EIGHT" -> batches.testBuildEight();
                case "NEKO" -> batches.testBuildNeko();
                default -> new TestBfeByBheRunner().testRunBfeByBhe();
            }
            log.info("阶段 {} 完成，耗时 {} ms", stage, (System.nanoTime() - start) / 1_000_000);
        }
    }
}
