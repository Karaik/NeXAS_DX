package com.giga.nexas.transfer.bfe2bsdx.runtime;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HexFormat;
import java.util.List;

/**
 * DX 1.08 的玩家武装状态、使用次数和存档边界。这里处理游戏实际读取的两张向量。
 * 甲的五张 208 字节开发记录、插件数和录像中 14 个装备位具有各自的协议。
 */
public final class WeaponBank {
    public static final int LEGACY = 153;
    public static final int CAPACITY = 256;
    private static final int ROW = 96;
    private static final int TEXT = 0x400c00;
    private static final int DIRECTORY = 0x492a40;

    // 仅修构造函数会在普通重置或 BQ 重置后缩回旧长度。最后一个是次数向量。
    private static final int[] VECTORS = {0x4578bb, 0x455e41, 0x456624, 0x457b51};
    // 三个切换点各有分支，甲写入 Lv3，其余角色写入 MEK 指向的固定动作等级。
    private static final int[] LEVELS = {0x4567ff, 0x45683f, 0x5e1429, 0x5e1467, 0x6779b4, 0x6779f4};
    private static final List<Hook> HOOKS = List.of(
            new Hook(0x4566c8, "8b0d04ce8600", false, 13), // 先清零和写编号，再跳过甲的越界模板
            new Hook(0x45352b, "8d0c40c1e105", true, 14),  // 读取上界
            new Hook(0x4535f5, "8d0c40c1e105", true, 14),  // 写出长度
            new Hook(0x45364a, "8d0c7fc1e105", true, 15),  // 写出内容
            new Hook(0x453567, "8b8ef8520000", true, 16),  // 重建高位状态
            new Hook(0x456bde, "8b9374530000", true, 17),  // 清生存中断档没有的尾部计数
            new Hook(0x607bad, "8b8240010000ffd0", true, 18),
            new Hook(0x607c89, "8b8240010000ffd0", true, 18),
            new Hook(0x608476, "8b9040010000ffd2", true, 18),
            new Hook(0x676e7d, "e8dea1f6ff", true, 19));

    private WeaponBank() {}

    static void install(ByteBuffer exe) {
        if (capacity(exe.array()) != LEGACY) throw new IllegalStateException("Unexpected DX weapon bank layout");
        for (int va : VECTORS) exe.putInt(va - TEXT + 1, CAPACITY);
        for (int va : LEVELS) exe.putInt(va - TEXT + 2, ROW * CAPACITY);
        for (Hook hook : HOOKS) HellRuntime.install(exe, hook.va, hook.original, hook.call, hook.entry);
        if (capacity(exe.array()) != CAPACITY) throw new IllegalStateException("Incomplete weapon bank patch");
    }

    /** 0 表示未知或只有局部补丁。旧的完整 153 格发行版仍可由工坊读取。 */
    public static int capacity(byte[] image) {
        if (image.length < 0x492600) return 0;
        var exe = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);
        int slots = exe.getInt(VECTORS[0] - TEXT + 1);
        if (slots != LEGACY && slots != CAPACITY) return 0;
        for (int va : VECTORS) if (!push(exe, va, slots)) return 0;
        if (!push(exe, 0x457bd1, LEGACY)) return 0;
        for (int va : LEVELS) if (!compare(exe, va, slots)) return 0;
        if (slots == CAPACITY && !HellRuntime.hasProgram(exe)) return 0;
        for (Hook hook : HOOKS) if (!hook.matches(exe, slots)) return 0;
        return slots;
    }

    private static boolean push(ByteBuffer exe, int va, int rows) {
        return exe.get(va - TEXT) == 0x68 && exe.getInt(va - TEXT + 1) == rows;
    }

    private static boolean compare(ByteBuffer exe, int va, int rows) {
        return exe.getShort(va - TEXT) == (short) 0xfe81 && exe.getInt(va - TEXT + 2) == rows * ROW;
    }

    private record Hook(int va, String original, boolean call, int entry) {
        boolean matches(ByteBuffer exe, int slots) {
            int at = va - TEXT;
            int end = at + original.length() / 2;
            if (slots == LEGACY) return HexFormat.of().formatHex(exe.array(), at, end).equals(original);
            for (int i = at + 5; i < end; i++) if (exe.get(i) != (byte) 0x90) return false;
            return exe.get(at) == (byte) (call ? 0xe8 : 0xe9)
                    && va + 5 + exe.getInt(at + 1) == exe.getInt(DIRECTORY + entry * 4);
        }
    }
}
