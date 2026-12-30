package com.giga.nexas.transfer.bfe2bsdx.weapons;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.Mek.MekMaterialBlock.PluginEntry;
import com.giga.nexas.dto.bsdx.mek.Mek.MekWeaponInfo;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.runtime.WeaponBank;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 最终累计包的两套共用招式。甲保留三级动作和每级独立预载，蒼使用已经重绑的单级动作。
 * 仅处理本机体副本。原武装、原动作、脚本机枪和 CPU 引用的位置全部保持不变。
 */
public final class TrueStrikes {
    private static final ObjectMapper COPY = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private TrueStrikes() {}

    public enum Pilot {
        KOU(153, 3, 25, 53), SOU(211, 1, 177, 17);

        final int first, levels, shoulder, kick;

        Pilot(int first, int levels, int shoulder, int kick) {
            this.first = first;
            this.levels = levels;
            this.shoulder = shoulder;
            this.kick = kick;
        }
    }

    private record Move(String name, String code, String description) {}

    private static final Move SHOULDER = new Move("真・鉄山靠", "DX_TRUE_TETUZANKOU",
            "装甲をまとって突進し、敵の装甲を破る。構え中に攻撃を受けると広範囲の敵を引き寄せ、追撃の威力が上がる。");
    private static final Move KICK = new Move("真・カイザーキック", "DX_TRUE_KAISERKICK",
            "装甲を２００加えて跳び上がり、ボタンを離すと斜め上に蹴り込む。命中した敵の装甲を必ず破る。");

    /** Build the two additions off to the side. Invalid source layouts must fail before publication. */
    public static void append(Pilot pilot, Mek mek, Waz waz) {
        var weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        var skills = new ArrayList<>(waz.getSkillList());
        var material = mek.getMekMaterialBlock();
        var tail = new ArrayList<>(material.getTrailingEntries());
        if (weapons.size() != pilot.first || weapons.size() + 2 > WeaponBank.CAPACITY)
            throw new IllegalStateException("Expected unmodified weapon prefix for " + pilot);
        int[] first = new int[weapons.size()];
        int next = 0;
        for (int i = 0; i < first.length; i++) {
            var item = weapons.get(i);
            if (item == null || item.getWeaponUnknownProperty19() != 1)
                throw new IllegalStateException("Missing preload entry for " + pilot + "/" + i);
            first[i] = next;
            next += item.getWeaponCategory() == 0 ? pilot.levels : 1;
        }
        if (next != tail.size()) throw new IllegalStateException("Unexpected material count for " + pilot);
        for (Move move : List.of(SHOULDER, KICK)) {
            int id = move == SHOULDER ? pilot.shoulder : pilot.kick;
            var old = weapons.get(id);
            String expected = move == KICK ? "KAISERKICK" : pilot == Pilot.KOU ? "TETUZANKOU" : "SP_TETUZANKOU";
            if (!expected.equals(old.getWeaponSequence()) || old.getWeaponCategory() != 0
                    || weapons.values().stream().anyMatch(w -> move.code.equals(w.getWeaponSequence()))
                    || skills.stream().anyMatch(s -> s != null && s.getSkillNameEnglish() != null
                    && s.getSkillNameEnglish().startsWith(move.code)))
                throw new IllegalStateException("Wrong source or occupied name for " + move.name);
            var weapon = copy(old, MekWeaponInfo.class);
            weapon.setWeaponName(move.name);
            weapon.setWeaponSequence(move.code);
            weapon.setWeaponDescription(move.description);
            weapon.setWazSequence(skills.size());
            weapon.setWeaponIdentifier(old.getWeaponIdentifier() & ~2);
            weapons.put(weapons.size(), weapon);

            for (int level = 0; level < pilot.levels; level++) {
                Waz.Skill skill = copy(waz.getSkillList().get(old.getWazSequence() + level), Waz.Skill.class);
                String suffix = pilot == Pilot.KOU ? "0" + (level + 1) : "";
                String source = pilot == Pilot.SOU && move == KICK ? "KAISERKICK03" : expected + suffix;
                if (!source.equals(skill.getSkillNameEnglish()))
                    throw new IllegalStateException("Wrong WAZ for " + source);
                skill.setSkillNameEnglish(move.code + suffix);
                skill.setSkillNameJapanese(move.name + (pilot == Pilot.KOU ? "Lv" + (level + 1) : ""));
                if (move == SHOULDER) StrikeActions.shoulder(skill);
                else StrikeActions.kick(skill);
                skills.add(skill);
                tail.add(copy(material.getTrailingEntries().get(first[id] + level), PluginEntry.class));
            }
        }

        var all = new ArrayList<>(material.getRegularEntries());
        all.addAll(tail);
        mek.setMekWeaponInfoMap(weapons);
        waz.setSkillList(skills);
        material.setTrailingEntries(tail);
        material.setEntries(all);
    }

    static <T> T copy(T source, Class<T> type) {
        return COPY.convertValue(source, type);
    }
}
