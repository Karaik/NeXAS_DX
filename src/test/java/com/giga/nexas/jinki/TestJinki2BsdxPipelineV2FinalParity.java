package com.giga.nexas.jinki;

import com.giga.nexas.dto.bsdx.waz.generator.WazGenerator;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.transfer.jinki2bsdx.Jinki2BsdxSingleRunner;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftResult;
import com.giga.nexas.transfer.jinki2bsdx.v2.Jinki2BsdxTransferV2;
import com.giga.nexas.transfer.jinki2bsdx.v2.output.OutputManifestComparator;
import com.giga.nexas.transfer.jinki2bsdx.v2.graft.AkaoHitEnhancement;
import com.giga.nexas.transfer.util.BattleVoiceEligibilityPatches;
import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;

public class TestJinki2BsdxPipelineV2FinalParity {

    @TempDir
    Path tempDir;

    @Test
    public void jinkiPipelineV2_shouldMatchOldPipelineFinalOutputsAndPackedContents() throws IOException {
        AkaoGraftRequest oldRequest = new AkaoGraftRequest();
        oldRequest.setExeOutputDir(tempDir.resolve("v1"));
        oldRequest.setPatchMenuData(true);
        AkaoGraftResult oldResult = new Jinki2BsdxSingleRunner().run(oldRequest);
        Path oldPacCopy = copyPac(oldResult.getPacPackPlan().getOutputPacPath(), tempDir.resolve("old-update3.pac"));

        AkaoGraftRequest v2Request = new AkaoGraftRequest();
        v2Request.setExeOutputDir(tempDir.resolve("v2"));
        v2Request.setPatchMenuData(true);
        AkaoGraftResult v2Result = Jinki2BsdxTransferV2.process(v2Request);
        Path v2PacCopy = copyPac(v2Result.getPacPackPlan().getOutputPacPath(), tempDir.resolve("v2-update3.pac"));

        Assertions.assertEquals(
                oldResult.getJinkiPackage().getSpmByFileName().keySet(),
                v2Result.getJinkiPackage().getSpmByFileName().keySet(),
                "V2 source loader should preserve JINKI SPM registry"
        );
        Assertions.assertEquals(
                oldResult.getJinkiPackage().getWazByFileName().keySet(),
                v2Result.getJinkiPackage().getWazByFileName().keySet(),
                "V2 source loader should preserve JINKI WAZ registry"
        );
        Assertions.assertEquals(
                oldResult.getBsdxBaseline().getSpmByFileName().keySet(),
                v2Result.getBsdxBaseline().getSpmByFileName().keySet(),
                "V2 baseline loader should preserve BSDX SPM registry"
        );
        Assertions.assertEquals(
                oldResult.getBsdxBaseline().getWazByFileName().keySet(),
                v2Result.getBsdxBaseline().getWazByFileName().keySet(),
                "V2 baseline loader should preserve BSDX WAZ registry"
        );
        Assertions.assertEquals(
                oldResult.getImportPlan(),
                v2Result.getImportPlan(),
                "V2 import/resource-closure plan should match old pipeline import plan"
        );
        Assertions.assertEquals(
                oldResult.getGrpAppendPlan(),
                v2Result.getGrpAppendPlan(),
                "V2 GRP append/mapping plan should match old pipeline GRP append plan"
        );
        Assertions.assertEquals(
                oldResult.getReboundAkaoMek().getMekBasicInfo(),
                v2Result.getReboundAkaoMek().getMekBasicInfo(),
                "V2 rebound MEK basic info should match old pipeline"
        );
        Assertions.assertEquals(
                oldResult.getReboundAkaoMek().getMekWeaponInfoMap().keySet(),
                v2Result.getReboundAkaoMek().getMekWeaponInfoMap().keySet(),
                "V2 rebound MEK weapon keys should match old pipeline"
        );
        Assertions.assertEquals(
                oldResult.getReboundAkaoWaz().getSkillList().size(),
                v2Result.getReboundAkaoWaz().getSkillList().size(),
                "V2 rebound WAZ skill count should match old pipeline"
        );
        Assertions.assertEquals(
                oldResult.getReboundAkaoWaz().getSkillList().stream().map(skill -> skill.getSkillNameEnglish()).toList(),
                v2Result.getReboundAkaoWaz().getSkillList().stream().map(skill -> skill.getSkillNameEnglish()).toList(),
                "V2 rebound WAZ skill keys should match old pipeline"
        );

        checkExecutable(oldResult, v2Result);
        checkAkaoAssets(oldResult.getImportedAssetSet().getOutputRootDir(),
                v2Result.getImportedAssetSet().getOutputRootDir());

        Path oldUnpacked = unpackPac(oldPacCopy);
        Path v2Unpacked = unpackPac(v2PacCopy);
        checkAkaoAssets(oldUnpacked, v2Unpacked);
    }

