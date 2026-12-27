package com.giga.nexas.transfer.bfe2bsdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.service.BsdxBinService;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LeviathanBossTest {
    private static void checkWorld(Waz waz) {
        var world = waz.getSkillList().get(24);
        assertEquals("永遠の世界", world.getSkillNameJapanese());
        for (int phase : List.of(3, 5)) {
            boolean pull = phase == 3;
            var units = world.getPhasesInfo().get(phase).getSkillUnitCollection();
            var sprites = units.stream().filter(u -> u.getUnitQuantity() == 0).findFirst().orElseThrow();
            for (var event : sprites.getSkillInfoObjectList())
                assertEquals(pull ? 147 : 139, ((CEventSprite) event).getActionGroupNumber());
            var hits = units.stream().filter(u -> u.getUnitQuantity() == 41).findFirst().orElseThrow();
            assertEquals(1, hits.getSkillInfoObjectList().size());
            var hit = (CEventHit) hits.getSkillInfoObjectList().get(0);
            assertEquals(1, (int) hit.getAttackTargetType());
            assertEquals(pull ? 10 : 1, hit.getHitCount());
            assertEquals(pull ? 4 : 0, hit.getHitInterval());
            assertEquals(pull ? 0 : 7500, hit.getMinDamage());
            var term = (CEventTerm) hit.getCeventHitUnitList().stream()
                    .filter(u -> u.getUnitSlotNum() == 6).findFirst().orElseThrow().getData();
            var power = term.getBsdxInfoCollectionList().get(0);
            assertEquals(List.of(pull ? 0 : 2), power.getTypeList());
            assertEquals(List.of(pull ? 0 : 1000), power.getParamList());
            if (pull) {
                var speeds = hit.getCeventHitUnitList().stream()
                        .filter(u -> u.getUnitSlotNum() >= 17 && u.getUnitSlotNum() <= 20)
                        .map(u -> ((CEventNokezori) u.getData()).getInt8()).toList();
                assertEquals(List.of(-18, -18, -18, -18), speeds);
            }
        }
    }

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
            assertEquals(group == 159 ? 368 : 376, spm.getPageData().size());
            if (group == 160) {
                assertEquals(List.of(280), spm.getAnimData().get(139).getPatData().get(0).getPageNo());
                assertEquals(List.of(368), spm.getAnimData().get(147).getPatData().get(0).getPageNo());
                for (int facing = 0; facing < 8; facing++) {
                    var shell = spm.getPageData().get(280 + facing);
                    var field = spm.getPageData().get(368 + facing);
                    assertEquals(shell.getChipData(), field.getChipData());
                    assertEquals(shell.getHitFlag(), field.getHitFlag());
                    for (int i = 0; i < 3; i++) {
                        var inner = shell.getHitRects().get(i).getHitRect();
                        var outer = field.getHitRects().get(i).getHitRect();
                        assertEquals(List.of(-132, -90, 132, 96),
                                List.of(inner.getLeft(), inner.getTop(), inner.getRight(), inner.getBottom()));
                        assertEquals(List.of(-280, -220, 280, 220),
                                List.of(outer.getLeft(), outer.getTop(), outer.getRight(), outer.getBottom()));
                    }
                }
                checkWorld((Waz) io.parse(dir.resolve("Leviathan2.waz").toString(), "windows-31j").getData());
            }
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
