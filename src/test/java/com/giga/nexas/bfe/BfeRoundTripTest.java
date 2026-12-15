package com.giga.nexas.bfe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.dto.bfe.BfeEquipmentInfo;
import com.giga.nexas.dto.bfe.BfeVoiceBank;
import com.giga.nexas.dto.bfe.BfeWaz;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BfeRoundTripTest {
    private static final Path ROOT = Path.of("src/main/resources/game/bfe");
    private static final Path PS2 = ROOT.resolve("ps2");
    private static final Path PC = ROOT.resolve("pc");
    private static final Charset GBK = Charset.forName("GBK");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static <T extends Bfe> T roundTrip(Path path, T actual, Class<T> type) throws IOException {
        T restored = MAPPER.readValue(MAPPER.writeValueAsBytes(actual), type);
        assertArrayEquals(Files.readAllBytes(path), restored.toBytes(), path.toString());
        return restored;
    }

    @Test
    void readsBothNamesAndPreservesAllVariableLengthRecords() throws IOException {
        Path jp = PS2.resolve("waz/TOORU.WAZ");
        Path cn = PC.resolve("waz/TOORU.WAZ");
        Path tama = PS2.resolve("dat/Tama.dat");
        BfeWaz waz = roundTrip(jp, BfeWaz.read(jp), BfeWaz.class);
        BfeWaz localized = roundTrip(cn, BfeWaz.read(cn, GBK), BfeWaz.class);
        assertEquals(213, waz.getActions().size());
        assertEquals(213, localized.getActions().size());
        assertEquals("ｱｰﾑｼﾞｬﾌﾞ", waz.getActions().get(0).getName());
        assertEquals("轻拳", localized.getActions().get(0).getName());
        assertEquals(453, roundTrip(tama, BfeWaz.read(tama), BfeWaz.class).getActions().size());
        BfeWaz.Action jab = waz.getActions().get(2);
        BfeWaz.Voice voice = jab.getPhases().get(0).getEvents().get(1).getVoice();
        assertEquals(0, voice.getCategory());
        assertEquals(0, voice.getChoice());
        assertEquals(30, voice.getProbability());
        assertEquals(4, jab.getLoops().size());
        voice.setProbability(73);
        byte[] expected = Files.readAllBytes(jp);
        int delta = 0;
        byte[] changed = waz.toBytes();
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] != changed[i]) {
                assertEquals(30, expected[i]);
                assertEquals(73, changed[i]);
                delta++;
            }
        }
        assertEquals(1, delta);
        assertEquals(73, BfeWaz.parse(changed, "waz", Bfe.JAPANESE).getActions().get(2)
                .getPhases().get(0).getEvents().get(1).getVoice().getProbability());
        voice.setProbability(300);
        assertThrows(IllegalArgumentException.class, waz::toBytes);
    }

    @Test
    void fixedWidthTextRetainsUnusedBytesAndDoesNotTruncateEdits() throws IOException {
        Path jp = PS2.resolve("dat/EquipmentInfo.DAT");
        Path cn = PC.resolve("dat/EquipmentInfo.DAT");
        BfeEquipmentInfo equipment = roundTrip(jp, BfeEquipmentInfo.read(jp), BfeEquipmentInfo.class);
        assertEquals(85, equipment.getDescriptions().size());
        assertTrue(equipment.getDescriptions().get(0).startsWith("出の早いパンチ"));
        assertEquals(85, roundTrip(cn, BfeEquipmentInfo.read(cn, GBK), BfeEquipmentInfo.class).getDescriptions().size());
        equipment.getDescriptions().set(0, "速いパンチ");
        assertEquals("速いパンチ", BfeEquipmentInfo.parse(equipment.toBytes(), Bfe.JAPANESE).getDescriptions().get(0));
        equipment.getDescriptions().set(0, "長".repeat(121));
        assertThrows(IllegalArgumentException.class, equipment::toBytes);
        equipment.getDescriptions().set(0, "x\u0000y");
        assertThrows(IllegalArgumentException.class, equipment::toBytes);
    }

    @Test
    void preservesBothVoiceBanksAndEmptySlotsAtTheirOriginalIndices() throws IOException {
        for (String file : new String[]{"TOORU.DAT", "TOORU2.DAT"}) {
            Path path = PS2.resolve("dat").resolve(file);
            BfeVoiceBank bank = roundTrip(path, BfeVoiceBank.read(path), BfeVoiceBank.class);
            assertEquals(48, bank.getSlots().size());
            assertEquals(file.equals("TOORU.DAT") ? 20 : 9, bank.getSlots().stream().filter(s -> !s.isEmpty()).count());
            assertEquals("", bank.getSlots().get(32));
            assertEquals(file.equals("TOORU.DAT") ? "Tooru0801.wav" : "Tooru0811.wav", bank.getSlots().get(36));
            bank.getSlots().set(32, "Test.wav");
            assertEquals("Test.wav", BfeVoiceBank.parse(bank.toBytes(), Bfe.JAPANESE).getSlots().get(32));
            bank.getSlots().remove(0);
            assertThrows(IllegalArgumentException.class, bank::toBytes);
        }
    }
}
