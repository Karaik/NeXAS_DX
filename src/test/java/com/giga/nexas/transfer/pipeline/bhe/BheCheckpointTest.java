package com.giga.nexas.transfer.pipeline.bhe;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.AssetDeliveryValidationContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BheCheckpointTest {
    @TempDir Path temp;

    @Test void resumesTheRightActorOnlyAndKeepsTheOriginalDataIsolated() throws Exception {
        var result = new TsukuyomiGraftResult();
        var baseline = new TsukuyomiBsdxBaselineBundle();
        var io = new BsdxBinService();
        var source = Path.of("src/main/resources/game/bsdx/waz/Kou.waz");
        baseline.getWazByFileName().put("Kou.waz", (Waz) io.parse(source.toString(), "windows-31j").getData());
        result.setBsdxBaseline(baseline);
        var assets = new TsukuyomiImportedAssetSet();
        var seed = Files.createDirectory(temp.resolve("seed"));
        assets.setOutputRootDir(seed);
        Files.writeString(seed.resolve("actor.spm"), "unmodelled tail");
        assets.setValidationContext(new AssetDeliveryValidationContext(new TsukuyomiGraftRequest(), baseline, "pilot.mek"));
        result.setImportedAssetSet(assets);
        result.getCumulativeSourceBatVoiceGroupIndexToTargetIndex().put(7, 31);
        var program = new TsukuyomiExePatchPlan();
        program.setOutputExePath(Files.writeString(temp.resolve("stage.exe"), "program"));
        result.setExePatchPlan(program);

        Path checkpoint = temp.resolve("prefix.zip");
        BheCheckpoint.save(checkpoint, "SOU", "input-A", result);
        assertFalse(BheCheckpoint.matches(checkpoint, "SOU", "input-B"));
        assertFalse(BheCheckpoint.matches(checkpoint, "YURI", "input-A"));
        assertTrue(BheCheckpoint.matches(checkpoint, "SOU", "input-A"));
        Path restored = Files.createDirectory(temp.resolve("restored"));
        var next = BheCheckpoint.restore(checkpoint, restored, temp.resolve("in.exe"));
        assertEquals(31, next.getCumulativeSourceBatVoiceGroupIndexToTargetIndex().get(7));
        assertEquals("unmodelled tail", Files.readString(restored.resolve("actor.spm")));
        assertEquals("program", Files.readString(next.getExePatchPlan().getOutputExePath()));
        assertEquals(assets.getValidationContext().mekFiles(), next.getImportedAssetSet().getValidationContext().mekFiles());
        var copy = temp.resolve("Kou.waz");
        io.generate(copy.toString(), next.getBsdxBaseline().getWazByFileName().get("Kou.waz"), "windows-31j");
        assertEquals(-1L, Files.mismatch(source, copy));
    }
}
