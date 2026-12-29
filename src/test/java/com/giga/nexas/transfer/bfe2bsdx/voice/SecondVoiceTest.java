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
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class SecondVoiceTest {
    private static final String ENCODING = "windows-31j";
    private static final Path SECOND = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources")).resolve("second");
    private static final Path MEDIA = SECOND.resolve("media");
    private static final Path ACTIONS = SECOND.resolve("actions");
    private final BsdxBinService codec = new BsdxBinService();
    @TempDir Path output;

    private <T> T read(Path file, Class<T> type) throws IOException {
        return type.cast(codec.parse(file.toString(), ENCODING).getData());
    }

    private Path baseline() throws IOException {
        var metadata = new ObjectMapper().readTree(Path.of("target/bfe-trio-builds/latest.json").toFile());
        return Path.of(metadata.required("assetRoot").asText());
    }

    @Test
    void roundTripGroupsAndActions() throws IOException {
        var catalog = new ObjectMapper().readTree(ACTIONS.resolve("actions.json").toFile()).required("characters");
        Path base = baseline();
        var table = read(base.resolve("BatVoice.grp"), BatVoiceGrp.class);
        for (int i = 0; i < 3; i++) {
            int group = 45 + i;
            String name = List.of("Quwon", "Ayane", "Tukina").get(i);
            var spec = catalog.required(name.toLowerCase(Locale.ROOT));
            var mek = BatchMek.build(base, name, spec, 125 + i, 156 + i, group);
            var waz = read(ACTIONS.resolve(name + ".waz"), Waz.class);
            SecondVoice.install(table, mek, waz, name, MEDIA, output);
            var voices = table.getVoiceList().get(group).getVoices();
            assertEquals(List.of(16, 16, 25).get(i).intValue(), voices.size());
            assertEquals(group, mek.getMekVoiceInfo().getVersion());
            int enter = mek.getMekVoiceInfo().getTable().get(6).get(0).get(0).getGroupId();
            assertEquals(name + "0901_v1", voices.get(enter).getVoiceFileName());
            for (var voice : voices) {
                String file = voice.getVoiceFileName() + ".ogg";
                assertTrue(file.endsWith("_v1.ogg"));
                assertEquals(-1L, Files.mismatch(MEDIA.resolve(name).resolve(file), output.resolve(file)));
            }
            Path file = output.resolve(name + ".waz");
            codec.generate(file.toString(), waz, ENCODING);
            var parsed = read(file, Waz.class);
            Path mecha = output.resolve(name + ".mek");
            codec.generate(mecha.toString(), mek, ENCODING);
            var installed = read(mecha, Mek.class);
            assertEquals(mek.getMekVoiceInfo(), installed.getMekVoiceInfo());
            VoiceAssertions.checkPreloads(installed, parsed, group, voices.size(), 48, List.of(15, 26, 39).get(i));
            switch (name) {
                case "Quwon" -> {
                    single(parsed, voices, 5, 0, 0, "Quwon0401", 100);
                    single(parsed, voices, 13, 0, 0, "Quwon0402", 100);
                }
                case "Ayane" -> {
                    single(parsed, voices, 0, 0, 4, "Ayane0101", 10);
                    single(parsed, voices, 5, 0, 8, "Ayane0101", 10);
                    single(parsed, voices, 20, 2, 0, "Ayane0102", 20);
                    single(parsed, voices, 21, 0, 6, "Ayane0102", 20);
                    int row = table.getVoiceTypeList().stream().map(BatVoiceGrp.BatVoiceTypeGroup::getVoiceTypeCodeName)
                            .toList().indexOf("REINFORCE");
                    int id = mek.getMekVoiceInfo().getTable().get(row).get(0).get(0).getGroupId();
                    assertEquals("Ayane0911", voices.get(id).getVoiceCodeName());
                }
                case "Tukina" -> {
                    single(parsed, voices, 9, 0, 0, "Tukina0201", 100);
                    for (int row : List.of(25, 26)) single(parsed, voices, row, 3, 0, "Tukina0311", 20);
                    for (int row : List.of(23, 37, 38, 39)) single(parsed, voices, row, 0, 0, "Tukina0411", 100);
                }
            }
        }
        var file = output.resolve("BatVoice.grp");
        codec.generate(file.toString(), table, ENCODING);
        var result = read(file, BatVoiceGrp.class);
        assertEquals(48, result.getVoiceList().size());
        assertEquals(table.getVoiceList(), result.getVoiceList());
        assertEquals(read(base.resolve("BatVoice.grp"), BatVoiceGrp.class).getVoiceList(),
                result.getVoiceList().subList(0, 45));
    }

    private static void single(Waz waz, List<BatVoiceGrp.BatVoice> voices, int row, int phase,
                               int frame, String name, int chance) {
        var event = waz.getSkillList().get(row + 12).getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 53).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventVoice.class::cast).findFirst().orElseThrow();
        assertEquals(frame, event.getStartFrame());
        assertEquals(frame, event.getEndFrame());
        assertEquals(1, event.getByteDataList().size());
        var tuple = ByteBuffer.wrap(event.getByteDataList().get(0)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(name, voices.get(tuple.getInt(4)).getVoiceCodeName());
        assertEquals(chance, tuple.getInt(8));
    }

    @Test
    void refuseWrongOrderAndExistingOutput() throws IOException {
        var table = read(baseline().resolve("BatVoice.grp"), BatVoiceGrp.class);
        assertThrows(IOException.class, () -> SecondVoice.install(table, new Mek(), new Waz(), "Ayane", MEDIA, output));
        Path occupied = output.resolve("Quwon0401_v1.ogg");
        Files.writeString(occupied, "existing");
        var ex = assertThrows(IOException.class,
                () -> SecondVoice.install(table, new Mek(), new Waz(), "Quwon", MEDIA, output));
        assertTrue(ex.getMessage().contains(occupied.getFileName().toString()));
        assertEquals(45, table.getVoiceList().size());
        assertEquals("existing", Files.readString(occupied));
        assertTrue(Files.notExists(output.resolve("Quwon0101_v1.ogg")));
    }
}
