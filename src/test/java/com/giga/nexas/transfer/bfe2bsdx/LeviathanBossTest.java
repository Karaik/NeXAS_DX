package com.giga.nexas.transfer.bfe2bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LeviathanBossTest {
    @Test
    void rebuiltBossShellHasTheNewBodyAndIndependentMaterialLanes() throws Exception {
        var root = Path.of("target/bfe-neko-builds/latest.json");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(root), "Build Neko to test the mounted assets");
        var dir = Path.of(new ObjectMapper().readTree(root.toFile()).required("assetRoot").asText());
        var io = new BsdxBinService();
        for (var name : List.of("Leviathan", "Leviathan2")) {
            int group = name.endsWith("2") ? 160 : 159;
            var spm = (Spm) io.parse(dir.resolve(name + ".spm").toString(), "windows-31j").getData();
            var body = spm.getPageData().get(0);
            assertEquals(216, body.getPageWidth());
            assertEquals(222, body.getPageHeight());
            var hit = body.getHitRects().get(0).getHitRect();
            assertEquals(List.of(-72, -72, 72, 72), List.of(hit.getLeft(), hit.getTop(), hit.getRight(), hit.getBottom()));
            assertEquals(368, spm.getPageData().size());
            assertTrue(spm.getImageData().stream().allMatch(img -> Files.isRegularFile(dir.resolve(img.getImageName()))));
            var mek = new MekParser().parse(Files.readAllBytes(dir.resolve(name + ".mek")), name + ".mek", "windows-31j");
            assertEquals(group, mek.getMekBasicInfo().getSpmFileSequence());
            assertEquals(group == 159 ? 820 : 850, mek.getMekBasicInfo().getBaseHealth());
            assertEquals(18, mek.getMekBasicInfo().getPermanentArmor());
            for (var row : mek.getMekMaterialBlock().getEntries()) {
                assertEquals(166, row.getSpriteGroups().size());
                assertEquals(55, row.getVoiceGroups().size());
                for (int sheet : row.getSpriteGroups().get(group)) {
                    assertTrue(sheet >= 0 && sheet < spm.getImageData().size());
                }
            }
        }
    }
}
