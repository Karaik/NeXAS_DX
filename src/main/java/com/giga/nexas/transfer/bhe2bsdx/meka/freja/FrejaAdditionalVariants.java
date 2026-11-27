package com.giga.nexas.transfer.bhe2bsdx.meka.freja;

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

/** 既存の原技改造を保ち、この役割の追加六武装だけを一括公開する。 */
final class FrejaAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private FrejaAdditionalVariants() { }

    static void appendAll(Mek targetMek, Waz targetWaz) {
        Mek mek = copy(targetMek, Mek.class);
        Waz waz = copy(targetWaz, Waz.class);
        Waz.Skill javelin = skill(waz, "ジャベリン", "G_BIT03", 1);
        CEventVal gate = cancelDonor(javelin, 1, 13);

        Waz.Skill uppercut = skill(waz, "斬り上げ", "SCYTHE04", 2);
        CEventValRandom gravityTemplate = at(uppercut, 1, 21, CEventValRandom.class, 48, 48);

        Waz.Skill backkick = skill(waz, "バックキック", "0004", 2);
        CEventValRandom liftTemplate = at(backkick, 1, 19, CEventValRandom.class, 19, 26);

        append(mek, waz, "スピア", "0002", "0003", 5, "スピア・留め突き", "DX_SPEAR_ANCHOR", 7,
                "突き抜ける勢いを抑え、槍の届く間合いに留まるスピア。攻撃後は斬り上げやバックキックへ移り、距離を選び直せる。", copy -> {
                    replace(at(copy, 3, 18, CEventValRandom.class, 1, 8), List.of(0, 32, 0, 0, 8, 0));
                    replace(at(copy, 5, 18, CEventValRandom.class, 12, 15), List.of(0, 32, 0, 0, 8, 0));
                    directHit(singleEvent(copy, 3, 41, CEventHit.class), 250, 3, 10);
                    directHit(singleEvent(copy, 5, 41, CEventHit.class), 250, 16, 24);

                    cancel(copy, 3, 11, gate);
                    cancel(copy, 5, 25, gate);
                });

        append(mek, waz, "斬り上げ", "SCYTHE04", "0005", 2, "斬り上げ・低空", "DX_UPPERCUT_LOW", 6,
                "自機の跳ね上がりを抑えた斬り上げ。槍が届く高さを保ち、投擲や次の打撃へ攻めをつなぐ。高い相手を追い続ける技ではない。", copy -> {
                    replace(at(copy, 1, 19, CEventValRandom.class, 33, 39), List.of(0, 8, 0, 0, 0, 0));
                    replace(at(copy, 1, 18, CEventValRandom.class, 29, 32), List.of(0, 0, 0, 0, 8, 0));
                    replace(at(copy, 1, 18, CEventValRandom.class, 33, 51), List.of(0, 4, 0, 0, 0, 0));
                    directHit(at(copy, 1, 41, CEventHit.class, 29, 44), 240, 29, 44);
                    add(copy, 1, 21, constant(gravityTemplate, 2, 0, 50));
                    CEventVal jumpEntry = at(copy, 1, 27, CEventVal.class, 0, 0);
                    CEventVal jumpRecovery = at(copy, 1, 27, CEventVal.class, 48, 48);

                    var jumpSlot = copy.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                            .filter(unit -> Integer.valueOf(27).equals(unit.getUnitQuantity())).toList();
                    if (jumpSlot.size() != 1 || jumpSlot.get(0).getSkillInfoObjectList().size() != 2
                            || !jumpSlot.get(0).getSkillInfoUnknownList().isEmpty())
                        throw invalid("斬り上げのjump modifier供体の件数またはFFが変更されています");
                    // 点イベントも開始値を100にする。48fの回復点でも一時的に0へ戻さない。
                    jumpEntry.setInt2(100); jumpEntry.setInt4(100);
                    jumpRecovery.setInt2(100);
                    if (!events(copy, 2, 19).isEmpty() || !events(copy, 2, 21).isEmpty())
                        throw invalid("斬り上げの回復入口が既に変更されています");
                    for (int slot : List.of(27, 28, 47)) {
                        boolean occupied = copy.getPhasesInfo().get(1).getSkillUnitCollection().stream()
                                .filter(unit -> Integer.valueOf(slot).equals(unit.getUnitQuantity()))
                                .anyMatch(unit -> !unit.getSkillInfoObjectList().isEmpty() || !unit.getSkillInfoUnknownList().isEmpty());
                        if (occupied) throw invalid("斬り上げの回復modifier・取消入口が既に変更されています");
                    }
                    add(copy, 2, 19, constant(liftTemplate, 3, 0, 0));
                    add(copy, 2, 21, constant(gravityTemplate, 2, 0, 50));
                    add(copy, 2, 27, modifier100(jumpEntry));
                    add(copy, 2, 28, modifier100(jumpEntry));
                    cancel(copy, 2, 0, gate);
                    openOrdinaryAfterSd(copy, 159, 44);
                    cancel(copy, 1, 45, gate);
                });

        Waz.Skill walking = skill(waz, "歩行01", "WALK01", 1);
        CEventTerm center = position(at(walking, 1, 48, CEventEffect.class, 15, 15));
        Waz.Skill flame = skill(waz, "火炎弾", "0005", 1);
        append(mek, waz, "バックキック", "0004", "BLOW2", 2, "バックキック・退避", "DX_BACKKICK_RETREAT", 5,
                "後ろ蹴りと同時に正面へ火炎弾を一発放ち、後方へ退く。発射直後から次の武装へつなげられる。", copy -> {
                    replace(at(copy, 1, 19, CEventValRandom.class, 19, 26), List.of(0, 0, 0, 0, 0, 0));
                    gravity(at(copy, 1, 21, CEventValRandom.class, 3, 3));
                    gravity(at(copy, 1, 21, CEventValRandom.class, 46, 46));
                    CEventHit hit = singleEvent(copy, 1, 41, CEventHit.class);
                    directHit(hit, 300, hit.getStartFrame(), 32);
                    CEventValRandom pushOff = at(copy, 1, 18, CEventValRandom.class, 19, 36);
                    replace(pushOff, List.of(0, 28, 0, 0, 4, 0));
                    pushOff.setStartFrame(hit.getStartFrame() + 2);
                    CEventEffect cover = centeredFlame(realEffects(flame, 1).get(0), center);
                    cover.setStartFrame(hit.getStartFrame());
                    cover.setEndFrame(hit.getStartFrame());
                    add(copy, 1, 48, cover);
                    replace(at(copy, 1, 18, CEventValRandom.class, 37, 55), List.of(1, 0, 0, 0, 0, 0));
                    openOrdinaryAfterSd(copy, 132, hit.getStartFrame());
                    cancel(copy, 1, hit.getStartFrame() + 1, gate);
                });

        append(mek, waz, "スイング", "0003", "0004", 1, "スイング・双薙ぎ", "DX_SWING_DOUBLE", 8,
                "大きな薙ぎ払いを二拍に分けて放つ。重い二撃で届く位置を続けて攻め、撃ち終わりから次の武装へ移れる。", copy -> {
                    CEventHit hit = singleEvent(copy, 1, 41, CEventHit.class);
                    directHit(hit, 180, 42, 51);
                    hit.setHitCount(2); hit.setHitInterval(6);
                    replace(at(copy, 1, 18, CEventValRandom.class, 37, 41), List.of(0, 8, 0, 0, 20, 0));
                    cancel(copy, 1, 52, gate);

                });

        append(mek, waz, "ジャベリン", "G_BIT03", "RIFLE", 1, "ジャベリン・二段投擲", "DX_JAVELIN_TWO", 5,
                "ジャベリンを二度に分けて投げ、相手の動きを牽制する。二投目までやや隙があるため、離れた間合いで使い、投げ終わりから接近したい。", copy -> {
                    List<CEventEffect> shots = realEffects(copy, 1);
                    if (shots.size() != 1 || events(copy, 1, 48).size() != 1 || !events(copy, 1, 35).isEmpty())
                        throw invalid("ジャベリンの単発経路が変更されています");
                    CEventEffect second = copy(shots.get(0), CEventEffect.class);
                    second.setStartFrame(25); second.setEndFrame(25);
                    // The launch SE is inside this Effect; startup SE and voice remain single.
                    add(copy, 1, 48, second);
                    CEventVal exitGate = cancelDonor(copy, 1, 13);
                    exitGate.setStartFrame(26); exitGate.setEndFrame(26);

                });

        append(mek, waz, "火炎弾", "0005", "SINMISSILE", 1, "火炎弾・扇射", "DX_FLAME_FAN", 6,
                "左右へ広げた火炎弾に中央の一発を加え、前方を広く牽制する。離れた相手の移動を制限し、槍を振る間合いを作る。", copy -> {
                    List<CEventEffect> shots = realEffects(copy, 1);
                    if (shots.size() != 2 || events(copy, 1, 48).size() != 4) throw invalid("火炎弾の実弾と装飾の組が変更されています");
                    CEventWazaSelect leftRef = reference(shots.get(0)), rightRef = reference(shots.get(1));
                    if (!Objects.equals(leftRef.getWazFileNo(), rightRef.getWazFileNo())
                            || !Objects.equals(leftRef.getWazSequenceNo(), rightRef.getWazSequenceNo()))
                        throw invalid("火炎弾の左右参照が一致しません");
                    CEventEffect left = null, right = null;
                    for (CEventEffect shot : shots) {
                        List<Integer> point = effectPosition(shot).getBsdxInfoCollectionList().get(0).getIntList3();
                        if (List.of(0, 1).equals(point) && left == null) left = shot;
                        else if (List.of(0, 2).equals(point) && right == null) right = shot;
                        else throw invalid("火炎弾の左右位置が変更されています");
                    }
                    if (left == null || right == null) throw invalid("火炎弾の左右位置が不足しています");
                    replace(direction(left), List.of(0, 0, 0, 0, 30, 0));
                    replace(direction(right), List.of(0, 0, 0, 0, -30, 0));
                    add(copy, 1, 48, centeredFlame(left, center));

                });

        publishAppended(targetMek, targetWaz, mek, waz);
    }

    private static CEventEffect centeredFlame(CEventEffect original, CEventTerm center) {
        CEventEffect shot = copy(original, CEventEffect.class);
        replace(direction(shot), List.of(0, 0, 0, 0, 0, 0));
        effectEntry(shot, 7).setData(copy(center, CEventTerm.class));
        return shot;
    }

    private static CEventVal modifier100(CEventVal donor) {

        CEventVal result = copy(donor, CEventVal.class);
        result.setStartFrame(0); result.setEndFrame(0);
        return result;
    }

    private static void openOrdinaryAfterSd(Waz.Skill value, int originalEnd, int sdEnd) {
        SkillUnit slot = value.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(47).equals(u.getUnitQuantity())).findFirst().orElseThrow();
        CEventVal sd = at(value, 1, 47, CEventVal.class, 3, originalEnd);
        slot.getSkillInfoUnknownList().clear(); sd.setEndFrame(sdEnd);
    }

    private static CEventEffect.CEventEffectUnit effectEntry(CEventEffect effect, int slot) {
        var values = effect.getCeventEffectUnitList().stream().filter(unit -> Integer.valueOf(slot).equals(unit.getUnitSlotNum())
                && Integer.valueOf(1).equals(unit.getBuffer())).toList();
        if (values.size() != 1) throw invalid("Effect内部slotが不正です: " + slot);
        return values.get(0);
    }

    private static CEventTerm effectPosition(CEventEffect effect) {
        return (CEventTerm) effectEntry(effect, 7).getData();
    }

    private static CEventTerm position(CEventEffect effect) {
        return effectPosition(effect);
    }

    private static CEventValRandom direction(CEventEffect effect) {
        if (!(effectEntry(effect, 29).getData() instanceof CEventValRandom result)
                || !Integer.valueOf(3).equals(result.getTypeId()))
            throw invalid("火炎弾の方向補正式が変更されています");
        return result;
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
            throw new IllegalStateException("Freja追加武装の独立コピーに失敗しました", error);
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

    private static CEventWazaSelect reference(CEventEffect effect) {
        var values = effect.getCeventEffectUnitList().stream()
                .filter(unit -> Integer.valueOf(3).equals(unit.getUnitSlotNum()) && Integer.valueOf(1).equals(unit.getBuffer()))
                .map(CEventEffect.CEventEffectUnit::getData).toList();
        if (values.size() != 1 || !(values.get(0) instanceof CEventWazaSelect result)
                || result.getWazFileNo() == null || result.getWazSequenceNo() == null
                || result.getWazFileNo() < 0 || result.getWazSequenceNo() < 0) throw invalid("Effect参照が変更されています");
        return result;
    }

    private static List<CEventEffect> realEffects(Waz.Skill skill, int phase) {
        return events(skill, phase, 48).stream().filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .filter(effect -> reference(effect).getWazFileNo() != 0).toList();
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("Freja追加武装拒否: " + message);
    }
}
