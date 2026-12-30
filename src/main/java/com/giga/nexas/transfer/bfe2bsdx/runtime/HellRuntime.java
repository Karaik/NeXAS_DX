package com.giga.nexas.transfer.bfe2bsdx.runtime;

import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Final 127-ID runtime. The two score readers use native per-player history
 * beyond the fixed global tables. Imported CPUs hold fire for the first second.
 * The optional fast player defeat uses the game's own end-of-life path.
 * Source and x86 tests live together under tools/bfe_delivery.
 */
final class HellRuntime {
    private static final int SECTION = 0x492600;
    private static final int HEADER = 0x2c8;
    private static final int ENTRY = 0x440;
    private static final int ADDRESS = 0xce1000 + ENTRY;
    private static final int ENTRIES = 24;
    private static final HexFormat HEX = HexFormat.of();

    private HellRuntime() {}

    static byte[] install(byte[] selector) {
        byte[] code = program();
        // Keep all additions in the existing .roster RX page. FileAlignment
        // is 512 B, so the 1.08 image gains only as much as the code needs.
        int rawSize = (ENTRY + code.length + 511) & ~511;
        if (selector.length != SECTION + 0x600 || rawSize < 0x600 || rawSize > 4096) {
            throw new IllegalStateException("Unexpected selector or runtime size");
        }
        byte[] image = Arrays.copyOf(selector, SECTION + rawSize);
        var exe = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);
        int start = SECTION + ENTRY;
        if (exe.getInt(0x124) != 0x3d9600 || exe.getInt(0x158) != 0x8e2000 || exe.getInt(SECTION) != 94
                || exe.getInt(HEADER + 8) > ENTRY || exe.getInt(HEADER + 12) != 0x8e1000
                || exe.getInt(HEADER + 16) != 0x600 || exe.getInt(HEADER + 20) != SECTION
                || exe.getInt(HEADER + 36) != 0x60000020 || start + code.length > image.length
                || !Arrays.equals(image, start, image.length, new byte[image.length - start], 0, image.length - start)) {
            throw new IllegalStateException("Expected a complete paged roster with free read-only code space");
        }
        exe.putInt(HEADER + 8, ENTRY + code.length);
        exe.putInt(HEADER + 16, rawSize);
        exe.putInt(0x124, 0x3d9000 + rawSize);
        exe.position(start).put(code);

        // 457BFB builds five arrays of 80-byte map statistics. CHell (5FCC1A)
        // increments a row by the real map ID with no upper bound. Size all
        // arrays for the complete map group, including the hidden black map.
        // 454970 accepts shorter old saves and 452F30 writes the actual sizes.
        int mapOffset = 0x457bfb - 0x400c00;
        var mapCall = HEX.parseHex("68740100008d8d90000000e8f5370000");
        if (!Arrays.equals(image, mapOffset, mapOffset + mapCall.length, mapCall, 0, mapCall.length)) {
            throw new IllegalStateException("Unexpected map history allocator");
        }
        exe.putInt(mapOffset + 1, BfeRoster.MAP_CAPACITY);
        // CCpu's movement call at 6606A6 is not an attack. Only delay the two
        // attack/counter branches. Their original thiscall ABI is unchanged.
        install(exe, 0x66073a, "e8e1f9ffff", true, 0);
        install(exe, 0x660919, "e802f8ffff", true, 0);
        // Replace the two out-of-table zero returns, leaving the global data
        // and the update paths for rows 0..138 exactly as in the original.
        install(exe, 0x6ff1d0, "33c08be55dc3", false, 1);
        install(exe, 0x6ff260, "33c08be55dc3", false, 2);
        // Load the newly registered option into the existing 433-slot save
        // area. Do not extend the replay snapshot into its equipment block.
        install(exe, 0x4565d1, "b932010000", true, 3);
        install(exe, 0x6225d2, "8b8608190000", true, 4);
        install(exe, 0x51f6c0, "b808000000", true, 5);
        // Keep ECX = 306, ESI and the position of the 14 equipment IDs unchanged.
        // The helper performs the original LEA + REP MOVSD and tags the unused replay tail.
        if (exe.getInt(0x446224 - 0x400c00) != 306 || exe.getInt(0x446229 - 0x400c00) != 0x8750e4) {
            throw new IllegalStateException("Unexpected replay equipment boundary");
        }
        install(exe, 0x44622d, "8d7c2434f3a5", true, 6);
        // Keep the 1000 HP base and boost capacity separate from the two
        // original expansion tracks. Only the player receives these bonuses.
        install(exe, 0x62d1c1, "e85a75ffff", true, 7);
        install(exe, 0x62d210, "e80b75ffff", true, 7);
        install(exe, 0x52519a, "8b9d0c020000", true, 8);
        install(exe, 0x51fc79, "8b540a142910", false, 9);
        install(exe, 0x51fcfa, "010514388700", true, 10);
        // 接在自动跟随的目标倍率计算之后。两个返回点分别覆盖上边缘和普通／下边缘。
        // 镜头只读取玩家坐标，实机的窗口尺寸、UI、碰撞和机体坐标都不改。
        install(exe, 0x45cb4e, "385c24107555", false, 11);
        install(exe, 0x446638, "8d86d4feffff", true, 12);
        install(exe, 0x446652, "8d86d4feffff", true, 12);
        WeaponBank.install(exe);
        // 新武装的破甲标记只在原生命中结算阶段消费。所有受击者分别处理。
        install(exe, 0x622fe1, "c744242001000000", false, 20);
        install(exe, 0x62387b, "8b4c24208b9424f0010000", false, 21);
        install(exe, 0x64c682, "e879e9ffff", true, 22);
        install(exe, 0x614c8c, "83bfe815000000", false, 23);
        return image;
    }

    static void install(ByteBuffer exe, int va, String original, boolean call, int index) {
        int offset = va - 0x400c00;
        int target = exe.getInt(SECTION + ENTRY + index * 4);
        byte[] expected = HEX.parseHex(original);
        if (target < ADDRESS + ENTRIES * Integer.BYTES || target >= 0xce1000 + exe.getInt(HEADER + 8)
                || !Arrays.equals(exe.array(), offset, offset + expected.length, expected, 0, expected.length)) {
            throw new IllegalStateException("Unexpected Hell runtime site at " + Integer.toHexString(va));
        }
        exe.position(offset).put((byte) (call ? 0xe8 : 0xe9)).putInt(target - va - 5);
        for (int i = 5; i < expected.length; i++) exe.put((byte) 0x90);
    }

    /** The desktop only accepts the tested weapon routines at the canonical directory. */
    static boolean hasProgram(ByteBuffer exe) {
        byte[] code = program();
        int at = SECTION + ENTRY;
        return at + code.length <= exe.limit() && exe.getInt(HEADER + 8) == ENTRY + code.length
                && Arrays.equals(exe.array(), at, at + code.length, code, 0, code.length);
    }

    private static byte[] program() {
        try (var stream = HellRuntime.class.getResourceAsStream("/exe/hell_runtime.hex")) {
            if (stream == null) throw new IllegalStateException("Missing Hell runtime program");
            return HEX.parseHex(new String(stream.readAllBytes(), StandardCharsets.US_ASCII)
                    .replace("\r", "").replace("\n", ""));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
