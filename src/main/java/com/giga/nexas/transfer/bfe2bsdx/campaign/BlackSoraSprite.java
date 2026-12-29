package com.giga.nexas.transfer.bfe2bsdx.campaign;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import static java.nio.charset.StandardCharsets.US_ASCII;

/** Keep ID 10's own sprites. Only the name of the shared Meteor Arrow atlas differs in DX 1.08. */
public final class BlackSoraSprite {
    static final String FILE = "sora_black.spm";
    private static final byte[] MISSING = "sora_032_0002.png\0".getBytes(US_ASCII);
    private static final byte[] MOUNTED = "sora_033_0001.png\0".getBytes(US_ASCII);

    private BlackSoraSprite() {}

    public static void install(Path output) throws IOException {
        var stock = Path.of("src/main/resources/game/bsdx/spm");
        byte[] source = Files.readAllBytes(stock.resolve(FILE));
        Files.write(output.resolve(FILE), redirect(source), StandardOpenOption.CREATE_NEW);
    }

    static byte[] redirect(byte[] source) throws IOException {
        // Image 42 in the stock SPM. Sora2 weapon 9 -> Sora.waz 23 -> animation
        // 93, pose 3. All 15 chips agree with sora.spm, including page 1776
        // (185,95)-(199,127). A blank surface here crashes the native shadow draw.
        // Leave the other names, including unused placeholder references, alone.
        int offset = 678483;
        if (source.length != 685022 || MISSING.length != MOUNTED.length
                || !Arrays.equals(source, offset, offset + MISSING.length, MISSING, 0, MISSING.length)) {
            throw new IOException("Unexpected DiveX 1.08 black Sora image table");
        }
        byte[] result = source.clone();
        System.arraycopy(MOUNTED, 0, result, offset, MOUNTED.length);
        return result;
    }
}
