package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.transfer.pipeline.bhe.BheAssembly;

import org.junit.jupiter.api.Test;

/** 兼容已有的定向测试命令。正式构建直接调用主源码中的流水线。 */
public class TestBheByJinkiRunner {
    @Test
    public void testRunBheByJinki() throws Exception {
        BheAssembly.standalone();
    }

    @Test
    public void testRunNineCharacterRework() throws Exception {
        BheAssembly.standalone();
    }
}
