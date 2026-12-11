package com.giga.nexas.transfer.bhe2bsdx.meka.wilhelm;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** ヴィルヘルムの追加武装。地上で撃てる発射姿勢と実弾を使う。 */
final class WilhelmAdditionalVariants {
    private static final List<String> NEW_NAMES = List.of("キック・導弾追撃", "サインミサイル・二拍", "照準砲撃・制動", "肩ミサイル・圧制", "集中砲火・収束");
    private static final List<String> NEW_ENGLISH = List.of("DX_WILHELM_KICK_MISSILE", "DX_WILHELM_TWO_BEAT_MISSILE", "DX_WILHELM_AIMED_CANNON_EXIT", "DX_WILHELM_SHOULDER_PRESSURE", "DX_WILHELM_AA_FINISH");
    private WilhelmAdditionalVariants() { }

    private static void appendStaged(Mek mek, Waz waz) {
        var kick = skill(waz, "キック", "TACKLE03", 2);
        var sign = skill(waz, "サインミサイル", "S_MISSILE04", 1);
        var shoulder = skill(waz, "肩ミサイル", "S_MISSILE05", 1);
        var cannon = skill(waz, "キャタピラ：砲撃", "0018", 2);
        var aa = skill(waz, "キャタピラ：対空砲火", "0020", 1);
        var signWeapon = weapon(mek, waz, sign, "サインミサイル", "0026");

        append(mek, waz, kick, "キック", "0001", 0, 3,
                "間合いを詰めて前蹴りを放ち、正面を導弾で追撃する。蹴りの途中で別の武装にもつなげられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 5, 13);
                    action.step(0, 5, 26);
                    action.pose(kick, 0, 18, 0, 1);
                    action.pose(kick, 0, 21, 2, 3);
                    action.pose(kick, 0, 23, 4, 6);
                    action.pose(kick, 0, 27, 7, 9);
                    action.pose(kick, 0, 39, 10, 13);
                    action.strike(kick, 0, 21, 2, 8, 64);
                    action.sound(kick, 0, 21, 2);
                    action.shot(sign, 0, 24, 0, 5, 44, 0);
                    action.sound(sign, 0, 24, 5);
                }, signWeapon);

