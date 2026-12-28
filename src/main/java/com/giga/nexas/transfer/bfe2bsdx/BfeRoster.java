package com.giga.nexas.transfer.bfe2bsdx;

import com.giga.nexas.transfer.bfe2bsdx.menu.RosterGrid;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.ExePatchProfile;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.exe.PatchBytesVerifier;

/** DX 编号按构建顺序永久分配。原版 0..102、赤緒 103、BHE 104..113 均不改号。 */
public final class BfeRoster {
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

    /** 复用 BHE 对加载器、装备和存档的完整扩容方案。新机体已在 103..126 的语音范围内。 */
    public static byte[] expand(byte[] input, int before, int after) {
        var verifier = new PatchBytesVerifier();
        var output = input.clone();
        var profile = ExePatchProfile.forCapacities(before, after, before, after);
        for (var site : profile.getSites()) {
            verifier.verifySiteInRange(output, site);
            if (verifier.matches(output, site.getOffset(), site.getTargetBytes())) continue;
            if (!verifier.matches(output, site.getOffset(), site.getExpectedBytes())) {
                throw new IllegalStateException("Unexpected executable layout at " + site.getLabel());
            }
            System.arraycopy(site.getTargetBytes(), 0, output, site.getOffset(), site.getTargetBytes().length);
        }
        int visible = before == TOORU ? VANILLA_PLAYERS : VANILLA_PLAYERS + before - VANILLA_COUNT;
        byte[] expanded = RosterGrid.expand(output, visible, VANILLA_PLAYERS + after - VANILLA_COUNT);
        if (after != CAPACITY) return expanded;
        byte[] mod = HellRuntime.install(expanded);
        ModGameIcon.install(mod);
        return mod;
    }
}
