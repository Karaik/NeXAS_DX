package com.giga.nexas.stage.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.campaign.bfe.Ps2Opponents;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class CampaignProfilesTest {
    private static Path activeAssets() throws IOException {
        var receipt = Path.of("target/bfe-neko-builds/latest.json");
        assumeTrue(Files.isRegularFile(receipt), "Build Neko to test the final actor data");
        return Path.of(new ObjectMapper().readTree(receipt.toFile()).required("assetRoot").asText());
    }

    @Test
    void sourceAiIsIndependentOfEliteAndSurvivalAndCanBeRebuilt() throws Exception {
        var assets = activeAssets();
        var parser = new MekParser();
        for (int id : CampaignProfiles.actors(true)) {
            String name = CampaignProfiles.fileName(id);
            byte[] stock = Files.readAllBytes(assets.resolve(name));
            byte[] elite = CampaignProfiles.patch(id, stock, false);
            byte[] withSource = CampaignProfiles.patch(id, stock, true);
            assertArrayEquals(withSource, CampaignProfiles.patch(id, withSource, true), name);
            assertArrayEquals(elite, CampaignProfiles.patch(id, withSource, false), name);
            if (!Ps2Opponents.actors().contains(id)) {
                assertArrayEquals(elite, withSource, name);
                continue;
            }
            var mek = parser.parse(withSource, name, "windows-31j");
            var tables = mek.getMekAiInfoList();
            int slot = CampaignProfiles.bfeIndex(id);
            assertEquals(slot + 1, tables.size());
            assertEquals("HELL_EX", tables.get(slot - 1).getAiTypeEnglish());
            assertEquals("BFE_HELL", tables.get(slot).getAiTypeEnglish());
            var source = Ps2Opponents.forActor(id);
            var events = tables.get(slot).getCpuEventList();
            assertEquals(source.profile().moves().size(),
                    events.stream().filter(CCpuEventMove.class::isInstance).count(), name);
            var used = new HashSet<Integer>();
            var lead = new ArrayList<CCpuEventAttack>();
            int reactive = 0;
            for (var event : events) {
                if (!(event instanceof CCpuEventAttack attack)) continue;
                int index = attack.getMekWeaponInfoMapNo();
                var arm = mek.getMekWeaponInfoMap().get(index);
                assertNotNull(arm, name);
                assertEquals(0, arm.getWeaponIdentifier() & 2);
                used.add(index);
                if (attack.getActivationProbabilityWhenCounter() > 0) reactive++;
                else if (attack.getInt26() != 0xc0) lead.add(attack);
            }
            assertEquals(source.profile().counters().size(), reactive, name);
            assertEquals(source.profile().attacks().size(), lead.size(), name);
            for (int i = 0; i < lead.size(); i++) {
                var attack = source.profile().attacks().get(i);
                assertEquals(source.weapons().get(attack.skills().get(0)).slot(), lead.get(i).getMekWeaponInfoMapNo());
                assertEquals(attack.near(), lead.get(i).getActivationRangeMin());
                assertEquals(attack.far() >= 9999 ? -999 : attack.far(), lead.get(i).getActivationRangeMax());
            }
            for (var w : source.weapons().values()) assertTrue(used.contains(w.slot()), name + w.name());
        }
    }

    @Test
    void willNotReplaceSomeoneElsesLastTable() throws Exception {
        var source = Files.readAllBytes(activeAssets().resolve("kiyoka.mek"));
        var patched = CampaignProfiles.patch(124, source, true);
        int start = new String(patched, StandardCharsets.ISO_8859_1).lastIndexOf("BFE_HELL");
        assertTrue(start > 0);
        patched[start] = 'Z';
        assertThrows(IOException.class, () -> CampaignProfiles.patch(124, patched, true));
    }
}
