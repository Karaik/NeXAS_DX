package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.pipeline.bfe.TooruStage;

import org.junit.jupiter.api.Test;

/** 兼容已有的定向测试命令。正式构建直接调用主源码中的流水线。 */
public class TestBfeByBheRunner {
    @Test
    public void testRunBfeByBhe() throws Exception {
        TooruStage.afterBhe(System.getProperty("mod.from", "JINKI"));
    }

    @Test
    public void testBuildTooruOverlay() throws Exception {
        TooruStage.overlay();
    }
}
