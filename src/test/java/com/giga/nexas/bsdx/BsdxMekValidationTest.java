package com.giga.nexas.bsdx;

import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.support.HellEditorReferenceService;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.checker.MekChecker;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.exception.OperationException;
import com.giga.nexas.io.BinaryReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class BsdxMekValidationTest {
    private static final String ENCODING = "windows-31j";
    private static final Path SAMPLE = Path.of("src/main/resources/game/bsdx/mek/Noi.mek");
    private final MekParser parser = new MekParser();

    @Test
    void rejectsAnyInvalidOffsetBeforeACopy() throws Exception {
        byte[] raw = Files.readAllBytes(SAMPLE);
        var mek = parser.parse(raw, "Noi.mek", ENCODING);
        assertFalse(MekChecker.checkMek(mek, raw));
        var head = mek.getMekHead();
        int second = head.getSequence2();
        head.setSequence2(head.getSequence3() + 1);
        assertTrue(MekChecker.checkMek(mek, raw));
        head.setSequence2(second);
        head.setSequence6(Integer.MAX_VALUE);
        assertTrue(MekChecker.checkMek(mek, raw));
        head.setSequence6(Integer.MIN_VALUE);
        assertTrue(MekChecker.checkMek(mek, raw));
        assertTrue(MekChecker.checkMek(new Mek(), raw));
        assertTrue(MekChecker.checkMek(null, null));
    }

    @Test
    void fullAndLightReadersValidateTheEntireLayoutBeforeTrustingAnyOffset(@TempDir Path temp) throws Exception {
        byte[] source = Files.readAllBytes(SAMPLE);
        var head = parser.parse(source, "Noi.mek", ENCODING).getMekHead();
        for (int i = 0; i < 6; i++) {
            for (int offset : new int[]{Integer.MIN_VALUE, -1, 0, source.length, Integer.MAX_VALUE}) {
                invalidHeader(changed(source, Integer.BYTES * i, offset), temp);
            }
        }
        invalidHeader(changed(source, 0, 25), temp);
        invalidHeader(changed(source, 4, head.getSequence2() - 1), temp);
        invalidHeader(changed(source, 12, head.getSequence3()), temp);
        invalidHeader(changed(source, 16, head.getSequence4()), temp);
        invalidHeader(changed(source, 20, head.getSequence5() + 8), temp);
        invalidHeader(Arrays.copyOf(source, source.length - 1), temp);
        byte[] truncated = Arrays.copyOf(source, 23);
        assertThrows(OperationException.class, () -> parser.parse(truncated, "short", ENCODING));
        assertThrows(OperationException.class, () -> parser.readBasicInfo(truncated, ENCODING));
        assertThrows(OperationException.class, () -> parser.readBasicInfo((byte[]) null, ENCODING));
    }

    @Test
    void basicStringsCannotCrossIntoThePairBlock() throws Exception {
        byte[] raw = Files.readAllBytes(SAMPLE);
        int startOfPairs = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
        Arrays.fill(raw, MekChecker.HEADER_BYTES, startOfPairs, (byte) 'X');
        assertThrows(OperationException.class, () -> parser.parse(raw, "broken.mek", ENCODING));
        assertThrows(OperationException.class, () -> parser.readBasicInfo(raw, ENCODING));
    }

    @Test
    void oversizedAndNegativeSectionCountsAreRejectedWithoutAllocatingFromThem() throws Exception {
        var raw = Files.readAllBytes(SAMPLE);
        var original = parser.parse(raw, "Noi.mek", ENCODING);
        var head = original.getMekHead();
        var seventh = original.getMekMaterialBlock().getEntries().get(6);
        int extra = head.getSequence6() + seventh.getOffset() + seventh.getLength();
        var reader = new BinaryReader(raw);
        reader.seek(head.getSequence5() + 4);
        int emotions = reader.readInt();
        for (int i = 0; i < emotions * 2; i++) reader.readNullTerminatedString();
        int slotCountOffset = reader.getPosition();
        int slots = reader.readInt();
        assertTrue(slots > 0);
        for (int i = 0; i < slots * 2; i++) reader.readNullTerminatedString();
        int firstVoiceCell = reader.getPosition();
        for (int position : new int[]{head.getSequence3(), head.getSequence4(), head.getSequence5() + 4,
                slotCountOffset, firstVoiceCell, head.getSequence6(), head.getSequence6() + 4, extra}) {
            for (int count : new int[]{-1, Integer.MAX_VALUE}) {
                byte[] malformed = changed(raw, position, count);
                assertThrows(OperationException.class, () -> parser.parse(malformed, "bad.mek", ENCODING));
                assertEquals(original.getMekBasicInfo(), parser.readBasicInfo(malformed, ENCODING));
            }
        }
        var nonAdvancing = changed(raw, slotCountOffset, 0);
        var error = assertThrows(OperationException.class, () -> parser.parse(nonAdvancing, "bad.mek", ENCODING));
        assertTrue(error.getMessage().contains("empty voice table"));
    }

    @Test
    void referenceNamesUseTheActiveFirstBlockAndFallBackIfThatBlockIsDamaged(@TempDir Path temp) throws Exception {
        var source = Files.readAllBytes(SAMPLE);
        var full = parser.parse(source, "Noi.mek", ENCODING);
        var reader = new BinaryReader(source);
        reader.seek(MekChecker.HEADER_BYTES);
        reader.readNullTerminatedString();
        int english = reader.getPosition();
        byte[] replacement = "機体!".getBytes(StandardCharsets.UTF_8);
        assertEquals(replacement.length, reader.readNullTerminatedString().length());
        byte[] overlay = changed(source, full.getMekHead().getSequence6(), Integer.MAX_VALUE);
        System.arraycopy(replacement, 0, overlay, english, replacement.length);

        Files.copy(Path.of("src/main/resources/game/bsdx/grp/MekaGroup.grp"), temp.resolve("MekaGroup.grp"));
        Files.copy(SAMPLE, temp.resolve("Noi.mek"));
        Path override = Files.write(Files.createDirectory(temp.resolve("mod")).resolve("Noi.mek"), overlay);
        var session = BsdxOverlayResourceSession.open(temp);
        var service = new HellEditorReferenceService();
        var unit = service.loadReferenceData(session, ENCODING).getMekaByIndex().get(21);
        assertEquals(full.getMekBasicInfo().getMekName(), unit.getDisplayName());
        assertEquals("機体!", unit.getDisplayNameEnglish());
        assertEquals("機体!", parser.readBasicInfo(override, ENCODING).getMekNameEnglish());

        Files.write(override, Arrays.copyOf(source, 8));
        var fallback = service.loadReferenceData(session, ENCODING).getMekaByIndex().get(21);
        assertEquals("Noi", fallback.getDisplayName());
        assertNull(fallback.getDisplayNameEnglish());
        Files.delete(override); // No file handles retained, including the truncated-header error path.
        assertArrayEquals(source, Files.readAllBytes(temp.resolve("Noi.mek")));
    }

    private void invalidHeader(byte[] bytes, Path temp) throws Exception {
        assertThrows(OperationException.class, () -> parser.parse(bytes, "corrupt.mek", ENCODING));
        assertThrows(OperationException.class, () -> parser.readBasicInfo(bytes, ENCODING));
        var input = Files.write(temp.resolve("corrupt.mek"), bytes);
        assertThrows(OperationException.class, () -> parser.readBasicInfo(input, ENCODING));
    }

    private static byte[] changed(byte[] bytes, int position, int value) {
        return ByteBuffer.wrap(bytes.clone()).order(ByteOrder.LITTLE_ENDIAN).putInt(position, value).array();
    }
}
