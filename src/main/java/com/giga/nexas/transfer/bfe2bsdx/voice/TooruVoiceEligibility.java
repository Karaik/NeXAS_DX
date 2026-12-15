package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.giga.nexas.transfer.util.BattleVoiceEligibilityPatches;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Only the standalone BFE output uses the reserved ID 10 for Tooru. */
public final class TooruVoiceEligibility {
    private static final int TOORU_CASE = 0x20C180 + 10 * Integer.BYTES;
    private static final int REJECT = 0x60CD75;
    // Inside BHE's existing helper, set ESI=-1 and continue at 60CD07 (native scene check).
    private static final int IMPORTED = 0x7D9FF0;

    private TooruVoiceEligibility() {}

    public static byte[] apply(byte[] bheExe) {
        for (var site : BattleVoiceEligibilityPatches.sites()) {
            byte[] expected = site.targetBytes();
            int end = site.offset() + expected.length;
            if (end > bheExe.length || !Arrays.equals(bheExe, site.offset(), end, expected, 0, expected.length)) {
                throw new IllegalArgumentException("Expected BHE voice gate at " + Integer.toHexString(site.offset()));
            }
        }
        var image = ByteBuffer.wrap(bheExe.clone()).order(ByteOrder.LITTLE_ENDIAN);
        int current = image.getInt(TOORU_CASE);
        if (current != REJECT && current != IMPORTED) {
            throw new IllegalArgumentException("Unexpected voice gate for Meka 10: " + Integer.toHexString(current));
        }
        return image.putInt(TOORU_CASE, IMPORTED).array();
    }
}
