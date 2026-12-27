package com.giga.nexas.controller;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.pseudo.renderer.BsdxBinRenderer;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BinPseudoEditorControllerTest {

    @Test
    void buildPseudoSourceForCompileKeepsOriginalLosslessTextWhenVisibleTextIsUnchanged() {
        String originalLossless = ""
                + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                + "flag += 1 // IRHASH=bbb IR=10@47,0\r\n";
        String currentVisible = ""
                + "entry 1\r\n"
                + "flag += 1\r\n";

        String source = BinPseudoEditorController.buildPseudoSourceForCompile(currentVisible, originalLossless);

        Assertions.assertEquals(originalLossless, source);
    }

    @Test
    void buildPseudoSourceForCompilePreservesUnchangedLosslessLinesWhenTextIsEdited() {
        String originalLossless = ""
                + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                + "call LoadMek(21) // IRHASH=bbb IR=10@0,21|11@7,123\r\n"
                + "end 0 // IRHASH=ccc IR=12@62,0\r\n";
        String currentVisible = ""
                + "entry 1\r\n"
                + "call LoadMek(22)\r\n"
                + "end 0\r\n";

        String source = BinPseudoEditorController.buildPseudoSourceForCompile(currentVisible, originalLossless);

        Assertions.assertEquals(
                ""
                        + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                        + "call LoadMek(22) // IRHASH=bbb IR=10@0,21|11@7,123\r\n"
                        + "end 0 // IRHASH=ccc IR=12@62,0\r\n",
                source
        );
    }

    @Test
    void buildPseudoSourceForCompileKeepsTrailingLosslessLinesAfterInsertedLine() {
        String originalLossless = ""
                + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                + "flag += 1 // IRHASH=bbb IR=10@47,0\r\n"
                + "end 0 // IRHASH=ccc IR=12@62,0\r\n";
        String currentVisible = ""
                + "entry 1\r\n"
                + "flag += 1\r\n"
                + "marker 9\r\n"
                + "end 0\r\n";

        String source = BinPseudoEditorController.buildPseudoSourceForCompile(currentVisible, originalLossless);

        Assertions.assertEquals(
                ""
                        + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                        + "flag += 1 // IRHASH=bbb IR=10@47,0\r\n"
                        + "marker 9\r\n"
                        + "end 0 // IRHASH=ccc IR=12@62,0\r\n",
                source
        );
    }

    @Test
    void buildPseudoSourceForCompileKeepsRemainingLosslessLinesAfterDeletedLine() {
        String originalLossless = ""
                + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                + "marker 1 // IRHASH=bbb IR=10@29,1\r\n"
                + "flag += 1 // IRHASH=ccc IR=11@47,0\r\n"
                + "end 0 // IRHASH=ddd IR=12@62,0\r\n";
        String currentVisible = ""
                + "entry 1\r\n"
                + "flag += 1\r\n"
                + "end 0\r\n";

        String source = BinPseudoEditorController.buildPseudoSourceForCompile(currentVisible, originalLossless);

        Assertions.assertEquals(
                ""
                        + "entry 1 // IRHASH=aaa IR=0@27,1\r\n"
                        + "flag += 1 // IRHASH=ccc IR=11@47,0\r\n"
                        + "end 0 // IRHASH=ddd IR=12@62,0\r\n",
                source
        );
    }

    @Test
    void assemblyKeepsPaddingFullWidthsNegativeValuesAndCallComments() {
        var bin = new Bin();
        var unknown = new Bin.Instruction();
        unknown.setOpcodeNum(0xab);
        unknown.setOperandNum(Integer.MIN_VALUE);
        var call = new Bin.Instruction();
        call.setOpcode("LONG_CALL_MNEMONIC");
        call.setOpcodeNum(7);
        call.setOperandNum((3 << 16) | 541);
        var raw = new Bin.Instruction();
        raw.setOpcodeNum(-1);
        raw.setOperandNum(-1);
        bin.setInstructions(List.of(unknown, call, raw));
        var renderer = new BsdxBinRenderer();
        Assertions.assertEquals("0000: 0x00AB           -2147483648\r\n"
                + "0001: LONG_CALL_MNEMONIC 197149 ; LoadMek argc=3\r\n"
                + "0002: 0xFFFFFFFF       -1\r\n", renderer.renderStrictPseudo(bin));

        var val = new Bin.Instruction();
        val.setOpcode("VAL");
        bin.setInstructions(java.util.Collections.nCopies(10_001, val));
        String rows = renderer.renderAssembly(bin);
        for (int index : new int[]{9, 10, 99, 100, 999, 1000, 9999, 10000}) {
            Assertions.assertTrue(rows.contains(String.format(java.util.Locale.ROOT, "%04d: %-16s %d\r\n", index, "VAL", 0)));
        }
    }
}
