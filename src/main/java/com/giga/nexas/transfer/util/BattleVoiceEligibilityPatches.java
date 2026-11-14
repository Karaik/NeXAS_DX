package com.giga.nexas.transfer.util;

import java.util.HexFormat;
import java.util.List;

/** 追加机体103..126沿用原语音资格检查，保留原生无声拒绝、场景门禁和旧角色偏好。 */
public final class BattleVoiceEligibilityPatches {

    private BattleVoiceEligibilityPatches() {
    }

    public static List<Site> sites() {
        // 将现有.text raw padding纳入VirtualSize，不增节或文件长度；目标与CoolGain一致。
        // file 0x3D93E4 / VA 0x7D9FE4位于CoolGain 130B结束0x7D9FE2之后。
        // sub eax,103; cmp eax,24; jae 0x60CD75; or esi,-1; jmp 0x60CD07。
        // 0x60CD07沿原4C4300场景检查；ESI=-1经0x60CD18的signed JL跳过旧偏好。
        // 失败沿0x60CD75原拒绝epilogue，成功也沿原epilogue恢复已保存寄存器。
        return List.of(
                new Site(0x208, hex("528f3d00"), hex("00903d00"),
                        "battle voice eligibility: include existing text padding in VirtualSize"),
                new Site(0x3D93E4, new byte[20], hex("83e86783f8180f83852de3ff83ceffe90f2de3ff"),
                        "battle voice eligibility: Meka 103..126 continue native scene gate without legacy preferences"),
                new Site(0x20C07A, hex("0f87f5000000"), hex("0f8764d31c00"),
                        "battle voice eligibility: extend the native Meka ID branch after resource/defaultGroup/choice/mode checks"));
    }

    private static byte[] hex(String value) {
        return HexFormat.of().parseHex(value);
    }

    public record Site(int offset, byte[] expectedBytes, byte[] targetBytes, String label) {
    }
}