        append(mek, waz, sign, "サインミサイル", "0026", 1, 2,
                "正面へサインミサイルを二発続けて放つ。一発目から動き出せ、発射済みの導弾はそのまま飛ぶ。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 9);
                    action.pose(sign, 0, 24, 0, 5);
                    action.pose(sign, 0, 98, 6, 9);
                    for (int frame : List.of(0, 3)) {
                        action.shot(sign, 0, 24, 0, frame, 48, 0);
                        action.sound(sign, 0, 24, frame);
                    }
                });

        append(mek, waz, cannon, "砲撃", "0008", 2, 3,
                "その場で左右の砲から正面へ砲弾を送り込む。地上の敵を直接狙え、初弾を放てば切り替えられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 10);
                    action.step(0, 0, 0);
                    action.pose(cannon, 1, 0, 0, 0);
                    action.pose(cannon, 1, 1, 1, 3);
                    action.pose(cannon, 1, 11, 4, 4);
                    action.pose(cannon, 1, 15, 5, 10);
                    action.shot(cannon, 1, 0, 0, 0, 60, -7);
                    action.shot(cannon, 1, 11, 0, 4, 60, 7);
                    action.sound(cannon, 1, 0, 0);
                    action.sound(cannon, 1, 11, 4);
                });

        append(mek, waz, shoulder, "肩ミサイル", "0028", 3, 2,
                "肩から二発のミサイルを低く撃ち込む。初弾を牽制に使い、すぐに次の攻撃へ移れる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 9);
                    action.pose(shoulder, 0, 32, 0, 2);
                    action.pose(shoulder, 0, 81, 3, 5);
                    action.pose(shoulder, 0, 127, 6, 9);
                    action.shot(shoulder, 0, 32, 0, 0, 42, -6);
                    action.shot(shoulder, 0, 81, 0, 3, 42, 6);
                    action.sound(shoulder, 0, 32, 0);
                    action.sound(shoulder, 0, 81, 3);
                });

        append(mek, waz, aa, "対空砲火", "0010", 4, 3,
                "三式弾を正面へ三発並べ、地上の敵に集中砲火を浴びせる。発射の合間にも別の武装へ移れる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 11);
                    action.pose(aa, 0, 14, 0, 2);
                    action.pose(aa, 0, 28, 3, 5);
                    action.pose(aa, 0, 35, 6, 8);
                    action.pose(aa, 0, 50, 9, 11);
                    for (int frame : List.of(0, 3, 6)) {
                        action.shot(aa, 0, 14, 0, frame, 40, frame - 3);
                        action.sound(aa, 0, 13, frame);
                    }
                });
    }

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void appendAll(Mek mek, Waz waz) {

        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class);
        boolean existing = removeNewBatch(stagedMek, stagedWaz);
        WilhelmCustomizer.appendBase(stagedMek, stagedWaz);
        appendStaged(stagedMek, stagedWaz);
        if (existing) return;
        int oldWeapons = mek.getMekWeaponInfoMap().size(), oldSkills = waz.getSkillList().size();
        Map<Integer, Mek.MekWeaponInfo> weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        for (int i = oldWeapons; i < stagedMek.getMekWeaponInfoMap().size(); i++) weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        List<Waz.Skill> skills = new ArrayList<>(waz.getSkillList());
        skills.addAll(stagedWaz.getSkillList().subList(oldSkills, stagedWaz.getSkillList().size()));
        var block = mek.getMekMaterialBlock();
        var regular = new ArrayList<>(block.getRegularEntries()); var trailing = new ArrayList<>(block.getTrailingEntries());
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries().subList(oldWeapons, stagedMek.getMekWeaponInfoMap().size()));
        var entries = new ArrayList<>(regular); entries.addAll(trailing);
        // Publish the staged additions while preserving every original row/object.
        mek.setMekWeaponInfoMap(weapons); waz.setSkillList(skills);
        block.setRegularEntries(regular); block.setTrailingEntries(trailing); block.setEntries(entries);
    }

    private static boolean removeNewBatch(Mek mek, Waz waz) {
        long names = mek.getMekWeaponInfoMap().values().stream().filter(w -> NEW_NAMES.contains(w.getWeaponName())).count();
        long identities = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> s.getSkillNameJapanese() != null && NEW_NAMES.contains(s.getSkillNameJapanese())
                        || s.getSkillNameEnglish() != null && NEW_ENGLISH.contains(s.getSkillNameEnglish())).count();
        if (names == 0 && identities == 0) return false;
        if (names != 5 || identities != 5) throw invalid("新增五武装身份缺失、重复或只存在一半");
        int firstWeapon = mek.getMekWeaponInfoMap().size() - 5, firstSkill = waz.getSkillList().size() - 5;
        var b = mek.getMekMaterialBlock();
        if (firstWeapon < 0 || firstSkill < 0 || b == null || b.getTrailingEntries().size() != mek.getMekWeaponInfoMap().size())
            throw invalid("新增五武装尾表或Material布局不完整");
        for (int i = 0; i < 5; i++) {
            var w = mek.getMekWeaponInfoMap().get(firstWeapon + i); var s = waz.getSkillList().get(firstSkill + i);
            if (w == null || !NEW_NAMES.get(i).equals(w.getWeaponName()) || !Integer.valueOf(firstSkill + i).equals(w.getWazSequence())
                    || !NEW_NAMES.get(i).equals(s.getSkillNameJapanese()) || !NEW_ENGLISH.get(i).equals(s.getSkillNameEnglish()))
                throw invalid("新增五武装必须保持完整双名、引用和尾部顺序");
        }
        for (int i = 0; i < 5; i++) mek.getMekWeaponInfoMap().remove(firstWeapon + i);
        waz.getSkillList().subList(firstSkill, firstSkill + 5).clear();
        b.getTrailingEntries().subList(firstWeapon, firstWeapon + 5).clear();
        b.getEntries().subList(b.getRegularEntries().size() + firstWeapon, b.getEntries().size()).clear();
        return true;
    }

    private static void append(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                               int variant, int heat, String description, Consumer<Waz.Skill> editor, Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                NEW_NAMES.get(variant), NEW_ENGLISH.get(variant), heat, description, editor, materials);
    }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("追加武装DTO复制失败", e); } }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Wilhelm新六武装输入不符: " + message); }

}
