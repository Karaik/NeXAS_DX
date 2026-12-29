package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.service.BsdxBinService;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Real-asset check. Run after generating the Tooru stage and the trio source directories. */
public class TrioMekTest {
    public static void main(String[] args) throws IOException {
        new TrioMekTest().roundTripTrio();
    }

    @Test
    void roundTripTrio() throws IOException {
        var json = new ObjectMapper();
        Path baseline = Path.of(json.readTree(Path.of("target/bfe-playable-builds/latest.json").toFile())
                .required("assetRoot").asText());
        var trio = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"))
                .resolve("trio");
        var actions = json.readTree(trio.resolve("actions/actions.json").toFile());
        var output = Files.createDirectories(Path.of("target/bfe-trio-tmp/actions/v4/mek-test"));
        var codec = new BsdxBinService();
        Set<Integer> newSounds = new TreeSet<>();
        for (int i = 0; i < 3; i++) {
            String name = List.of("Genha", "Yagisawa", "Bachelor").get(i);
            JsonNode actor = actions.required("characters").required(name.toLowerCase(Locale.ROOT));
            Mek mek = BatchMek.build(baseline, name, actor, 122 + i, 152 + i, 42 + i);
            int count = List.of(24, 32, 29).get(i);
            assertEquals(count + 1, mek.getMekWeaponInfoMap().size());
            assertEquals(122 + i, mek.getMekBasicInfo().getWazFileSequence());
            assertEquals(152 + i, mek.getMekBasicInfo().getSpmFileSequence());
            assertEquals(26, mek.getMekBasicInfo().getSearchDashSpeed());
            assertEquals(2, mek.getMekWeaponInfoMap().get(count).getWeaponCategory());
            assertEquals(actor.required("initializer").asInt(), mek.getMekWeaponInfoMap().get(count).getWazSequence());
            if (name.equals("Bachelor")) {
                assertEquals(48, mek.getMekWeaponInfoMap().get(12).getStartPointWhenDemonstrate());
                assertEquals(48, mek.getMekWeaponInfoMap().get(22).getStartPointWhenDemonstrate());
                assertEquals(48, mek.getMekWeaponInfoMap().get(18).getStartPointWhenDemonstrate());
                assertEquals(100, mek.getMekWeaponInfoMap().get(7).getStartPointWhenDemonstrate());
            }
            for (var table : mek.getMekAiInfoList()) {
                for (var event : table.getCpuEventList()) {
                    if (event instanceof CCpuEventAttack attack) {
                        assertTrue(mek.getMekWeaponInfoMap().containsKey(attack.getMekWeaponInfoMapNo()));
                    }
                }
            }
            var block = mek.getMekMaterialBlock();
            assertEquals(10, block.getRegularEntries().size());
            assertEquals(count + 1, block.getTrailingEntries().size());
            assertEquals(count + 11, block.getEntries().size());
            for (int row = 0; row < block.getEntries().size(); row++) {
                var entry = block.getEntries().get(row);
                assertSame(row < 10 ? block.getRegularEntries().get(row)
                        : block.getTrailingEntries().get(row - 10), entry);
                assertEquals(156, entry.getSpriteGroups().size());
                assertEquals(82, entry.getSeGroups().size());
                assertEquals(45, entry.getVoiceGroups().size());
                assertTrue(entry.getVoiceGroups().stream().allMatch(g -> g.length == 0));
                assertEquals(0, entry.getSpriteGroups().get(136).length);
                if (row >= 10) assertTrue(entry.getSpriteGroups().get(152 + i).length > 0);
                Arrays.stream(entry.getSeGroups().get(37)).filter(s -> s >= 168).forEach(newSounds::add);
            }
            for (var slot : actor.required("loadout")) {
                assertEquals(0, mek.getMekWeaponInfoMap().get(slot.asInt()).getWeaponCategory());
            }
            assertEquals(1, mek.getMekWeaponInfoMap().get(actor.required("fc").asInt()).getWeaponCategory());
            assertTrue(block.getTrailingEntries().stream().anyMatch(e -> e.getSpriteGroups().get(155).length > 0));
            if (name.equals("Bachelor")) {
                assertTrue(block.getTrailingEntries().stream().anyMatch(e -> e.getSpriteGroups().get(6).length > 0));
            }
            Path file = output.resolve(name + ".mek");
            Path back = output.resolve(name + "-regen.mek");
            codec.generate(file.toString(), mek, "windows-31j");
            var parsed = (Mek) codec.parse(file.toString(), "windows-31j").getData();
            assertEquals(count + 11, parsed.getMekMaterialBlock().getEntries().size());
            assertEquals(mek.getMekBasicInfo(), parsed.getMekBasicInfo());
            codec.generate(back.toString(), parsed, "windows-31j");
            assertEquals(-1L, Files.mismatch(file, back));
            System.out.printf("%s: %d skills + initializer, %d bytes%n", name, count, Files.size(file));
        }
        Set<Integer> expected = new TreeSet<>();
        for (var sound : actions.required("se")) expected.add(sound.required("index").asInt());
        assertEquals(expected, newSounds);
    }
}
