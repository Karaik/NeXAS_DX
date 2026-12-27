package com.giga.nexas.dto.bsdx.mek.checker;

import com.giga.nexas.dto.bsdx.mek.Mek;

/** BSDX MEK stores six little-endian absolute offsets. The last material block ends at EOF. */
public class MekChecker {
    public static final int HEADER_BYTES = 6 * Integer.BYTES;
    private static final int MIN_BASIC_BYTES = 5 + 22 * Integer.BYTES; // Five NUL-terminated strings, then 22 ints.
    private static final int PAIR_BYTES = 14 * 2 * Integer.BYTES;
    private static final int MIN_VOICE_BYTES = 3 * Integer.BYTES; // Version, emotion count, slot count.
    private static final int MIN_MATERIAL_BYTES = (7 * 3 + 1) * Integer.BYTES; // Seven triples of group counts + extra.

    /** Existing callers use true to mean that the header must be rejected. */
    public static boolean checkMek(Mek mek, byte[] bytes) {
        return mek == null || bytes == null || !hasValidLayout(mek.getMekHead(), bytes.length);
    }

    /** Validate before any range copy or size calculation. Widen offsets first so malformed ints cannot wrap. */
    public static boolean hasValidLayout(Mek.MekHead head, long fileLength) {
        if (head == null || head.getSequence1() == null || head.getSequence2() == null
                || head.getSequence3() == null || head.getSequence4() == null
                || head.getSequence5() == null || head.getSequence6() == null) return false;
        long body = head.getSequence1(), pairs = head.getSequence2(), weapons = head.getSequence3();
        long ai = head.getSequence4(), voice = head.getSequence5(), materials = head.getSequence6();
        return body == HEADER_BYTES
                && pairs - body >= MIN_BASIC_BYTES
                && weapons - pairs == PAIR_BYTES
                && ai - weapons >= Integer.BYTES
                && voice - ai >= Integer.BYTES
                && materials - voice >= MIN_VOICE_BYTES
                && fileLength >= materials + MIN_MATERIAL_BYTES
                && (fileLength - materials) % Integer.BYTES == 0;
    }
}
