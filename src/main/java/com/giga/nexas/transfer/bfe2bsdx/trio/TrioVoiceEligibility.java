package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Extend the Tooru battle-voice check to the three repurposed MekaGroup IDs. */
public final class TrioVoiceEligibility {
    private static final String TOORU = "41a12d188d90b085908833b9482abe132f265926131f4d0936ab2871feac924b";
    private static final String TRIO = "59153a150a8915e819860b8ec702d6e772673c1edd363159b5edc08f72917950";

    private TrioVoiceEligibility() {}

    public static byte[] apply(byte[] tooruExe) {
        byte[] copy = tooruExe.clone();
        String identity = sha256(copy);
        if (TRIO.equals(identity)) return copy;
        if (!TOORU.equals(identity)) throw new IllegalArgumentException("Expected the Tooru voice build: " + identity);

        ByteBuffer image = ByteBuffer.wrap(copy);
        HexFormat hex = HexFormat.of();
        // Native IDs 0..26 still use the original switch, including Tooru's 7D9FF0 entry.
        // 7D9FE4: cmp eax,65; je 7D9FF0; lea esi,[eax-76]; shr esi,1; jne 7D9FF8.
        // The shift produces zero only for IDs 76 and 77. ESI was saved at 60CC76.
        image.put(0x3D93E4, hex.parseHex("83f84174078d70b4d1ee7508"));
        // 7D9FF0..7D9FF7 stays intact: ESI=-1, then the native scene check at 60CD07.
        // The original unsigned 103..126 test fits in the two unused .text gaps.
        // 7D9FF8: sub eax,103; jmp 7D9F52.
        image.put(0x3D93F8, hex.parseHex("83e867e952ffffff"));
        // 7D9F52: cmp eax,24; jae 60CD75 (native reject); jmp 7D9FF0.
        // Cool Gain starts immediately after this block at 7D9F60.
        image.put(0x3D9352, hex.parseHex("83f8180f831a2ee3ffe990000000"));
        if (!TRIO.equals(sha256(copy))) throw new IllegalStateException("Unexpected trio voice build");
        return copy;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
