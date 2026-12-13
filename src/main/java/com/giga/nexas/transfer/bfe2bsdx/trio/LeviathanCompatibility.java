package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Reuse the second build's voice bitmap and fixed-size legacy equipment reader. */
public final class LeviathanCompatibility {
    private static final String SECOND = "4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f";
    private static final String FINAL = "4eae53c9420cf6bd79c038a884d07f2653fe20580b3bdd9cb2fe74ec3ca094ba";
    private static final HexFormat HEX = HexFormat.of();

    private LeviathanCompatibility() {}

    public static byte[] apply(byte[] secondExe) throws IOException {
        byte[] copy = secondExe.clone();
        String hash = sha256(copy);
        if (FINAL.equals(hash)) return copy;
        if (!SECOND.equals(hash)) throw new IOException("Unexpected second image " + hash);

        // Voice dispatch and gear migration share these bits. Keep the existing
        // unsigned range checks, including the migration limit of 32..77.
        for (int id : new int[]{53, 35}) copy[0x3D9350 + id / 8] |= (byte) (1 << (id % 8));

        ByteBuffer image = ByteBuffer.wrap(copy);
        // Initial entry 454C9E clears EBX and jumps over three factory rows at
        // 454CA2. Each row has an ID and fourteen signed bytes from WeaponEquip.
        // Keep GED's special case as well as both former NPC configurations.
        image.put(0x5409E, HEX.parseHex("31dbeb30"));
        image.put(0x540A2, new byte[]{
                35,  0, -1, -1,  1,  3,  2,  5, -1, -1,  4,  6,  7,  8, -1,
                39, -1, -1, -1, -1, -1, -1, -1, -1, -1,  0,  1,  2, -1, -1,
                53, -1, -1, -1, -1, -1, -1,  0, -1, -1,  1,  3,  2, -1, -1,
                (byte) 0x90});
        // 454CD0 remains the loop back edge. The first iteration also checks
        // the signed vector length / 0x10F0 and initializes [ESP+18h]. Reuse
        // 454DC3's checked record+1080h pointer to recover EDX before PUSHAD.
        image.put(0x540D0, HEX.parseHex(
                "eb238b86b05200002b86ac52000099b9f0100000f7f985c00f8453010000895c2418909090" +
                "e8c90000008d9080efffff"));

        // The existing reader already accepts a complete row of fourteen -1s.
        // On any other row, locate BL and compare each sign-extended value as
        // a full dword. Fail closed at 454D7D on a missing ID or any difference.
        // Success rejoins 454D5C, which still checks all 20 presets against
        // the current row before replacing only the current fourteen dwords.
        image.put(0x5413A, HEX.parseHex(
                "bea24c4500b103ac38d8740783c60ee2f6eb30" +
                "8d7d04b10eac0fbec0af7524e2f790"));
        if (!FINAL.equals(sha256(copy))) throw new IOException("Unexpected Leviathan compatibility image");
        return copy;
    }

    private static String sha256(byte[] image) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(image));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
