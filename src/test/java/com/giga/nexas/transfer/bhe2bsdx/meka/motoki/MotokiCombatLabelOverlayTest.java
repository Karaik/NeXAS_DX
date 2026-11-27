package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.CombatWeaponLabels;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;
import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BHE_COMBAT_LABEL_RECEIPT", matches = ".+")
class MotokiCombatLabelOverlayTest {
    @Test
    void exportCorrectedMeks(@TempDir Path work) throws Exception {
        Path target = Path.of("target").toRealPath();
        assertTrue(work.toRealPath().startsWith(target.resolve("bhe-tmp")));
        Path receipt = Path.of(System.getenv("BHE_COMBAT_LABEL_RECEIPT")).toRealPath();
        assertTrue(receipt.startsWith(target));
        var json = new ObjectMapper();
        var build = json.readTree(receipt.toFile());
        assertEquals(receipt.getParent(), Path.of(build.required("buildRoot").asText()).toRealPath());
        var owner = json.readTree(receipt.getParent().resolve(".bhe-playable-owned.json").toFile());
        assertEquals("COMPLETE", owner.required("state").asText());
        assertEquals(owner.required("receiptSha256").asText(), sha(Files.readAllBytes(receipt)));

        var codec = new BsdxBinService();
        Path flat = Files.createDirectory(work.resolve("flat"));
        var facts = new LinkedHashMap<String, Object>();
        for (String file : List.of("Yuri.mek", "Nagi.mek", "Motoki.mek")) {
            Path input = Path.of(build.required("assetRoot").asText()).resolve(file).toRealPath();
            assertTrue(input.startsWith(receipt.getParent()));
            byte[] before = Files.readAllBytes(input);
            var mek = (Mek) codec.parse(input.toString(), "windows-31j").getData();
            var names = new LinkedHashMap<Integer, String>();
            mek.getMekWeaponInfoMap().forEach((slot, weapon) -> names.put(slot, weapon.getWeaponName()));
            CombatWeaponLabels.apply(file, mek);
            Path candidate = flat.resolve(file);
            codec.generate(candidate.toString(), mek, "windows-31j");

            var back = (Mek) codec.parse(candidate.toString(), "windows-31j").getData();
            var renamed = new ArrayList<Map<String, Object>>();
            for (var entry : back.getMekWeaponInfoMap().entrySet()) {
                String old = names.get(entry.getKey());
                String current = entry.getValue().getWeaponName();
                if (!old.equals(current)) {
                    renamed.add(Map.of("slot", entry.getKey(), "before", old, "after", current));
                    entry.getValue().setWeaponName(old);
                }
            }
            assertFalse(renamed.isEmpty());
            Path restored = work.resolve(file);
            codec.generate(restored.toString(), back, "windows-31j");
            assertArrayEquals(before, Files.readAllBytes(restored), "Restoring the labels must reproduce the original file");
            assertArrayEquals(before, Files.readAllBytes(input));
            facts.put(file, Map.of("sourceSha256", sha(before), "candidateSha256", sha(Files.readAllBytes(candidate)), "renamed", renamed));
        }

        PacUtil.pack(flat.toString(), "4", work);
        Path packed = work.resolve("flat.pacNew");
        PacDeliveryVerifier.verify(flat, packed);
        String name = System.getenv("BHE_COMBAT_LABEL_OUTPUT");
        assertNotNull(name);
        assertTrue(name.matches("[A-Za-z0-9_-]+"));
        Path root = target.resolve("bhe-background-tests").toRealPath();
        assertTrue(root.startsWith(target));
        Path output = Files.createDirectory(root.resolve(name));
        var manifest = Map.of("baseReceipt", receipt.toString(), "basePacSha256", build.required("pacSha256").asText(),
                "mekFiles", facts, "overlaySha256", sha(Files.readAllBytes(packed)));
        Files.writeString(output.resolve("manifest.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(manifest));
        Files.move(packed, output.resolve("Update5.pac"));
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
