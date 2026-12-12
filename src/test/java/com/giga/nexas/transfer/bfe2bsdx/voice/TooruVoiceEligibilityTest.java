package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.giga.nexas.transfer.util.BattleVoiceEligibilityPatches;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TooruVoiceEligibilityTest {
    private static byte[] original() throws IOException {
        return Files.readAllBytes(Path.of("src/main/resources/bsdx_game/BaldrSky.exe"));
    }

    @Test
    void onlyTooruReusesTheExistingBheGate() throws Exception {
        byte[] source = original();
        for (var site : BattleVoiceEligibilityPatches.sites()) {
            System.arraycopy(site.targetBytes(), 0, source, site.offset(), site.targetBytes().length);
        }
        byte[] before = source.clone();
        byte[] actual = TooruVoiceEligibility.apply(source);
        assertArrayEquals(before, source);
        ByteBuffer table = ByteBuffer.wrap(before).order(ByteOrder.LITTLE_ENDIAN);
        int tooru = 0x20C180 + 4 * 10;
        assertEquals(0x60CD75, table.getInt(tooru));
        table.putInt(tooru, 0x7D9FF0);
        assertArrayEquals(before, actual);
        assertArrayEquals(actual, TooruVoiceEligibility.apply(actual));
        source[tooru] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> TooruVoiceEligibility.apply(source));
    }

    @Test
    void rejectsUnpreparedImages() throws IOException {
        byte[] original = original();
        assertThrows(IllegalArgumentException.class, () -> TooruVoiceEligibility.apply(original));
    }
}
