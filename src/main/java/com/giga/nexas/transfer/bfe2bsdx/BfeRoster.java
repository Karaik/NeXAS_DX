package com.giga.nexas.transfer.bfe2bsdx;

/** DX 编号按构建顺序永久分配。原版 0..102、赤緒 103、BHE 104..113 均不改号。 */
public final class BfeRoster {
    /** 供体包在 Sora2 行存放透，读取时才用这个编号。目标游戏保留原行。 */
    public static final int TOORU_SOURCE_ROW = 10;
    public static final int TOORU = 114;
    public static final int GENHA = 115;
    public static final int YAGISAWA = 116;
    public static final int BACHELOR = 117;
    public static final int QUWON = 118;
    public static final int AYANE = 119;
    public static final int TUKINA = 120;
    public static final int LEVIATHAN = 121;
    public static final int LEVIATHAN2 = 122;
    public static final int SHINDOU = 123;
    public static final int KIYOKA = 124;
    public static final int HIYORI = 125;
    public static final int FAU = 126;
    // 127 is the last verified positive signed imm8 capacity in ExePatchProfile.
    public static final int CAPACITY = FAU + 1;
    public static final int VANILLA_COUNT = 103;
    public static final int VANILLA_PLAYERS = 70;
    public static final int FIRST_BFE_MAP = 509;
    public static final int MAP_CAPACITY = FIRST_BFE_MAP + 5;

    private BfeRoster() {}

    /** 仅供旧的组合包工程升级。不能对原版脚本或新版工程作全局数字替换。 */
    public static int fromReplacementRoster(int oldId) {
        return switch (oldId) {
            case 10 -> TOORU;
            case 77 -> GENHA;
            case 76 -> YAGISAWA;
            case 65 -> BACHELOR;
            case 56 -> QUWON;
            case 33 -> AYANE;
            case 39 -> TUKINA;
            case 53 -> LEVIATHAN;
            case 35 -> LEVIATHAN2;
            default -> oldId;
        };
    }
}
