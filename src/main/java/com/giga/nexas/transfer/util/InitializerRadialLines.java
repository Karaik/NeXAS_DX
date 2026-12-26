package com.giga.nexas.transfer.util;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventRadialLine;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 新增自机初始器的集中线。DX 的 63 是定向效果线，64 才是汇聚到坐标的集中线。 */
public final class InitializerRadialLines {
    private static final Set<String> ACTORS = Set.of(
            "akao", "赤緒", "tsukuyomi", "yuri", "freja", "nagi", "misaki", "naoto",
            "katou", "wilhelm", "motoki", "sou", "tooru", "genha", "yagisawa",
            "bachelor", "quwon", "ayane", "tukina", "leviathan", "leviathan2",
            "shindou", "kiyoka", "hiyori", "fau");

    private InitializerRadialLines() {}

    public static boolean addMissing(String file, Waz waz) {
        String key = file.toLowerCase(Locale.ROOT);
        if (!key.endsWith(".waz") || !ACTORS.contains(key.substring(0, key.length() - 4))) return false;
        // JINKI 的赤緒原包把标识写作 INITILIZER。沿用这个拼写，不能改动旧装备的绑定。
        boolean akao = key.equals("akao.waz") || key.equals("赤緒.waz");
        var matches = waz.getSkillList().stream().filter(s -> s != null
                && ("INITIALIZER".equalsIgnoreCase(s.getSkillNameEnglish())
                    || akao && "INITILIZER".equalsIgnoreCase(s.getSkillNameEnglish())
                       && "イニシャライザ".equals(s.getSkillNameJapanese()))).toList();
        if (matches.isEmpty()) return false;
        if (matches.size() != 1) throw new IllegalStateException("Duplicate INITIALIZER: " + file);
        var phases = matches.get(0).getPhasesInfo();
        // 保留任一阶段已有的演出和未知数据，重复打包也不能再加一层。
        if (phases.stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .anyMatch(u -> u.getUnitQuantity() == 64 && (!u.getSkillInfoObjectList().isEmpty()
                        || !u.getSkillInfoUnknownList().isEmpty()))) return false;
        var units = new ArrayList<>(phases.get(0).getSkillUnitCollection());
        units.removeIf(u -> u.getUnitQuantity() == 64);
        var slot = new SkillUnit(64, "画面演出：集中線");
        // 蒼的原始爆发点是 22f；其余角色在 17f 开放取消前完成这次演出。
        slot.getSkillInfoObjectList().add(burst(key.equals("sou.waz") ? 20 : 14));
        units.add(slot);
        units.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
        phases.get(0).setSkillUnitCollection(units);
        return true;
    }

    private static CEventRadialLine burst(int start) {
        // DX 甲 Kou.waz #366 的白色集中线。沿用持续参数、尺寸、亮度和自身坐标，
        // 仅平移三帧事件窗口，不引入攻击、镜头、位移或新的图片依赖。
        var line = new CEventRadialLine(0x1d);
        line.setSlotNum(64);
        line.setStartFrame(start);
        line.setEndFrame(start + 2);
        line.setInt1(0);
        line.setInt2(0);
        line.setInt3(0);
        line.setInt4(100);
        line.setInt5(0);
        line.setInt6(700);
        line.setInt7(5);
        line.setInt8(156);
        line.setInt9(1);
        line.setInt10(255);
        line.setInt11(255);
        line.setInt12(255);
        var center = new BsdxInfoCollection();
        center.setInt1(20);
        center.setTypeList(List.of(1));
        center.setIntList3(List.of(0, 1));
        center.setInt2(0);
        var position = new CEventTerm(5);
        position.setStartFrame(0);
        position.setEndFrame(0);
        position.getBsdxInfoCollectionList().add(center);
        var coord = new CEventRadialLine.CEventRadialLineUnit();
        coord.setCeventRadialLineUnitQuantity(4);
        coord.setUnitSlotNum(4);
        coord.setDescription("座標");
        coord.setBuffer(1);
        coord.setData(position);
        line.getCeventRadialLineUnitList().add(coord);
        return line;
    }
}
