package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.pipeline.ModPipeline;

import org.junit.jupiter.api.Test;

/** 兼容已有的定向测试命令。正式构建直接调用主源码中的流水线。 */
public class TestModPipeline {
    @Test
    public void assemble() throws Exception {
        ModPipeline.assemble(System.getProperty("mod.from", "Jinki"));
    }
}
