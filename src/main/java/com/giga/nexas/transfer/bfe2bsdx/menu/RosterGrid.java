package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * 选人页一屏仍为原版 10 × 7 格。菜单实例自己持有每名角色的图标、解锁条件和选中状态。
 * 仅对已验证的 DiveX 32 位布局增加一个只读代码节。后续批次校验并复用同一段代码。
 * 对应源码、入口表和输入回归在 tools/bfe_delivery/runtime/selector.asm、test_selector.py。
 */
public final class RosterGrid {
    private static final int FIRST = 697;
    private static final int FILE_END = 0x492600;
    private static final int IMAGE_BASE = 0x400000;
    private static final int RVA = 0x8e1000;
    private static final int NEXT_SECTION = 0x2c8;
    private static final int TEXT_DELTA = 0x400c00;
    private static final HexFormat HEX = HexFormat.of();
    private static final byte[] PROGRAM = program();
    private static final int RAW_SIZE = (PROGRAM.length + 511) & ~511;

    private RosterGrid() {}

    public static byte[] expand(byte[] input, int oldCount, int count) {
        if (oldCount < BfeRoster.VANILLA_PLAYERS || count <= oldCount
                || count > BfeRoster.VANILLA_PLAYERS + 127 - BfeRoster.VANILLA_COUNT) {
            throw new IllegalArgumentException("Expected 71 to 94 selectable actors");
        }
        boolean stock = oldCount == BfeRoster.VANILLA_PLAYERS;
        if (input.length != FILE_END + (stock ? 0 : RAW_SIZE)) {
            throw new IllegalStateException("Unexpected selector executable size");
        }
        var exe = Arrays.copyOf(input, FILE_END + RAW_SIZE);
        // 验证 PE32 布局。保留原先扩容数据节的权限，不把它改成可执行区。
        check(exe, 0x108, HEX.parseHex("504500004c01"));
        check(exe, 0x13c, buffer(12).putInt(IMAGE_BASE).putInt(4096).putInt(512).array());
        check(exe, 0x15c, word(0x400));
        check(exe, 0x3d9352, new byte[12]); // 旧单屏版曾在此处借用对齐区，拒绝混装。
        byte[] header = buffer(40).put(".roster\0".getBytes(StandardCharsets.US_ASCII))
                .putInt(PROGRAM.length).putInt(RVA).putInt(RAW_SIZE).putInt(FILE_END)
                .putInt(0).putInt(0).putInt(0).putInt(0x60000020).array();
        install(exe, stock, 0x10e, new byte[]{5, 0}, new byte[]{6, 0});
        install(exe, stock, 0x124, word(0x3d9000), word(0x3d9000 + RAW_SIZE));
        install(exe, stock, 0x158, word(RVA), word(RVA + 4096));
        install(exe, stock, NEXT_SECTION, new byte[40], header);
        // 第一次生成后，整段代码和节尾填充都必须与本版完全一致。
        var section = Arrays.copyOf(PROGRAM, RAW_SIZE);
        var code = ByteBuffer.wrap(section).order(ByteOrder.LITTLE_ENDIAN);
        code.putInt(0, oldCount);
        if (!stock) check(exe, FILE_END, section);
        code.putInt(0, count);
        System.arraycopy(section, 0, exe, FILE_END, section.length);

        // DAT 遍历的起点是 0，另外两次遍历使用全局按钮表的 12 字节记录。
        limit(exe, 0x14f21f, 0, oldCount, count);
        limit(exe, 0x14e35c, FIRST, oldCount, count);
        limit(exe, 0x14e5ad, FIRST, oldCount, count);

        // 仅替换完整指令。编号与 selector.asm 的入口表对应，地址使用原版 VA。
        branch(exe, stock, 1, 0x552dca, false, "8b156c6dcb008d0cff8b44ca148986a00000008d8f47fdffff"
                + "b867666666f7e9c1fa028bcac1e91f03ca6bc9358bbe9c00000083c141898ea4000000");
        branch(exe, stock, 2, 0x54ff16, false, "8b4c24645f8bc6"); // 初始选中页
        branch(exe, stock, 3, 0x798540, false, "558bec83e4f8");   // 聚焦前切换可见页
        // 上下键在首尾两行另有回绕捷径，必须在 798f40 做边界判断之前处理。
        branch(exe, stock, 4, 0x79add7, true, "e864e1ffff");
        branch(exe, stock, 5, 0x7a8d1d, true, "0fb680f4a97a00"); // 命令 767 起与其它界面复用
        branch(exe, stock, 6, 0x6fdd0c, true, "e87fa50200");     // 翻页键、滚轮和页签
        branch(exe, stock, 7, 0x5528da, false, "6a068d4e44");    // 两页各自的页签
        branch(exe, stock, 9, 0x79a515, true, "e826e7ffff");     // 末行左右跳过空位
        return exe;
    }

    private static byte[] program() {
        try (var stream = RosterGrid.class.getResourceAsStream("/exe/selector.hex")) {
            if (stream == null) throw new IllegalStateException("Missing selector code");
            byte[] data = HEX.parseHex(new String(stream.readAllBytes(), StandardCharsets.US_ASCII)
                    .replace("\r", "").replace("\n", ""));
            if (data.length < 64 || data.length > 4096) throw new IllegalStateException("Unexpected selector size");
            return data;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void branch(byte[] exe, boolean stock, int index, int address, boolean call, String expected) {
        int entry = ByteBuffer.wrap(PROGRAM).order(ByteOrder.LITTLE_ENDIAN).getInt(index * 4);
        int start = IMAGE_BASE + RVA;
        if (entry < start + 64 || entry >= start + PROGRAM.length) {
            throw new IllegalStateException("Missing selector entry " + index);
        }
        byte[] before = HEX.parseHex(expected);
        var code = buffer(before.length).put((byte) (call ? 0xe8 : 0xe9)).putInt(entry - address - 5);
        while (code.hasRemaining()) code.put((byte) 0x90);
        install(exe, stock, address - TEXT_DELTA, before, code.array());
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] word(int value) {
        return buffer(4).putInt(value).array();
    }

    private static void limit(byte[] exe, int offset, int first, int oldCount, int count) {
        install(exe, true, offset, word((first + oldCount - 1) * 12), word((first + count - 1) * 12));
    }

    private static void install(byte[] exe, boolean stock, int offset, byte[] before, byte[] after) {
        check(exe, offset, stock ? before : after);
        if (stock) System.arraycopy(after, 0, exe, offset, after.length);
    }

    private static void check(byte[] exe, int offset, byte[] expected) {
        if (!Arrays.equals(exe, offset, offset + expected.length, expected, 0, expected.length)) {
            throw new IllegalStateException("Unexpected selector layout at " + Integer.toHexString(offset));
        }
    }
}
