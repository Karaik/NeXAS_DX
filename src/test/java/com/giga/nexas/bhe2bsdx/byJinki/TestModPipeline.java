package com.giga.nexas.bhe2bsdx.byJinki;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

/** 一次编译、同一 JVM 串行执行。每一段仍通过自己的构建回执向下一段交付。 */
@Slf4j
class TestModPipeline {
    @Test
    void assemble() throws Exception {
        var batches = new TestBfeTrioRunner();
        for (String stage : ModPipelinePlan.from(System.getProperty("mod.from", "Jinki"))) {
            long start = System.nanoTime();
            switch (stage) {
                case "TOORU" -> new TestBfeByBheRunner().resumeFromTooru();
                case "TRIO" -> batches.testBuildBfeTrio();
                case "SECOND" -> batches.testBuildSecond();
                case "EIGHT" -> batches.testBuildEight();
                default -> new TestBfeByBheRunner().testRunBfeByBhe();
            }
            log.info("阶段 {} 完成，耗时 {} ms", stage, (System.nanoTime() - start) / 1_000_000);
        }
    }
}
