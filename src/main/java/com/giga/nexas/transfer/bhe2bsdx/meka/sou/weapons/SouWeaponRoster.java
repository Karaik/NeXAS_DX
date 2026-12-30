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
    static final int BANK_SIZE = 153;

    private SouWeaponRoster() {}

    /** 仅供上一版配装迁移。未装备及本次退出菜单的武装均写入原生空槽 -1。 */
    public static int migrateSlot(int old) {
        if (old == -1) return -1;
        if (old < 0 || old >= BANK_SIZE) throw new IllegalArgumentException("Invalid Sou weapon ID " + old);
        int target = SouWeaponCatalog.ORDERED.indexOf(SouWeaponCatalog.PREVIOUS.get(old));
        return target < BANK_SIZE ? target : -1;
    }

    /** 新转出的 BHE、旧 Eight 缓存和已分组的 MEK 各有完整的身份检查。 */
    public static void install(Mek mek) {
        var weapons = mek.getMekWeaponInfoMap();
        if (weapons.size() <= BANK_SIZE) return;
        var block = mek.getMekMaterialBlock();
        if (weapons.size() != SouWeaponCatalog.ORIGINAL.size() || block == null
                || block.getTrailingEntries() == null || block.getTrailingEntries().size() != weapons.size())
            throw new IllegalStateException("Expected one material per filtered Sou weapon");

        var ordered = SouWeaponCatalog.ORDERED;
        if (matches(weapons, ordered, true)) return;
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
        newWeapons.forEach((to, weapon) -> {
            int flags = weapon.getWeaponIdentifier();
            weapon.setWeaponIdentifier(to < BANK_SIZE ? flags & ~2 : flags | 2);
            if (to < BANK_SIZE && ordered.get(to).isFei()) exposeFei(weapon);
        });
        mek.setMekWeaponInfoMap(newWeapons);
        block.setTrailingEntries(materials);
        var all = new ArrayList<>(block.getRegularEntries());
        all.addAll(materials);
        block.setEntries(all);
    }

    // DX 没有 E 键专栏。FEI 的次数不是 FC 消耗，原版移动和辅助类型也不在 DX 的 0～2 范围内。
    private static void exposeFei(Mek.MekWeaponInfo weapon) {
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
            int category = converted && index < BANK_SIZE ? row.dxCategory() : row.category();
            if (entry.getKey() != index || weapon == null || !row.code().equals(weapon.getWeaponSequence())
                    || !Integer.valueOf(category).equals(weapon.getWeaponCategory())
                    || weapon.getWeaponIdentifier() == null) return false;
            index++;
        }
        return true;
    }

    /** 先校验全部攻击事件，再一次性重绑。WARP 等专用 AI 可以继续调用已退出玩家菜单的动作。 */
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
