package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.attack;

/** 原Straightを同じSkill/装備行で更新する。入力の原数値を固定する検査は行わない。 */
final class NaotoStraightRework {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String DESCRIPTION = "踏み込んで素早く重い一撃を放つ。準備中は短い装甲があり、早い段階から別の武装やダッシュへつなげられる。";

    private NaotoStraightRework() { }

    static Runnable prepare(Waz.Skill straight, Mek.MekWeaponInfo weapon) {
        Waz.Skill prepared = copy(straight);
        edit(prepared);
        return () -> {
            straight.setPhasesInfo(prepared.getPhasesInfo());
            weapon.setHeatMinConsumption(0); weapon.setHeatMaxConsumption(10);
            weapon.setWeaponDescription(DESCRIPTION);
        };
    }

    private static void edit(Waz.Skill s) {
        int[][] poses = {{0, 3}, {4, 6}, {7, 7}, {8, 10}, {11, 13}, {14, 38}, {39, 48}};
        var sprites = unit(s, 0).getSkillInfoObjectList();
        for (int i = 0; i < poses.length; i++) window(sprites.get(i), poses[i][0], poses[i][1]);
        move(s, 6, 0, 8, 33); move(s, 10, 1, 7, 7); move(s, 15, 0, 8, 8);
        var forward = event(s, 18, 0, CEventValRandom.class);
        window(forward, 8, 13); forward.setInt2(28); forward.setInt5(12);
        move(s, 18, 1, 14, 28);
        constant(event(s, 24, 0, CEventVal.class), 100);
        constant(event(s, 27, 0, CEventVal.class), 100);
        var fall = event(s, 27, 1, CEventVal.class); window(fall, 39, 48); constant(fall, 100);
        var hit = event(s, 41, 0, CEventHit.class);
        attack(hit, 8, 21, 60).run();
        move(s, 45, 0, 4, 21); move(s, 48, 0, 8, 21);
        move(s, 52, 1, 7, 7); move(s, 52, 2, 38, 38);
        move(s, 53, 0, 6, 6); move(s, 70, 1, 8, 8); move(s, 71, 0, 48, 48);
        var gravity = new CEventValRandom(2); gravity.setSlotNum(21); window(gravity, 0, 0);
        gravity.setInt1(0); gravity.setInt2(50); gravity.setInt3(0); gravity.setInt4(0); gravity.setInt5(50); gravity.setInt6(0);
        replace(s, 21, List.of(gravity));
        replace(s, 28, List.of(value(28, 0, 0, 100)));
        replace(s, 36, List.of(value(36, 0, 0, 4), value(36, 8, 8, 0)));
        replace(s, 47, List.of(value(47, 0, 0, 1), value(47, 1, 47, 3)));
    }

    private static SkillUnit unit(Waz.Skill s, int slot) {
        return s.getPhasesInfo().get(0).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).findFirst().orElseThrow();
    }
    private static <T extends SkillInfoObject> T event(Waz.Skill s, int slot, int index, Class<T> type) { return type.cast(unit(s, slot).getSkillInfoObjectList().get(index)); }
    private static void move(Waz.Skill s, int slot, int index, int start, int end) { window(unit(s, slot).getSkillInfoObjectList().get(index), start, end); }
    private static void window(SkillInfoObject e, int start, int end) { e.setStartFrame(start); e.setEndFrame(end); }
    private static void constant(CEventVal v, int value) { v.setInt1(0); v.setInt2(value); v.setInt3(0); v.setInt4(value); }
    private static CEventVal value(int slot, int start, int end, int value) { var v = new CEventVal(0); v.setSlotNum(slot); window(v, start, end); constant(v, value); return v; }
    private static void replace(Waz.Skill s, int slot, List<? extends SkillInfoObject> events) {
        var units = s.getPhasesInfo().get(0).getSkillUnitCollection();
        var found = units.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).findFirst();
        var u = found.orElseGet(() -> { var added = new SkillUnit(); added.setUnitQuantity(slot); units.add(added); return added; });
        u.setSkillInfoObjectList(new ArrayList<>(events)); units.sort(Comparator.comparing(SkillUnit::getUnitQuantity));
    }
    private static Waz.Skill copy(Waz.Skill s) { try { return JSON.readValue(JSON.writeValueAsBytes(s), Waz.Skill.class); } catch (IOException e) { throw new IllegalStateException("Naoto Straight DTOコピー失敗", e); } }
}
