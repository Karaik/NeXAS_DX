package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.batch.BatchMek;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LeviathanVoiceTest {
    private static final String ENCODING = "windows-31j";
    private static final Path ROOT = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources")).resolve("leviathan");
    private final BsdxBinService codec = new BsdxBinService();
    @TempDir Path output;

    private <T> T read(Path file, Class<T> type) throws IOException {
        return type.cast(codec.parse(file.toString(), ENCODING).getData());
    }

    private Path baseline() throws IOException {
        var metadata = new ObjectMapper().readTree(Path.of("target/bfe-second-builds/latest.json").toFile());
        return Path.of(metadata.required("assetRoot").asText());
    }

    @Test
    void roundTripBothPilotBanksAndPreloads() throws IOException {
        Path base = baseline(), media = ROOT.resolve("media"), actions = ROOT.resolve("actions");
        var catalog = new ObjectMapper().readTree(actions.resolve("actions.json").toFile()).required("characters");
        var table = read(base.resolve("BatVoice.grp"), BatVoiceGrp.class);
        for (int i = 0; i < 2; i++) {
            int group = 48 + i;
            String name = i == 0 ? "Leviathan" : "Leviathan2";
            String speaker = i == 0 ? "Reika" : "Renn";
            var spec = catalog.required(name.toLowerCase(Locale.ROOT));
            var mek = BatchMek.build(base, name, spec, 128 + i, 159 + i, group);
            var waz = read(actions.resolve(name + ".waz"), Waz.class);
            LeviathanVoice.install(table, mek, waz, name, media, output);
            var bank = table.getVoiceList().get(group);
            assertEquals(name.toUpperCase(Locale.ROOT), bank.getCharacterCodeName());
            assertEquals(i == 0 ? "橘 玲佳" : "水坂 憐", bank.getCharacterName());
            var voices = bank.getVoices();
            assertEquals(i == 0 ? 15 : 14, voices.size());
            for (var voice : voices) {
                String file = voice.getVoiceFileName() + ".ogg";
                assertTrue(file.matches(speaker + "[0-9]{4}_v1\\.ogg")
                        || i == 1 && file.matches("RennStory[0-9]{6}\\.ogg"));
                assertEquals(-1L, Files.mismatch(media.resolve(name).resolve(file), output.resolve(file)));
            }
            var actionFile = output.resolve(name + ".waz");
            var mekFile = output.resolve(name + ".mek");
            codec.generate(actionFile.toString(), waz, ENCODING);
            codec.generate(mekFile.toString(), mek, ENCODING);
            var parsed = read(actionFile, Waz.class);
            var installed = read(mekFile, Mek.class);
            assertEquals(i == 0 ? "REIKA TACHIBANA" : "REN MIZUSAKA", installed.getMekBasicInfo().getPilotNameRoma());
            assertEquals(mek.getMekVoiceInfo(), installed.getMekVoiceInfo());
            assertEquals(group, installed.getMekVoiceInfo().getVersion());
            VoiceAssertions.checkPreloads(installed, parsed, group, voices.size(), 50, i == 0 ? 12 : 3);
            var nativeRows = installed.getMekVoiceInfo().getTable();
            for (int t = 0; t < nativeRows.size(); t++) {
                String type = table.getVoiceTypeList().get(t).getVoiceTypeCodeName();
                for (var cell : nativeRows.get(t)) {
                    if ("ENTER".equals(type)) {
                        assertEquals(speaker + "0901", voices.get(cell.get(0).getGroupId()).getVoiceCodeName());
                    }
                    if ("COMBOEND".equals(type)) {
                        assertEquals(10, t);
                        assertEquals(4, cell.size(), speaker + " must support all damage tiers after a combo");
                        if (i == 1) {
                            assertEquals(List.of("RennStory108472", "RennStory109682", "RennStory108472", "RennStory109682"),
                                    cell.stream().map(e -> voices.get(e.getGroupId()).getVoiceCodeName()).toList());
                        }
                    }
                    if (i == 1 && "COUNTER".equals(type)) assertTrue(cell.isEmpty());
                    if (i == 1 && Set.of("ESCAPE", "LOCKON").contains(type)) {
                        assertEquals(1, cell.size());
                        assertEquals("ESCAPE".equals(type) ? "RennStory108491" : "RennStory109196",
                                voices.get(cell.get(0).getGroupId()).getVoiceCodeName());
                    }
                }
            }
            checkCalls(parsed, voices, i == 1);
        }
        Path file = output.resolve("BatVoice.grp");
        codec.generate(file.toString(), table, ENCODING);
        var result = read(file, BatVoiceGrp.class);
        assertEquals(50, result.getVoiceList().size());
        assertEquals(table.getVoiceList(), result.getVoiceList());
        assertEquals(read(base.resolve("BatVoice.grp"), BatVoiceGrp.class).getVoiceList(),
                result.getVoiceList().subList(0, 48));
    }

    private static void checkCalls(Waz waz, List<BatVoiceGrp.BatVoice> voices, boolean renn) {
        var expected = renn ? Set.of(12, 13, 14) : Set.of(0, 1, 2, 3, 5, 6, 7, 8, 9, 12, 13, 16);
        for (int seq = 12; seq < waz.getSkillList().size(); seq++) {
            int row = seq - 12;
            var phases = waz.getSkillList().get(seq).getPhasesInfo();
            int calls = 0;
            for (int p = 0; p < phases.size(); p++) {
                for (var unit : phases.get(p).getSkillUnitCollection()) {
                    if (unit.getUnitQuantity() != 53) continue;
                    for (var obj : unit.getSkillInfoObjectList()) {
                        calls++;
                        var event = (CEventVoice) obj;
                        assertEquals(row < 2 ? 2 : 0, p);
                        int frame = row < 2 || row >= 12 ? 0 : row == 7 ? 4 : 8;
                        assertEquals(frame, event.getStartFrame());
                        assertEquals(frame, event.getEndFrame());
                        var names = new ArrayList<String>();
                        int chance = 0;
                        for (var bytes : event.getByteDataList()) {
                            var tuple = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                            names.add(voices.get(tuple.getInt(4)).getVoiceCodeName());
                            chance += tuple.getInt(8);
                        }
                        assertEquals(row >= 12 ? 100 : row < 2 || row == 8 ? 20 : 10, chance);
                        if (renn) assertEquals(List.of(row == 12 ? "Renn0402" : "Renn0401"), names);
                        else if (row == 16) assertEquals(List.of("Reika0301"), names);
                        else if (row >= 12) assertEquals(List.of("Reika0401", "Reika0402"), names);
                        else assertEquals(List.of("Reika0101", "Reika0102", "Reika0103"), names);
                    }
                }
            }
            assertEquals(expected.contains(row) ? 1 : 0, calls, "Unexpected or repeated call at row " + row);
        }
    }

    @Test
    void rejectWrongRennSpeakerOrChangedClipBeforePublishing() throws IOException {
        var json = new ObjectMapper();
        var media = ROOT.resolve("media/Leviathan2");
        var index = json.readTree(media.resolve("renn-story.json").toFile());
        var path = output.resolve("renn-story.json");
        var cue = (com.fasterxml.jackson.databind.node.ObjectNode) index.required("clips").get(0);
        cue.put("speaker", 0);
        json.writeValue(path.toFile(), index);
        assertThrows(IOException.class, () -> LeviathanVoice.addRennStory(new TrioVoice.Bank(), output,
                output.resolve("unpublished")));
        cue.put("speaker", 6);
        json.writeValue(path.toFile(), index);
        Files.writeString(output.resolve(cue.required("audio").asText()), "wrong clip");
        assertThrows(IOException.class, () -> LeviathanVoice.addRennStory(new TrioVoice.Bank(), output,
                output.resolve("unpublished")));
        assertFalse(Files.exists(output.resolve("unpublished")));
    }

    @Test
    void rejectWrongPilotAndOutOfOrderGroupsBeforeWriting() throws IOException {
        var table = read(baseline().resolve("BatVoice.grp"), BatVoiceGrp.class);
        assertThrows(IOException.class, () -> LeviathanVoice.install(table, new Mek(), new Waz(),
                "Leviathan2", ROOT.resolve("media"), output));
        Path fake = Files.createDirectories(output.resolve("Leviathan"));
        var source = ROOT.resolve("media/Leviathan/media.json");
        Files.writeString(fake.resolve("media.json"), Files.readString(source).replace("Reika", "Renn"));
        assertThrows(IOException.class, () -> LeviathanVoice.install(table, new Mek(), new Waz(),
                "Leviathan", output, output));
        assertEquals(48, table.getVoiceList().size());
        try (var files = Files.list(output)) {
            assertEquals(List.of(fake), files.toList());
        }
    }
}
