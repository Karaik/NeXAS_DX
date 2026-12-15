package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Preserve a new actor's initial loadout when a legacy config contains only empty slots. */
public final class TrioDefaultGear {
    private static final String VOICE = "59153a150a8915e819860b8ec702d6e772673c1edd363159b5edc08f72917950";
    private static final String EQUIPPED = "727a65a9c8694b36e2d5004b2bfc2ca8210f35cc296b34af44c3ccafb47e8ac5";
    private static final int OFFSET = 0x54100; // VA 454D00 through 454DAC, within the config reader

    // At entry EBX is the validated MekaGroup index, EDX the destination, EDI the stream.
    // 454E60 has already copied WeaponEquip.dat into +4 for each 0x10F0-byte record.
    private static final byte[] LOAD = HexFormat.of().parseHex(
            // Save registers and the 14 initialized dwords on the stack, then perform
            // the original 0x1080-byte read via 76C5D0. A short read skips recovery.
            "6089d56a0e59ff348ae2fb89f9688010000055e8b878310035801000007535" +
            // ID 65 or unsigned (ID-76) >> 1 == 0. Only those paths have EAX=0.
            "83fb4174078d43b4d1e87529" +
            // EAX=-1, REPE SCASD over current gear. Check all 20 presets at
            // +0x7C with stride 0xD0. Any nonempty slot keeps the entire old record.
            "8d7d04486a0e59f3af751e83c7406a145ab10ef3af751281c7980000004a75f1" +
            // Copy back only the current 14 slots. Leave names, presets and selection alone.
            "89e68d7d04b10ef3a583c43861" +
            // Read the following byte count (76C8C0). The same vector was checked twice
            // with no intervening call or write. Check it once using signed /0x10F0.
            "89f9e8617b310089c58b86b05200002b86ac52000099b9f0100000f7f939c37205e8a0482200" +
            // Preserve the original length, invalid-parameter and failure branches.
            // Continue at 454DAD with EAX pointing at the first variable-length block.
            "8b86ac5200000344241805801000008b48102b480cd1f901c939cd0f87eafbffff85c9750a50e87548220058909090");

    private TrioDefaultGear() {}

    public static byte[] apply(byte[] voiceEnabledExe) throws IOException {
        byte[] image = voiceEnabledExe.clone();
        String identity = sha256(image);
        if (EQUIPPED.equals(identity)) return image;
        if (!VOICE.equals(identity)) throw new IOException("Unexpected trio voice image " + identity);
        System.arraycopy(LOAD, 0, image, OFFSET, LOAD.length);
        if (!EQUIPPED.equals(sha256(image))) throw new IOException("Unexpected default gear image");
        return image;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
