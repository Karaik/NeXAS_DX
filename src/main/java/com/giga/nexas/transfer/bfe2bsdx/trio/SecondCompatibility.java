package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Extend the trio's battle voices and legacy equipment reader in place. */
public final class SecondCompatibility {
    private static final String TRIO = "727a65a9c8694b36e2d5004b2bfc2ca8210f35cc296b34af44c3ccafb47e8ac5";
    private static final String SECOND = "4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f";
    private static final HexFormat HEX = HexFormat.of();

    private SecondCompatibility() {}

    public static byte[] apply(byte[] trioExe) throws IOException {
        byte[] copy = trioExe.clone();
        String hash = sha256(copy);
        if (SECOND.equals(hash)) return copy;
        if (!TRIO.equals(hash)) throw new IOException("Unexpected trio image " + hash);

        ByteBuffer image = ByteBuffer.wrap(copy);
        // Keep the 0..26 switch and Tooru's 7D9FF0 entry. Move the unsigned JA target
        // back two unused bytes. The BT at 7D9FE7 only sees IDs 27..126. Bits 0..15
        // at 7D9F50 belong to the preceding function and are never read as flags.
        image.put(0x20C07A, HEX.parseHex("0f8762d31c00"));
        image.put(0x3D9352, HEX.parseHex("0000820000010230000080ffff7f")); // 33,39,56,65,76,77,103..126
        image.put(0x3D93E2, HEX.parseHex("83f87f73110fa305509f7d007308"));
        image.put(0x3D93F8, HEX.parseHex("e9782de3ff909090")); // reject at 60CD75

        // 454D00..17 already saved the initial 14 dwords and read the 0x1080-byte
        // record. Skip short reads. Limit the shared bitmap to unsigned ID-32 < 46
        // so neither the native actors nor 103..126 enter equipment migration.
        image.put(0x54118, HEX.parseHex(
                "3580100000755e8d4be083f92e73560fa30d549f7d00734d" +
                // SCASD accepts fourteen -1s. Only ID 39 (GED) can also have the
                // exact original row: nine -1s, 0,1,2, then two -1s.
                "8d7d0448b10ef3af742283fb27753e83f9047539837ffc007533" +
                "4040af752e40af752a83c8ffaf7524af7521" +
                // Compare every preset to that same current row, including slot 13.
                // Any difference protects the full record. Copy only current gear.
                "83c7406a145a8d7504b10ef3a7751281c7980000004a75ee" +
                "89e68d7d04b10ef3a583c43861" +
                // Read the following byte count. Preserve the native even-byte
                // limit, oversized-block failure at 454989 and empty-vector check.
                "89f9e8387b310089c5e8340000008b48102b480c83e1fe39cd0f87e9fbffff" +
                "85c9750950e874482200589090"));

        // The two variable-length reads still revalidate the vector separately.
        // Share the bounds calculation at 454DC3. Its return address moves the
        // caller's [ESP+18h] to [ESP+1Ch]. Block two starts 18h past block one.
        image.put(0x541B9, HEX.parseHex("e80500000083c018eb2d" +
                "8b86b05200002b86ac52000099b9f0100000f7f939c37205e83e482200" +
                "8b86ac5200000344241c0580100000c3"));
        if (!SECOND.equals(sha256(copy))) throw new IOException("Unexpected second compatibility image");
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
