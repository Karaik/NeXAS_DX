package com.giga.nexas.transfer.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Arrays;
import java.util.List;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

/** 保留官方的前两个更新包，后五个位置依次为 BHE、BHE、透、透备用语音、八机。 */
public final class NamedModPacks {
    private static final String SYSTEM_108 = "7d55a6b96ade5630e23baca0cbf9723002e8c4a371ca93a8a504ac3fcc804ee1";
    private static final List<String> MODS = List.of("01ModBhe", "02ModBhe", "03ModBfe", "04ModBfe", "05ModBfe");
    // 02 只给真实的 BHE 差分使用。重新生成完整包时不复用旧差分。
    public static final String BHE = MODS.get(0) + ".pac";
    public static final String TOORU = MODS.get(2) + ".pac";
    public static final String ALTERNATE = MODS.get(3) + ".pac";
    public static final String CUMULATIVE = MODS.get(4) + ".pac";

    private NamedModPacks() {}

    public static void install(Path assets) throws IOException {
        // 首轮用 Config.pac，第二轮再从已经装载的包取 system.dat。若只改 Config，
        // Update2 的旧文件名会让第二轮丢失所有 MOD，114 台机体只能读到 103 行配装。
        byte[] official = Files.readAllBytes(Path.of("src/main/resources/game/bsdx/dat/system.dat"));
        Path system = assets.resolve("system.dat");
        byte[] expected = rename(official);
        // 后面的累计包可能已从上一层得到同一份表。只复用完全一致的文件。
        if (Files.exists(system, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(system, LinkOption.NOFOLLOW_LINKS)
                    || !Arrays.equals(expected, Files.readAllBytes(system))) {
                throw new IOException("Unexpected inherited package table: " + system);
            }
            return;
        }
        Files.write(system, expected, StandardOpenOption.CREATE_NEW);
    }

    static byte[] rename(byte[] source) throws IOException {
        try {
            if (!SYSTEM_108.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source)))) {
                throw new IOException("Expected the original Update2 system.dat (DX 1.08)");
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        // 单字节映射仅用于查找连续的 NUL 分隔名，避免重编码表内其他日文字符串。
        String raw = new String(source, ISO_8859_1);
        String official = "\0Update\0Update2\0";
        String old = official + "Update3\0Update4\0Update5\0Update6\0Update7\0";
        if (raw.indexOf(old) < 0 || raw.indexOf(old) != raw.lastIndexOf(old)) {
            throw new IOException("Expected a single DX package table");
        }
        return raw.replace(old, official + String.join("\0", MODS) + "\0").getBytes(ISO_8859_1);
    }
}
