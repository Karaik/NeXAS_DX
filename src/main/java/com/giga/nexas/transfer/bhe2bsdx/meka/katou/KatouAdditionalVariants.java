package com.giga.nexas.transfer.bhe2bsdx.meka.katou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import java.io.IOException;
import java.util.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** カトウの追加武装。踏み込みと実際の攻撃姿勢を同じ私有アクションに配置する。 */
final class KatouAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private KatouAdditionalVariants() { }

    static void append(Mek mek, Waz waz) {
        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class); appendStaged(stagedMek, stagedWaz);
        int oldWeapons = mek.getMekWeaponInfoMap().size(), oldSkills = waz.getSkillList().size();
        int added = stagedMek.getMekWeaponInfoMap().size() - oldWeapons;
        if ((added != 0 && added != 5) || stagedWaz.getSkillList().size() - oldSkills != added) throw invalid("追加件数が対応しない");
        if (added == 0) return;
        Map<Integer, Mek.MekWeaponInfo> weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        for (int i = oldWeapons; i < oldWeapons + added; i++) weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        List<Waz.Skill> skills = new ArrayList<>(waz.getSkillList()); skills.addAll(stagedWaz.getSkillList().subList(oldSkills, oldSkills + added));
        var material = copy(mek.getMekMaterialBlock(), Mek.MekMaterialBlock.class);
        var regular = new ArrayList<>(mek.getMekMaterialBlock().getRegularEntries()); var trailing = new ArrayList<>(mek.getMekMaterialBlock().getTrailingEntries());
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries().subList(oldWeapons, oldWeapons + added));
        List<Mek.MekMaterialBlock.PluginEntry> entries = new ArrayList<>(regular); entries.addAll(trailing);
        material.setRegularEntries(regular); material.setTrailingEntries(trailing); material.setEntries(entries);
        mek.setMekWeaponInfoMap(weapons); mek.setMekMaterialBlock(material); waz.setSkillList(skills);
    }

    private static void appendStaged(Mek mek, Waz waz) {
        var entry = skill(waz, "トンファー：トンファー接近", "S_HAMMER07", 2);
        var elbow = skill(waz, "トンファー：トンファーエルボー", "STRAIGHT04", 1);
        var kick = skill(waz, "サッカーボールキック", "LOWKICK04", 1);
        var slam = skill(waz, "トンファー：トンファー振り下ろし", "S_HAMMER08", 2);
        var missile = skill(waz, "ミサイルランチャー", "0002", 3);
        var cannon = skill(waz, "キャノン砲", "N_MISSILE04", 4);
        var elbowWeapon = weapon(mek, waz, elbow, "トンファーエルボー", "0001");
        var cannonWeapon = weapon(mek, waz, cannon, "キャノン砲", "0005");

        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, entry, "トンファー接近", "0009"), entry,
                "トンファー・踏込肘", "DX_TONFA_ENTRY_ELBOW", 2,
                "踏み込んで正面の敵に肘を打ち込む。肘を伸ばしたところから次の武装につなげられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 6, 12);
                    action.step(0, 5, 28);
                    action.pose(entry, 0, 26, 0, 1);
                    elbowStrike(action, elbow, 2);
                }, elbowWeapon);

        CharacterWeaponVariants.append(mek, waz, elbowWeapon, elbow,
                "トンファー・引き肘", "DX_TONFA_RECOIL_ELBOW", 2,
                "小さく踏み込んで肘を突き出す。出し切ると一歩引き、肘を当てた直後は別の武装につなげられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 5, 12);
                    action.step(0, 3, 22);
                    action.pose(elbow, 0, 3, 0, 0);
                    elbowStrike(action, elbow, 1);
                    action.step(8, 10, -12);
                });

        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, kick, "サッカーボールキック", "PUNCH"), kick,
                "蹴崩し・追い肘", "DX_KICK_CONFIRM_ELBOW", 3,
                "前へ踏み込んで蹴り、続けて肘を突き出す。蹴りから別の武装に切り替えることもできる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 5, 15);
                    action.step(0, 5, 24);
                    action.pose(kick, 0, 34, 0, 1);
                    action.pose(kick, 0, 37, 2, 3);
                    action.pose(kick, 0, 39, 4, 5);
                    action.pose(kick, 0, 41, 6, 6);
                    action.strike(kick, 0, 37, 2, 6, 48);
                    action.sound(kick, 0, 32, 1);
                    elbowStrike(action, elbow, 7);
                }, elbowWeapon);

        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, slam, "トンファー振り下ろし", "0011"), slam,
                "トンファー・叩き納め", "DX_TONFA_SLAM_STOW", 3,
                "踏み込みざまにトンファーを振り下ろす。地上の敵を叩き、振り切る前から次の攻撃に移れる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 6, 13);
                    action.step(0, 5, 25);
                    action.pose(slam, 0, 41, 0, 1);
                    action.pose(slam, 0, 44, 2, 4);
                    action.pose(slam, 0, 47, 5, 7);
                    action.pose(slam, 0, 50, 8, 9);
                    action.pose(slam, 0, 53, 10, 13);
                    action.strike(slam, 0, 44, 2, 9, 78);
                    action.sound(slam, 0, 44, 2);
                });

        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, missile, "ミサイルランチャー", "MISSILE"), missile,
                "ミサイル・二段牽制", "DX_MISSILE_TWO_BURST", 2,
                "正面へ低く砲弾を撃ち、続けてミサイルを放つ。初弾を出した時点で次の武装へつなげられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 10);
                    action.pose(missile, 0, 4, 0, 6);
                    action.pose(missile, 2, 20, 7, 10);
                    action.shot(cannon, 2, 3, 0, 0, 54, 0);
                    action.sound(cannon, 2, 3, 0);
                    action.projectile(missile, 1, 9, 0, 4);
                    action.sound(missile, 0, 3, 4);
                }, cannonWeapon);
    }

    private static void elbowStrike(PrivateWeaponAction action, Waz.Skill elbow, int start) {
        action.pose(elbow, 0, 7, start, start + 1);
        action.pose(elbow, 0, 9, start + 2, start + 3);
        action.pose(elbow, 0, 11, start + 4, start + 5);
        action.pose(elbow, 0, 13, start + 6, start + 8);
        action.strike(elbow, 0, 7, start, start + 7, 44);
        action.sound(elbow, 0, 6, start);
    }

    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("Katou DTOコピー失敗", e); } }
    private static IllegalStateException invalid(String message) { return new IllegalStateException("Katou追加武装入力不符: " + message); }
}
