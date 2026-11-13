package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** この役割だけの追加分を独立コピー上で検証し、成功した表だけ公開する。 */
final class TsukuyomiAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private TsukuyomiAdditionalVariants() { }

    static void appendAll(Mek targetMek, Waz targetWaz) {
        Mek mek = copy(targetMek, Mek.class);
        Waz waz = copy(targetWaz, Waz.class);
        Waz.Skill swift = skill(waz, "疾風", "0011", 2);
        CEventVal gate = cancelDonor(swift, 1, 43);
        Waz.Skill sheath = skill(waz, "納刀", "0008", 1);

        Mek.MekWeaponInfo sheathWeapon = weapon(mek, waz, sheath, "納刀", "0003");

        int group = mek.getMekBasicInfo().getWazFileSequence();
        int sheathIndex = waz.getSkillList().indexOf(sheath);
        CEventValRandom gravityTemplate = at(swift, 1, 21, CEventValRandom.class, 0, 0);

        append(mek, waz, "打突", "0001", "NAGE", 1, "打突・留め", "DX_DATOTSU_HOLD", 5,
                "低く踏み込んで打突を放ち、相手の近くで足を止める。命中後は別の技へつなぐか、納刀して次の攻めを選べる。", copy -> {
                    replace(at(copy, 1, 18, CEventValRandom.class, 9, 31), List.of(0, 20, 0, 0, 4, 0));
                    replace(at(copy, 1, 18, CEventValRandom.class, 40, 48), List.of(0, 6, 0, 0, 8, 0));
                    replace(at(copy, 1, 19, CEventValRandom.class, 9, 31), List.of(0, 0, 0, 0, 0, 0));
                    replace(at(copy, 1, 19, CEventValRandom.class, 42, 42), List.of(1, 0, 0, 0, 0, 0));
                    gravity(at(copy, 1, 21, CEventValRandom.class, 0, 0));
                    directHit(at(copy, 1, 41, CEventHit.class, 43, 50), 75, 43, 50);
                    cancel(copy, 1, 51, gate);
                    CEventChange exit = at(copy, 1, 71, CEventChange.class, 76, 76);

                    exit.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(group, sheathIndex)));
                }, sheathWeapon);

        append(mek, waz, "一威", "0005", "SWORD_KAITEN", 2, "一威・止刃", "DX_ICHII_BRAKE", 6,
                "一威の踏み込みを抑え、斬った後に相手を追い越しにくくする。近い間合いを保ち、袈裟や打突へ攻めをつなぐ。", copy -> {
                    replace(at(copy, 2, 18, CEventValRandom.class, 8, 10), List.of(0, 28, 0, 0, 4, 0));
                    replace(at(copy, 2, 18, CEventValRandom.class, 11, 24), List.of(1, 0, 0, 0, 0, 0));
                    gravity(at(copy, 2, 21, CEventValRandom.class, 20, 20));
                    add(copy, 2, 21, constant(gravityTemplate, 2, 11, 50));
                    directHit(at(copy, 2, 41, CEventHit.class, 7, 10), 120, 7, 10);

                });

        append(mek, waz, "逆風", "0003", "SWORD_TATE", 3, "逆風・返し", "DX_GYAKUFU_RETURN", 6,
                "斬り上げた後の攻めを選びやすくした逆風。空中では跳ね上がりを抑えて返し、低い位置の相手を狙う。", copy -> {
                    directHit(at(copy, 1, 41, CEventHit.class, 24, 27), 100, 24, 27);
                    cancel(copy, 1, 28, gate);
                    gravity(at(copy, 1, 21, CEventValRandom.class, 0, 0));
                    replace(at(copy, 2, 19, CEventValRandom.class, 14, 16), List.of(0, 12, 0, 0, 4, 0));
                    directHit(at(copy, 2, 41, CEventHit.class, 10, 11), 90, 10, 11);

                });

        append(mek, waz, "銃撃", "G_LAUNCHER04", "0008", 3, "銃撃・離脱", "DX_GUNSHOT_RETREAT", 7,
                "一発撃った後に短く退き、刀を振る間合いを取り直す。射撃後に別の技へ移ることもできるが、背後の壁には注意。", copy -> {

                    gravity(at(copy, 3, 21, CEventValRandom.class, 18, 18));
                    if (!events(copy, 3, 18).isEmpty()) throw invalid("銃撃の後退slotが既に使用されています");
                    CEventValRandom originalLift = at(copy, 2, 19, CEventValRandom.class, 18, 25);

                    CEventValRandom retreat = constant(originalLift, 3, 18, 0);
                    retreat.setEndFrame(25);
                    retreat.setInt2(-12);
                    add(copy, 3, 18, retreat);
                });

        append(mek, waz, "切返", "0004", "KIRIKAESHI", 1, "切返・二連", "DX_KIRIKAESHI_DOUBLE", 8,
                "重い切り返しを二拍に分け、刃の届く位置を続けて攻める。重い二撃を続けて叩き込み、撃ち終わりは射撃や別の斬撃へ移れる。", copy -> {
                    CEventHit hit = at(copy, 1, 41, CEventHit.class, 54, 65);
                    if (!Integer.valueOf(1).equals(hit.getHitCount()) || !Integer.valueOf(0).equals(hit.getHitInterval()))
                        throw invalid("切返の単発Hitが変更されています");
                    directHit(hit, 120, 54, 65);
                    hit.setHitCount(2); hit.setHitInterval(7);
                    replace(at(copy, 1, 18, CEventValRandom.class, 54, 59), List.of(0, 4, 0, 0, 8, 0));
                    replace(at(copy, 1, 18, CEventValRandom.class, 60, 63), List.of(0, 24, 0, 0, 8, 0));
                    cancel(copy, 1, 66, gate);

                });

        // No new rows escape until every donor and every already-present variant has passed validation.
        publishAppended(targetMek, targetWaz, mek, waz);
    }

    private static void publishAppended(Mek targetMek, Waz targetWaz, Mek stagedMek, Waz stagedWaz) {
        int oldWeapons = targetMek.getMekWeaponInfoMap().size();
        int oldSkills = targetWaz.getSkillList().size();
        int appended = stagedMek.getMekWeaponInfoMap().size() - oldWeapons;
        if (appended < 0 || stagedWaz.getSkillList().size() - oldSkills != appended)
            throw invalid("追加された武装と主WAZの件数が一致しません");
        if (oldWeapons == stagedMek.getMekWeaponInfoMap().size()
                && oldSkills == stagedWaz.getSkillList().size()) return;
        Map<Integer, Mek.MekWeaponInfo> weapons = new LinkedHashMap<>(targetMek.getMekWeaponInfoMap());
        for (int i = oldWeapons; i < stagedMek.getMekWeaponInfoMap().size(); i++)
            weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        List<Waz.Skill> skills = new ArrayList<>(targetWaz.getSkillList());
        skills.addAll(stagedWaz.getSkillList().subList(oldSkills, stagedWaz.getSkillList().size()));
        var material = copy(targetMek.getMekMaterialBlock(), Mek.MekMaterialBlock.class);
        var regular = new ArrayList<>(targetMek.getMekMaterialBlock().getRegularEntries());
        var trailing = new ArrayList<>(targetMek.getMekMaterialBlock().getTrailingEntries());
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries()
                .subList(oldWeapons, stagedMek.getMekMaterialBlock().getTrailingEntries().size()));
        List<Mek.MekMaterialBlock.PluginEntry> entries = new ArrayList<>(regular);
        entries.addAll(trailing);
        material.setRegularEntries(regular);
        material.setTrailingEntries(trailing);
        material.setEntries(entries);
        targetMek.setMekWeaponInfoMap(weapons);
        targetMek.setMekMaterialBlock(material);
        targetWaz.setSkillList(skills);
    }

    private static void append(Mek mek, Waz waz, String sourceName, String sourceEnglish, String sequence,
                               int phases, String name, String english, int heat, String description,
                               Consumer<Waz.Skill> edit, Mek.MekWeaponInfo... materials) {
        Waz.Skill source = skill(waz, sourceName, sourceEnglish, phases);

        var sourceWeapon = weapon(mek, waz, source, sourceName, sequence);
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source, name, english, heat, description, edit, materials);
    }

    private static <T> T copy(T source, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(source), type);
        } catch (IOException error) {
            throw new IllegalStateException("Tsukuyomi追加武装の独立コピーに失敗しました", error);
        }
    }

    private static <T extends SkillInfoObject> T at(Waz.Skill skill, int phase, int slot, Class<T> type, int start, int end) {
        return event(skill, phase, slot, type, start, end, start, end);
    }

    private static List<SkillInfoObject> events(Waz.Skill skill, int phase, int slot) {
        var units = skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection().stream()
                .filter(unit -> Integer.valueOf(slot).equals(unit.getUnitQuantity())).toList();
        if (units.size() > 1) throw invalid("重複slot " + slot);
        return units.isEmpty() ? List.of() : units.get(0).getSkillInfoObjectList();
    }

    private static void add(Waz.Skill skill, int phase, int slot, SkillInfoObject event) {
        var units = skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection();
        var matches = units.stream().filter(unit -> Integer.valueOf(slot).equals(unit.getUnitQuantity())).toList();
        if (matches.size() > 1) throw invalid("重複slot " + slot);
        SkillUnit unit;
        if (matches.isEmpty()) {
            unit = new SkillUnit(slot, "追加武装の専用イベント");
            units.add(unit);
            units.sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        } else unit = matches.get(0);
        event.setSlotNum(slot);
        unit.getSkillInfoObjectList().add(event);
        unit.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame));
    }

    private static void replace(CEventValRandom e, List<Integer> target) {
        e.setInt1(target.get(0)); e.setInt2(target.get(1)); e.setInt3(target.get(2));
        e.setInt4(target.get(3)); e.setInt5(target.get(4)); e.setInt6(target.get(5));
    }

    private static void gravity(CEventValRandom event) {
        event.setInt2(50); event.setInt5(50);
    }

    private static CEventValRandom constant(CEventValRandom donor, int type, int frame, int value) {

        CEventValRandom result = copy(donor, CEventValRandom.class); result.setTypeId(type);
        result.setStartFrame(frame); result.setEndFrame(frame);
        result.setInt1(0); result.setInt2(value); result.setInt3(0);
        result.setInt4(0); result.setInt5(value); result.setInt6(0);
        return result;
    }

    private static CEventVal cancelDonor(Waz.Skill skill, int phase, int frame) {
        return at(skill, phase, 47, CEventVal.class, frame, frame);
    }

    private static void cancel(Waz.Skill skill, int phase, int frame, CEventVal donor) {
        CEventVal result = copy(donor, CEventVal.class);
        result.setStartFrame(frame); result.setEndFrame(frame);
        add(skill, phase, 47, result);
    }

    private static void directHit(CEventHit hit, int targetPower, int start, int end) {

        attack(hit, start, end, targetPower).run();
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("Tsukuyomi追加武装拒否: " + message);
    }
}
