package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.exe;

import com.giga.nexas.transfer.bhe2bsdx.meka.shared.MekaLoaderLayoutPatches;
import com.giga.nexas.transfer.util.BattleVoiceEligibilityPatches;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class ExePatchProfile {

    /**
     * 本轮需要应用或确认的 EXE patch 位点集合。
     *
     * <p>每个 site 都包含文件偏移、输入侧应匹配的字节、目标字节和逆向说明。
     * 这里是 EXE 魔法值的集中入口，避免 offset/bytes 分散到 patch 执行逻辑里。</p>
     */
    private List<ExePatchSite> sites = new ArrayList<>();

    public static ExePatchProfile defaultTsukuyomiCompatibilityProfile() {
        return forCapacities(104, 104);
    }

    public static ExePatchProfile forMekaCapacity(int targetMekaCapacity) {
        return forCapacities(targetMekaCapacity, targetMekaCapacity);
    }

    public static ExePatchProfile forCapacities(int targetMekaCapacity, int targetWeaponEquipRows) {
        if (targetMekaCapacity < 104 || targetMekaCapacity > 127) {
            throw new IllegalArgumentException("当前只审计过 104..127 范围内的 imm8 机体容量: " + targetMekaCapacity);
        }
        if (targetWeaponEquipRows < 104) {
            throw new IllegalArgumentException("WeaponEquip 行数不能小于 JINKI 成果物的 104 行: " + targetWeaponEquipRows);
        }
        return forCapacities(targetMekaCapacity - 1, targetMekaCapacity, targetWeaponEquipRows - 1, targetWeaponEquipRows);
    }

    public static ExePatchProfile forMekaCapacity(int sourceMekaCapacity, int targetMekaCapacity) {
        return forCapacities(sourceMekaCapacity, targetMekaCapacity, targetMekaCapacity - 1, targetMekaCapacity);
    }

    public static ExePatchProfile forCapacities(
            int sourceMekaCapacity,
            int targetMekaCapacity,
            int sourceWeaponEquipRows,
            int targetWeaponEquipRows
    ) {
        if (sourceMekaCapacity < 103 || targetMekaCapacity <= sourceMekaCapacity || targetMekaCapacity > 127) {
            throw new IllegalArgumentException(
                    "EXE 机体容量 patch 只支持逐层递增的已审计链式成果物: "
                            + sourceMekaCapacity + " -> " + targetMekaCapacity
            );
        }
        if (sourceWeaponEquipRows < 103 || targetWeaponEquipRows < sourceWeaponEquipRows) {
            throw new IllegalArgumentException(
                    "WeaponEquip 行数 patch 只支持保持或递增: "
                            + sourceWeaponEquipRows + " -> " + targetWeaponEquipRows
            );
        }

        ExePatchProfile profile = new ExePatchProfile();
        // 这些 meka 容量位点来自 JINKI 已验证的 EXE patch profile。BHE 在 JINKI 成果物上继续追加一台机体，
        // 所以输入侧应当是上一层容量，目标侧应当等于本轮 MekaGroup.grp 的实际条目数。
        // ── 1. 机体槽位扩容位点（103 -> 104）───────────────────────────
        profile.addImm8(0x1E3F40, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap init: sub_5E4B20 ensureStructArrayCapacity", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x1E3DA2, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap scene cleanup: sub_5E46A0 do-while", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x276427, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap save read loop#1: sub_676E00 type read", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x2762EB, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap save read loop#2: sub_676E00 state read", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x275336, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap save write: sub_675520 ensureStructArrayCapacity", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x063A85, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap resource calc: sub_464630 do-while", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x2749ED, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap save read loop#3", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x056CE4, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap runtime table prealloc: sub_4576F0 / sub_45C5B0", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm32(0x056F45, sourceMekaCapacity * 4336, targetMekaCapacity * 4336, capacityLabel("meka cap runtime table init loop bound: sub_4576F0 cmp edi", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x056F9B, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap init prealloc alt path", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x275158, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap save write alt path", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm8(0x30390A, sourceMekaCapacity, targetMekaCapacity, capacityLabel("meka cap standalone prealloc path", sourceMekaCapacity, targetMekaCapacity));
        profile.addImm32(0x05498B, sourceWeaponEquipRows * 56, targetWeaponEquipRows * 56, capacityLabel("weapon-equip fill hard cap: sub_454E60 cmp eax", sourceWeaponEquipRows, targetWeaponEquipRows));

        // 保留的JINKI V2把roster/scan扩至104，但loader对象仍是原版103项布局。
        int sourceLoaderCapacity = sourceMekaCapacity == 104 ? 103 : sourceMekaCapacity;
        for (var site : MekaLoaderLayoutPatches.forCapacities(sourceLoaderCapacity, targetMekaCapacity)) {
            profile.addBytes(site.offset(), site.expectedBytes(), site.targetBytes(), site.label());
        }

        // ── 2. 直接战斗语音兼容与本地语音表保护 ───────────────────────
        profile.addBytes(
                0x20C1FD,
                new byte[]{(byte) 0x84, (byte) 0xC0, (byte) 0x75, (byte) 0x06},
                new byte[]{(byte) 0x90, (byte) 0x90, (byte) 0xEB, (byte) 0x06},
                "battle voice gate bypass: sub_60CDF0 ignores sub_60CC20 zero-return for direct AT/FC requests"
        );
        // 修复旧版全局旁路；原生基线已经匹配安全目标字节。
        profile.addBytes(
                0x20C2CD,
                new byte[]{(byte) 0x90, (byte) 0x90, (byte) 0xEB, (byte) 0x06},
                new byte[]{(byte) 0x84, (byte) 0xC0, (byte) 0x75, (byte) 0x06},
                "battle voice gate bypass repair: sub_60CEC0 preserves native table eligibility for voiceless NPCs"
        );

        for (var site : BattleVoiceEligibilityPatches.sites()) {
            profile.addBytes(site.offset(), site.expectedBytes(), site.targetBytes(), site.label());
        }

        // 保留原生CRT错误处理入口；非法参数必须修复输入，不能用RET掩盖。

        return profile;
    }

    public void addImm8(int offset, int expected, int target, String label) {
        addBytes(offset, new byte[]{(byte) expected}, new byte[]{(byte) target}, label);
    }

    public void addImm32(int offset, int expected, int target, String label) {
        addBytes(offset, littleEndian(expected), littleEndian(target), label);
    }

    public void addBytes(int offset, byte[] expectedBytes, byte[] targetBytes, String label) {
        sites.add(ExePatchSite.builder()
                .offset(offset)
                .expectedBytes(expectedBytes)
                .targetBytes(targetBytes)
                .label(label)
                .build());
    }

    private static String capacityLabel(String label, int sourceMekaCapacity, int targetMekaCapacity) {
        return label + ": " + sourceMekaCapacity + " -> " + targetMekaCapacity;
    }

    private static byte[] littleEndian(int value) {
        return new byte[]{
                (byte) (value & 0xFF),
                (byte) ((value >>> 8) & 0xFF),
                (byte) ((value >>> 16) & 0xFF),
                (byte) ((value >>> 24) & 0xFF)
        };
    }
}
