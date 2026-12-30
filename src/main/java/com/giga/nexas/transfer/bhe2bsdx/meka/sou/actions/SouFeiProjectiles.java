package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;

import java.util.ArrayList;
import java.util.List;

/** 只给蒼的 FEI 追加私有发射物。保留共享 Laser 原编号、伤害和其它机体的引用。 */
public final class SouFeiProjectiles {
    private static final ObjectMapper COPY = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouFeiProjectiles() {}

    public static void install(Waz sou, Waz laser) {
        var field = sou.getSkillList().get(675);
        var edge = sou.getSkillList().get(682);
        if (!"SP_KOREDA".equals(field.getSkillNameEnglish()) || !"SP_Q_EGGE".equals(edge.getSkillNameEnglish()))
            throw new IllegalStateException("Missing Sou FEI actions");
        var loop = events(field, 1, 71);
        int start = laser.getSkillList().size();
        var entry = projectile(edge, 1, 380);
        var line = privateAction(laser, 380, "◆引き寄せ蛇腹剣：ライン親", "DX_SOU_FEI_EDGE_LINE");
        var tip = privateAction(laser, 382, "◆引き寄せ蛇腹剣：先端", "DX_SOU_FEI_EDGE_TIP");
        var launch = projectile(line, 0, 382);
        fixDistance(line, 1, 4, 1);
        fixDistance(tip, 0, 0, 1);

        // BHE 的 MULTILOCK 计数条件 [2,9,8,5] 转换后变成无条件 P1 -> P1。
        // DX 每次只有一个锁定目标。向其发射一次 4:241，保留原本的受击状态检查和 P2 收招。
        if (loop.size() != 2 || !routes(loop.get(0), List.of(0, 1), List.of(1))
                || !routes(loop.get(1), List.of(0, 0), List.of()))
            throw new IllegalStateException("Unexpected Colleder field loop");
        loop.remove(0);
        launch.setWazSequenceNo(start + 1);
        entry.setWazSequenceNo(start);
        laser.getSkillList().add(line);
        laser.getSkillList().add(tip);
    }

    private static Waz.Skill privateAction(Waz laser, int id, String expected, String code) {
        var source = laser.getSkillList().get(id);
        if (!expected.equals(source.getSkillNameJapanese()) || laser.getSkillList().stream()
                .anyMatch(s -> s != null && code.equals(s.getSkillNameEnglish())))
            throw new IllegalStateException("Unexpected Sou edge projectile " + id);
        var copy = COPY.convertValue(source, Waz.Skill.class);
        copy.setSkillNameEnglish(code);
        return copy;
    }

    private static List<SkillInfoObject> events(Waz.Skill action, int phase, int slot) {
        return action.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(row -> row.getUnitQuantity() == slot).findFirst().orElseThrow().getSkillInfoObjectList();
    }

    private static boolean routes(SkillInfoObject event, List<Integer> path, List<Integer> parameters) {
        if (!(event instanceof CEventChange rule) || rule.getStartFrame() != 1 || rule.getEndFrame() != 1
                || rule.getBsdxInfoCollectionList1().size() != 1 || rule.getBsdxInfoCollectionList2().size() != 1)
            return false;
        var target = rule.getBsdxInfoCollectionList2().get(0);
        return rule.getBsdxInfoCollectionList1().get(0).getTypeList().equals(List.of(0))
                && target.getTypeList().equals(path) && target.getParamList().equals(parameters);
    }

    private static CEventWazaSelect projectile(Waz.Skill skill, int phase, int id) {
        var result = events(skill, phase, 48).stream().map(CEventEffect.class::cast)
                .flatMap(e -> e.getCeventEffectUnitList().stream())
                .filter(u -> u.getUnitSlotNum() == 3 && u.getBuffer() == 1)
                .map(u -> (CEventWazaSelect) u.getData())
                .filter(r -> r.getWazFileNo() == 6 && r.getWazSequenceNo() == id).toList();
        if (result.size() != 1) throw new IllegalStateException("Missing Sou edge reference " + id);
        return result.get(0);
    }

    // DX 669A80 在受击结算之前求值，此时临时 HIT 可能已清空。60CA02 会读 null+0xA4。
    // 以独立弹体自身为测距端，另一端仍是所属机体。倒地时用零距离防止自减变成绝对坐标。
    private static void fixDistance(Waz.Skill skill, int phase, int expectedLengths, int expectedHeights) {
        int lengths = 0, heights = 0;
        var hit = (CEventHit) events(skill, phase, 41).get(0);
        for (var item : hit.getCeventHitUnitList()) {
            if (!(item.getData() instanceof CEventNokezori reaction)) continue;
            for (var row : reaction.getCeventNokezoriUnitList()) {
                if (!(row.getData() instanceof CEventTerm term) || term.getTypeId() != 11) continue;
                var value = term.getBsdxInfoCollectionList().get(0);
                if (value.getTypeList().equals(List.of(1, 0))) lengths++;
                else if (value.getTypeList().equals(List.of(1, 6))) heights++;
                else throw new IllegalStateException("Unknown edge distance operand");
                var first = value.getIntList3();
                var second = value.getIntList4();
                if (first.equals(List.of(8, 0)) && second.equals(List.of(3, 0))) first.set(0, 0);
                else if (first.equals(List.of(3, 0)) && second.equals(List.of(8, 0))) second.set(0, 0);
                else if (first.equals(List.of(0, 0)) && second.equals(List.of(8, 0))) {
                    value.setTypeList(new ArrayList<>(List.of(0)));
                    value.setParamList(new ArrayList<>(List.of(0)));
                    first.clear();
                    second.clear();
                } else throw new IllegalStateException("Unexpected edge object pair");
            }
        }
        if (lengths != expectedLengths || heights != expectedHeights)
            throw new IllegalStateException("Incomplete edge distance checks");
    }
}
