package com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SeGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiImportedAssetSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CombatWeaponLabelOutputTest {

    @Test
    void finalMekFilesUseCompactNamesAndRetainTheWeaponBindings(@TempDir Path output) throws Exception {
        var labels = Map.of(
                "yuri", Map.of(10, "スモーク発射器"),
                "nagi", Map.of(9, "対打撃シールドタックル", 10, "対射撃シールドタックル",
                        13, "単発リフレクション", 14, "多発リフレクション"),
                "motoki", Map.of(14, "飛行：タイラントクラッシュ"));
        var codec = new BsdxBinService();
        var originals = new java.util.HashMap<String, Mek>();
        for (String role : labels.keySet()) {
            Path source = Path.of("src/main/resources/game/bhe/mek", role + ".mek");
            var bhe = (com.giga.nexas.dto.bhe.mek.Mek) new BheBinService()
                    .parse(source.toString(), "windows-31j").getData();
            Mek converted = new BheToBsdxMekConverter().convert(bhe);
            originals.put(role, converted);
            codec.generate(output.resolve(role + ".mek").toString(), converted, "windows-31j");
        }

        var baseline = new TsukuyomiBsdxBaselineBundle();
        baseline.setSpriteGroupGrp(new SpriteGroupGrp());
        baseline.setSeGroupGrp(new SeGroupGrp());
        baseline.setBatVoiceGrp(new BatVoiceGrp());
        var step = new ImportStaticAssetsStep();
        var outputSet = new TsukuyomiImportedAssetSet();
        step.finalizeOutputMeks(output, baseline, outputSet);
        for (var role : labels.keySet()) {
            Path file = output.resolve(role + ".mek");
            var result = (Mek) codec.parse(file.toString(), "windows-31j").getData();
            var before = originals.get(role).getMekWeaponInfoMap();
            assertEquals(before.keySet(), result.getMekWeaponInfoMap().keySet());
            for (var entry : before.entrySet()) {
                var source = entry.getValue();
                var weapon = result.getMekWeaponInfoMap().get(entry.getKey());
                assertEquals(labels.get(role).getOrDefault(entry.getKey(), source.getWeaponName()), weapon.getWeaponName());
                assertEquals(source.getWeaponSequence(), weapon.getWeaponSequence());
                assertEquals(source.getWazSequence(), weapon.getWazSequence());
                assertEquals(source.getWeaponDescription(), weapon.getWeaponDescription());
            }
        }
        Path nagi = output.resolve("nagi.mek");
        byte[] once = Files.readAllBytes(nagi);
        step.finalizeOutputMeks(output, baseline, outputSet);
        assertArrayEquals(once, Files.readAllBytes(nagi));
    }
}