    private static void checkExecutable(AkaoGraftResult legacy, AkaoGraftResult v2) throws IOException {
        // V2 已恢复原生 CRT 和无语音 NPC 的资格判断，这两处不能再按旧程序验收。
        byte[] expected = Files.readAllBytes(legacy.getExePatchPlan().getOutputExePath());
        var hex = HexFormat.of();
        replace(expected, 0x2789F8, hex.parseHex("c390"), hex.parseHex("8bff"));
        replace(expected, 0x20C2CD, hex.parseHex("9090eb06"), hex.parseHex("84c07506"));
        for (var site : BattleVoiceEligibilityPatches.sites()) {
            replace(expected, site.offset(), site.expectedBytes(), site.targetBytes());
        }
        Assertions.assertArrayEquals(expected, Files.readAllBytes(v2.getExePatchPlan().getOutputExePath()));
        var oldSites = legacy.getExePatchPlan().getTargetOffsets().stream()
                .filter(s -> !s.startsWith("0x2789F8:")).map(s -> s.split(":")[0]).toList();
        var newSites = v2.getExePatchPlan().getTargetOffsets().stream().map(s -> s.split(":")[0]).toList();
        var expectedSites = new java.util.ArrayList<>(oldSites);
        BattleVoiceEligibilityPatches.sites().forEach(site -> expectedSites.add(String.format("0x%06X", site.offset())));
        Assertions.assertEquals(expectedSites, newSites);
    }

    private static void replace(byte[] bytes, int offset, byte[] from, byte[] to) {
        Assertions.assertEquals(from.length, to.length);
        Assertions.assertArrayEquals(from, Arrays.copyOfRange(bytes, offset, offset + from.length));
        System.arraycopy(to, 0, bytes, offset, to.length);
    }

    private void checkAkaoAssets(Path oldRoot, Path v2Root) throws IOException {
        // 只允许强化版六个命中字节和初始器的一次集中线。散件和解包分别验证。
        var diff = new OutputManifestComparator().compareDirectories(oldRoot, v2Root, true);
        Assertions.assertTrue(diff.getMissingFiles().isEmpty() && diff.getExtraFiles().isEmpty(),
                () -> diff.allDifferences().toString());
        // 单机体 JINKI 层只写英文名，后续多角色合包时才添加赤緒.waz 别名。
        Assertions.assertFalse(Files.exists(oldRoot.resolve("赤緒.waz")));
        Assertions.assertEquals(Set.of("Akao.waz"), Set.copyOf(diff.getDifferentFiles()));
        for (String file : diff.getDifferentFiles()) {
            byte[] original = Files.readAllBytes(oldRoot.resolve(file));
            byte[] expected = original.clone();
            AkaoHitEnhancement.applyToCopy(expected);
            int count = 0;
            for (int i = 0; i < original.length; i++) if (original[i] != expected[i]) count++;
            Assertions.assertEquals(6, count, file);
            byte[] generated = Files.readAllBytes(v2Root.resolve(file));
            var actual = new WazParser().parse(generated, file, "windows-31j");
            var init = actual.getSkillList().get(32);
            Assertions.assertEquals("イニシャライザ", init.getSkillNameJapanese());
            var units = init.getPhasesInfo().get(0).getSkillUnitCollection();
            var lines = units.stream().filter(u -> u.getUnitQuantity() == 64).toList();
            Assertions.assertEquals(1, lines.size());
            Assertions.assertEquals(1, lines.get(0).getSkillInfoObjectList().size());
            Assertions.assertEquals(14, lines.get(0).getSkillInfoObjectList().get(0).getStartFrame());
            units.remove(lines.get(0));
            var normalized = tempDir.resolve("akao-without-init-lines.waz");
            new WazGenerator().generate(normalized.toString(), actual, "windows-31j");
            Assertions.assertArrayEquals(expected, Files.readAllBytes(normalized), file);
        }
    }

    private Path copyPac(Path sourcePac, Path targetPac) throws IOException {
        Assertions.assertNotNull(sourcePac, "pac path should not be null");
        Assertions.assertTrue(Files.exists(sourcePac), "pac should exist: " + sourcePac);
        Files.copy(sourcePac, targetPac);
        return targetPac;
    }

    private Path unpackPac(Path pacPath) throws IOException {
        Path unpackDir = siblingWithoutExtension(pacPath);
        deleteRecursively(unpackDir);
        PacUtil.unpack(pacPath.toString(), tempDir);
        Assertions.assertTrue(Files.exists(unpackDir), "unpacked folder should exist: " + unpackDir);
        return unpackDir;
    }

    private Path siblingWithoutExtension(Path file) {
        String fileName = file.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        return file.resolveSibling(baseName);
    }

    private void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            for (Path path : stream.sorted((left, right) -> right.compareTo(left)).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
