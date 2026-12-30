package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouFeiLockOn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 让 FEI 在 DX 普通键位上具备独立起手。公共弹体、FC、初始器的时间线都不在这里改。 */
public final class SouFeiActions {
    private SouFeiActions() {}

    public static void install(Mek mek, Waz waz) {
        if (mek == null || waz == null) return;
        shoulder(find(waz, "SP_TETUZANKOU", 3));
        gyro(find(waz, "SP_JAIROW", 4));
        SouFeiLockOn.install(mek, waz);
    }

    private static Waz.Skill find(Waz waz, String name, int phases) {
        var matches = waz.getSkillList().stream()
                .filter(s -> s != null && name.equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1 || matches.get(0).getPhasesInfo().size() != phases)
            throw new IllegalStateException("Unexpected Sou FEI action " + name);
        return matches.get(0);
    }

    private static List<SkillInfoObject> changes(Waz.Skill skill, int phase) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(unit -> unit.getUnitQuantity() == 71).findFirst().orElseThrow().getSkillInfoObjectList();
    }

    private static boolean condition(SkillInfoObject event, int start, Integer... path) {
        return event instanceof CEventChange rule && rule.getStartFrame() == start
                && rule.getBsdxInfoCollectionList1().size() == 1
                && rule.getBsdxInfoCollectionList1().get(0).getTypeList().equals(List.of(path));
    }

    private static void shoulder(Waz.Skill skill) {
        var start = changes(skill, 0);
        // 原版 11～28 帧必须由装甲弹开攻击才进入反击。取准备姿势到第 6 帧，
        // 在装甲开启之前直接转入第 2 段肩撞，避免把当身判定留给后续动作。
        if (start.size() == 2 && condition(start.get(0), 11, 2, 6, 6) && condition(start.get(1), 82, 0)) {
            var route = (CEventChange) start.get(0);
            var plain = (CEventChange) start.get(1);
            route.setStartFrame(6);
            route.setEndFrame(6);
            route.setBsdxInfoCollectionList1(plain.getBsdxInfoCollectionList1());
            route.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(2)));
            start.remove(1);
        }
        if (start.size() != 1 || !condition(start.get(0), 6, 0)
                || !((CEventChange) start.get(0)).getBsdxInfoCollectionList2().get(0).getParamList().equals(List.of(2)))
            throw new IllegalStateException("Unexpected Sou FEI shoulder entry");
        var units = skill.getPhasesInfo().get(2).getSkillUnitCollection();
        var cancel = units.stream().filter(u -> u.getUnitQuantity() == 47).findFirst().orElseGet(() -> {
            var added = new SkillUnit(47, "ｷｬﾝｾﾙﾌﾗｸﾞ");
            units.add(added);
            units.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
            return added;
        });
        if (cancel.getSkillInfoObjectList().isEmpty()) {
            // 14～22 帧为原攻击判定，23 帧后允许接下一招。
            var flag = new CEventVal(0);
            flag.setSlotNum(47);
            flag.setStartFrame(23);
            flag.setEndFrame(23);
            flag.setInt1(0);
            flag.setInt2(0);
            flag.setInt3(0);
            flag.setInt4(1);
            cancel.getSkillInfoObjectList().add(flag);
        }
    }

    private static void gyro(Waz.Skill skill) {
        var start = changes(skill, 0);
        // 原版空热蓄积会直接跳到收招段，连旋转体也不生成。只移除这条入口条件。
        // 地面和空中的出招阶段仍从第 15 帧检查余量和松键，避免无限维持。
        if (start.size() == 3 && condition(start.get(0), 10, 2, 5, 3, 2)) start.remove(0);
        if (start.size() != 2 || !condition(start.get(0), 10, 2, 7, 16) || !condition(start.get(1), 10, 0))
            throw new IllegalStateException("Unexpected Sou FEI gyro entry");
    }
}
