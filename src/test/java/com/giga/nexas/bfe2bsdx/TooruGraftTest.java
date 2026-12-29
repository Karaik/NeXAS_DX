package com.giga.nexas.bfe2bsdx;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.tooru.SouBaseline;
import com.giga.nexas.transfer.bfe2bsdx.tooru.TooruGraftPipeline;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TooruGraftTest {
    private final BsdxBinService io = new BsdxBinService();
    private final Path resources = Path.of("D:/BDY/NeXAS_Resources/bfe_resources");
    private final Path ps2 = Path.of("src/main/resources/game/bfe/ps2");

    private <T> T read(Path folder, String name, Class<T> type) throws Exception {
        return type.cast(io.parse(folder.resolve(name).toString(), "windows-31j").getData());
    }

    @Test
    void mergesSharedTailsOnceAndKeepsExistingCharacters(@TempDir Path temp) throws Exception {
        Path previous = SouBaseline.fromReceipt(SouBaseline.receipt()).assets();
        var before = read(previous, "WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var out = temp.resolve("tooru");
        var pipeline = new TooruGraftPipeline();
        pipeline.writeOverlay(previous, resources, ps2, out);
        var now = read(out, "WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var actor = read(out, "Tooru.mek", Mek.class);
        assertEquals(before.size(), actor.getMekBasicInfo().getWazFileSequence());
        assertEquals("TOORU", now.get(before.size()).getWazaCodeName());
        assertEquals(before.get(111), now.get(111));
        var voices = read(out, "BatVoice.grp", BatVoiceGrp.class);
        int group = actor.getMekVoiceInfo().getVersion();
        assertEquals("TOORU", voices.getVoiceList().get(group).getCharacterCodeName());
        var sou = read(out, "Sou.mek", Mek.class);
        assertEquals(read(previous, "Sou.mek", Mek.class).getMekWeaponInfoMap(), sou.getMekWeaponInfoMap());
        for (String file : List.of("Sou.mek", "Kou.mek", "Tooru.mek")) {
            var material = read(out, file, Mek.class).getMekMaterialBlock();
            assertTrue(material.getEntries().stream()
                    .allMatch(e -> e.getVoiceGroups().size() >= voices.getVoiceList().size()), file);
        }
        var oldSou = read(previous, "Sou.mek", Mek.class).getMekMaterialBlock();
        assertEquals(oldSou.getEntries().get(0).getVoiceGroups().size(),
                sou.getMekMaterialBlock().getEntries().get(0).getVoiceGroups().size());
        for (int id : List.of(2, 4, 6)) {
            String name = before.get(id).getWazaDisplayName() + ".waz";
            var merged = read(out, name, Waz.class);
            assertEquals(now.get(id).getParam(), merged.getSkillList().size());
            assertTrue(now.get(id).getParam() > before.get(id).getParam());
            byte[] original = Files.readAllBytes(previous.resolve(name));
            assertArrayEquals(original, java.util.Arrays.copyOf(Files.readAllBytes(out.resolve(name)), original.length));
        }
        Path again = temp.resolve("again");
        pipeline.writeOverlay(out, resources, ps2, again);
        for (String file : List.of("Tooru.mek", "Tooru.waz", "BatVoice.grp", "WazaGroup.grp", "SeGroup.grp",
                "Tama02.waz", "Tama04.waz", "Laser.waz", "SelectMekaMenu.dat", "ProgramMaterial.grp")) {
            assertEquals(-1, Files.mismatch(out.resolve(file), again.resolve(file)), file);
        }
    }
}
