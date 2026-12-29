package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;
import com.giga.nexas.transfer.pipeline.bfe.BfeStages;

import org.junit.jupiter.api.Test;

/** 兼容已有的定向测试命令。正式构建直接调用主源码中的流水线。 */
public class TestBfeTrioRunner {
    @Test
    public void testBuildBfeTrio() throws Exception {
        BfeStages.build(BfeBatch.TRIO);
    }

    @Test
    public void testBuildSecond() throws Exception {
        BfeStages.build(BfeBatch.SECOND);
    }

    @Test
    public void testBuildEight() throws Exception {
        BfeStages.build(BfeBatch.EIGHT);
    }

    @Test
    public void testBuildNeko() throws Exception {
        BfeStages.build(BfeBatch.NEKO);
    }
}
