package com.giga.nexas.transfer.bfe2bsdx.trio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Reuse the second build's voice bitmap and fixed-size legacy equipment reader. */
public final class LeviathanCompatibility {
    private static final String SECOND = "4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f";
    private static final String FINAL = "c49d214d05a70d5182c34f2acb65c42cb7209d0adb8310be6b56d948e4741381";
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
        initializeWorkingSlots(image);
        if (!FINAL.equals(sha256(copy))) throw new IOException("Unexpected Leviathan compatibility image");
        return copy;
    }

    /**
     * 训练重开时，DX 先读活动预设。同一驾驶员重选会直接返回，不再从当前配装读一遍。
     * 只在新增八机的 20 套预设都未写入且均为原厂值时，用当前配装初始化工作区。
     * 不改存档、预设、角色切换逻辑或模式 0 的加载路径。总长度仍为原来的 157 字节。
     */
    private static void initializeWorkingSlots(ByteBuffer image) {
        byte[] init = HEX.parseHex(
                // 455BBC: EAX = 工作区，ESI = 配置。无调用或写入时沿用同一组表边界，
                // 按原 0x10F0 字节步长校验机体编号，越界仍进入原生无效参数分支。
                "56508d9eac5200008b43048b1b29d899b9f0100000f7f98b962842000039c27205e83c3a2200" +
                // 455BE3: EBX = 当前记录。复用读取器的 ID 32..77 位图，仅命中八个编号。
                "0fafca01cb8d4ae083f92e73560fa30d549f7d00734d" +
                // 455BF8: 预设 0 从 +0x7C 开始。先检查全空，再逐项比较 454CA2 的三组旧 NPC 值。
                "8d7b7c83c8ffb10ef3af7421bea24c4500b103ac38d0740783c60ee2f6eb2e" +
                "8d7b7cb10eac0fbec0af7522e2f7" +
                // 455C25: 其余 19 套均须逐字相同，且每套第 14 槽后的保存年份必须为 -1。
                // 手动保存的空预设也不能替换。20 次均通过才选 +4 的当前配装。
                "b214eb0f81c7980000008d737cb10ef3a7750d833fff75084a75e98d7304eb0b" +
                // 455C45: 其他情况沿用 +0x107C 的活动预设号。两支都只复制 14 个 dword，
                // 恢复 ESI、ESP 及循环末值 EBP，再接回 455C59。
                "6bb37c100000348d74b37c5f6a0e5989cdf3a55e");
        if (init.length != 0x55059 - 0x54FBC) throw new IllegalStateException("Training equipment loop size");
        image.put(0x54FBC, init);
    }

    private static String sha256(byte[] image) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(image));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
