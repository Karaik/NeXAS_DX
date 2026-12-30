package com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponCatalog.Usage;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 让菜单、预载切片和 CPU 同时按武装身份换位。WAZ 动作编号保持不变。 */
public final class SouWeaponRoster {
    // 单独的 BHE 客户端还没有 Neko 的 EXE 补丁。此长度也对应旧发行版存档。
    static final int LEGACY_SIZE = 153;

    private SouWeaponRoster() {}

    /** 仅供上一版配装迁移。按武装身份迁移十对旧交换项，保留原生空槽 -1。 */
    public static int migrateSlot(int old) {
        if (old == -1) return -1;
        if (old < 0 || old >= LEGACY_SIZE) throw new IllegalArgumentException("Invalid Sou weapon ID " + old);
        return SouWeaponCatalog.ORIGINAL.indexOf(SouWeaponCatalog.PREVIOUS.get(old));
    }

    /** 新转出的 BHE、旧 Eight 缓存和已分组的 MEK 各有完整的身份检查。 */
    public static void install(Mek mek) {
        var weapons = mek.getMekWeaponInfoMap();
        var block = mek.getMekMaterialBlock();
        if (weapons.size() != SouWeaponCatalog.ORIGINAL.size() || block == null
                || block.getTrailingEntries() == null || block.getTrailingEntries().size() != weapons.size())
            throw new IllegalStateException("Expected one material per filtered Sou weapon");

        var ordered = SouWeaponCatalog.ORIGINAL;
        if (matches(weapons, ordered, true)) {
            for (var entry : weapons.entrySet()) expose(entry.getValue(), ordered.get(entry.getKey()));
            return;
        }
        var previous = SouWeaponCatalog.PREVIOUS;
        if (!matches(weapons, previous, false)) {
            previous = SouWeaponCatalog.ORIGINAL;
            if (!matches(weapons, previous, false))
                throw new IllegalStateException("Unknown Sou weapon table, refusing to change equipment indexes");
        }

        var oldToNew = new LinkedHashMap<Integer, Integer>();
        var newWeapons = new LinkedHashMap<Integer, Mek.MekWeaponInfo>();
        var materials = new ArrayList<Mek.MekMaterialBlock.PluginEntry>();
        for (int to = 0; to < ordered.size(); to++) {
            int from = previous.indexOf(ordered.get(to));
            oldToNew.put(from, to);
            newWeapons.put(to, weapons.get(from));
            materials.add(block.getTrailingEntries().get(from));
        }
        remapAi(mek, oldToNew);
        newWeapons.forEach((to, weapon) -> expose(weapon, ordered.get(to)));
        mek.setMekWeaponInfoMap(newWeapons);
        block.setTrailingEntries(materials);
        var all = new ArrayList<>(block.getRegularEntries());
        all.addAll(materials);
        block.setEntries(all);
    }

    // DX 没有 E 键专栏。FEI 的次数不是 FC 消耗，原版移动和辅助类型也不在 DX 的 0～2 范围内。
    private static void expose(Mek.MekWeaponInfo weapon, Usage source) {
        weapon.setWeaponIdentifier(weapon.getWeaponIdentifier() & ~2);
        if (!source.isFei()) return;
        weapon.setWeaponCategory(0);
        if (weapon.getWeaponType() >= 3) weapon.setWeaponType(1);
        weapon.setForceCrashAmount(0);
        weapon.setUpgradeExp(0);
    }

    private static boolean matches(Map<Integer, Mek.MekWeaponInfo> weapons, List<Usage> layout, boolean converted) {
        int index = 0;
        for (var entry : weapons.entrySet()) {
            Usage row = layout.get(index);
            var weapon = entry.getValue();
            int category = converted ? row.dxCategory() : row.category();
            if (entry.getKey() != index || weapon == null || !row.code().equals(weapon.getWeaponSequence())
                    || !Integer.valueOf(category).equals(weapon.getWeaponCategory())
                    || weapon.getWeaponIdentifier() == null) return false;
            index++;
        }
        return true;
    }

    /** 先校验全部攻击事件，再一次性重绑。WARP 等专用 AI 仍按原动作出招。 */
    static void remapAi(Mek mek, Map<Integer, Integer> oldToNew) {
        if (mek.getMekAiInfoList() == null) return;
        var changes = new IdentityHashMap<CCpuEventAttack, Integer>();
        for (var profile : mek.getMekAiInfoList()) {
            if (profile == null || profile.getCpuEventList() == null) continue;
            for (var event : profile.getCpuEventList()) {
                if (!(event instanceof CCpuEventAttack attack)) continue;
                Integer old = attack.getMekWeaponInfoMapNo();
                if (old == null || old < 0) continue;
                Integer slot = oldToNew.get(old);
                if (slot == null) throw new IllegalStateException("Sou AI 引用了缺失或已删除的武装: " + old);
                changes.put(attack, slot);
            }
        }
        changes.forEach(CCpuEventAttack::setMekWeaponInfoMapNo);
    }
}
