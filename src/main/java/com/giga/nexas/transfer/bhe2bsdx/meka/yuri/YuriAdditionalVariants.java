package com.giga.nexas.transfer.bhe2bsdx.meka.yuri;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateProjectileReaction;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.*;

/** Yuri専用の六武装。既存の重做を基線に、追加分だけを独立したバッチとして公開する。 */
final class YuriAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private YuriAdditionalVariants() { }

    static void append(FollowupMekaContext context) {
        var mek = context.getReboundMek();
        var waz = context.getReboundWaz();
        Mek stagedMek = copy(mek, Mek.class);
        Waz stagedWaz = copy(waz, Waz.class);
        appendStaged(stagedMek, stagedWaz);
        if (stagedMek.getMekWeaponInfoMap().size() > mek.getMekWeaponInfoMap().size()) {
            installPulse(context, stagedMek, stagedWaz);
        }
        publishNewRows(mek, waz, stagedMek, stagedWaz);
    }

    private static void publishNewRows(Mek mek, Waz waz, Mek stagedMek, Waz stagedWaz) {
        int oldWeapons = mek.getMekWeaponInfoMap().size();
        int oldSkills = waz.getSkillList().size();
        int appended = stagedMek.getMekWeaponInfoMap().size() - oldWeapons;
        if (appended < 0 || stagedWaz.getSkillList().size() - oldSkills != appended + (appended == 0 ? 0 : 1))
            throw invalid("追加表の件数が対応していない");
        if (appended == 0) return; // 再実行でも、呼出元が保持する既存行の同一性は変えない。
        Map<Integer, Mek.MekWeaponInfo> weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        for (int i = oldWeapons; i < stagedMek.getMekWeaponInfoMap().size(); i++)
            weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        List<Waz.Skill> skills = new ArrayList<>(waz.getSkillList());
        skills.addAll(stagedWaz.getSkillList().subList(oldSkills, stagedWaz.getSkillList().size()));
        var material = copy(mek.getMekMaterialBlock(), Mek.MekMaterialBlock.class);
        var regular = new ArrayList<>(mek.getMekMaterialBlock().getRegularEntries());
        var trailing = new ArrayList<>(mek.getMekMaterialBlock().getTrailingEntries());
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries().subList(oldWeapons,
                stagedMek.getMekMaterialBlock().getTrailingEntries().size()));
        List<Mek.MekMaterialBlock.PluginEntry> entries = new ArrayList<>(regular);
        entries.addAll(trailing);
        material.setRegularEntries(regular);
        material.setTrailingEntries(trailing);
        material.setEntries(entries);
        // 全供体・副本の検査完了後、新しい行だけを公開し既存オブジェクトは保持する。
        mek.setMekWeaponInfoMap(weapons);
        mek.setMekMaterialBlock(material);
        waz.setSkillList(skills);
    }

    private static void installPulse(FollowupMekaContext context, Mek mek, Waz waz) {
        var burst = skill(waz, "パルス・三点射", "DX_PULSE_THREE", 3);
        var mine = skill(waz, "マイン・援護射撃", "DX_MINE_RETREAT", 2);
        var reference = effectReference(realLaunch(burst, 2));
        int sourceGroup = reference.getWazFileNo();
        int sourceSkill = reference.getWazSequenceNo();
        var kick = skill(waz, "サイドステップキック", "SIDESTEPKICK04", 2);
        var body = PrivateProjectileReaction.copy(context, reference, singleEvent(kick, 1, 41, CEventHit.class),
                "◆ユーリ：牽制パルス", "DX_PULSE_STAGGER_SHOT", 17, 19);
        int local = waz.getSkillList().size();
        for (var unit : List.of(unit(burst, 2, 48), unit(mine, 1, 48))) {
            for (var event : unit.getSkillInfoObjectList()) {
                var shot = effectReference((CEventEffect)event);
                if (shot.getWazFileNo() == sourceGroup && shot.getWazSequenceNo() == sourceSkill) {
                    shot.setWazFileNo(mek.getMekBasicInfo().getWazFileSequence());
                    shot.setWazSequenceNo(local);
                }
            }
        }
        waz.getSkillList().add(body);
    }

    private static void appendStaged(Mek mek, Waz waz) {
        var dagger = skill(waz, "ダガー", "0007", 1);
        var assassin = skill(waz, "アサシンダガー", "STRAIGHT04", 4);
        var sidestep = skill(waz, "サイドステップキック", "SIDESTEPKICK04", 2);
        var pulse = skill(waz, "パルスライフル", "RIFLE4", 3);
        var sniper = skill(waz, "スナイパーライフル", "RIFLE04", 4);
        var mine = skill(waz, "マインスイーパ：避", "MINE_S05", 2);

        CEventVal ordinaryGate = at(pulse, 2, 47, CEventVal.class, 3, 3);

        CEventChange normalEnd = at(dagger, 1, 71, CEventChange.class, 43, 43);

        appendOne(mek, waz, dagger, "PUNCH", "ダガー・刻み", "DX_DAGGER_LINK", 2,
                "短く踏み込んでダガーを刻む。刃を出した直後から次の武装へつなげられる。", value -> {
                    CEventValRandom stride = at(value, 1, 18, CEventValRandom.class, 6, 10);
                    replaceSix(stride, List.of(0, 24, 0, 0, 10, 0));
                    replaceSix(at(value, 1, 18, CEventValRandom.class, 11, 12), List.of(0, 20, 0, 0, 4, 0));
                    CEventEffect slash = realLaunch(value, 1);
                    CEventVal unlock = at(value, 1, 47, CEventVal.class, 20, 20);
                    setFrames(unlock, slash.getStartFrame() + 1, slash.getStartFrame() + 1);
                    unlock.setInt4(1);
                    replaceGravity(value, 1, 0);
                    retimePhase(value, 0, 1, 3);
                });

        appendOne(mek, waz, assassin, "0004", "アサシンダガー・速刺", "DX_ASSASSIN_QUICK", 3,
                "正面へ踏み込み、鋭い刺突を放つ。命中時は追撃の刃を残し、別の武装へ移れる。", value -> {
                    // The preparation waits for both distance and a jump. Start with the strike itself.
                    value.getSkillSuffixList().subList(0, 2).clear();
                    var opening = at(value, 3, 18, CEventValRandom.class, 0, 0);
                    replaceSix(opening, List.of(0, 30, 0, 0, 30, 0));
                    var approach = at(value, 3, 18, CEventValRandom.class, 36, 43);
                    replaceSix(approach, List.of(0, 18, 0, 0, 8, 0));
                    CEventHit hit = singleEvent(value, 3, 41, CEventHit.class);
                    attack(hit, 44, 52, 150).run();
                    hit.setInt13(0);
                    hit.setInt16(0);
                    hit.setSelfStunFrame(1); // The collision itself opens ordinary followups.
                    addGate(value, 3, 48, ordinaryGate);
                    addConstant(value, 3, 21, 2, 0, 50);
                    retimePhase(value, 2, f -> f <= 44 ? f / 7 : 6 + Math.min(f - 44, 8) + Math.max(f - 52, 0) / 5);
                    retimePhase(value, 3, 1, 4);
                });

        appendOne(mek, waz, sidestep, "NAGE", "サイドステップ・地走", "DX_SIDESTEP_GROUND", 2,
                "地面を滑って正面へ蹴りを入れる。相手の近くに残り、当たったところでダガーや射撃を重ねられる。", value -> {
                    value.getPhasesInfo().get(0).getSkillUnitCollection().remove(unit(value, 1, 20));
                    replaceSix(at(value, 1, 19, CEventValRandom.class, 29, 46), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 19, 3, 0, 0);
                    replaceSix(at(value, 2, 19, CEventValRandom.class, 0, 9), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 21, 2, 0, 50);
                    replaceGravity(value, 2, 0);
                    CEventValRandom step = at(value, 1, 18, CEventValRandom.class, 14, 28);
                    step.setStartFrame(8);
                    replaceSix(step, List.of(0, 30, 0, 0, 8, 0));
                    attack(at(value, 1, 41, CEventHit.class, 18, 42), 18, 42, 110).run();
                    at(value, 1, 47, CEventVal.class, 0, 53).setEndFrame(20);
                    addGate(value, 1, 21, ordinaryGate);
                    addGate(value, 2, 0, ordinaryGate);
                    retimePhase(value, 0, 1, 3);
                    retimePhase(value, 1, 1, 3);
                });

        appendOne(mek, waz, pulse, "0001", "パルス・三点射", "DX_PULSE_THREE", 2,
                "一度押すと正面へ三発続けて撃つ。一発目から他の武装へ切り替えられる。", value -> {
                    at(value, 1, 35, CEventVal.class, 0, 0).setInt4(3);
                    CEventEffect shot = realLaunch(value, 2);
                    aimStraight(shot);
                    // The two native budget tests still terminate the burst. A tap also fires all three.
                    CEventChange repeat = (CEventChange) unit(value, 2, 71).getSkillInfoObjectList().get(0);
                    repeat.getBsdxInfoCollectionList1().removeIf(t -> List.of(2, 4, 1).equals(t.getTypeList()));
                    repeat.setFlag(repeat.getBsdxInfoCollectionList1().size());
                    retimePhase(value, 0, 1, 6);
                    retimePhase(value, 1, 1, 2);
                    retimePhase(value, 2, 1, 5);
                });

        appendOne(mek, waz, sniper, "0002", "狙撃・一射離脱", "DX_SNIPER_SINGLE", 3,
                "一度押すと正面へ狙撃弾を放つ。発射の直後から別の武装に切り替えられる。", value -> {
                    // Use the ordinary shot on entry. Its recoil and muzzle flash still accompany the bullet.
                    value.getSkillSuffixList().subList(0, 2).clear();
                    value.getPhasesInfo().get(2).getSkillUnitCollection().remove(unit(value, 3, 35));
                    replaceSix(at(value, 3, 18, CEventValRandom.class, 3, 7), List.of(0, 0, 0, 0, 0, 0));
                    CEventEffect shot = realLaunch(value, 3);
                    CEventEffect flash = unit(value, 3, 48).getSkillInfoObjectList().stream()
                            .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                            .filter(e -> e != shot && Objects.equals(e.getStartFrame(), shot.getStartFrame()))
                            .findFirst().orElseThrow();
                    // Origin and flash share the shooter's gun mount even on a tap.
                    CEventTerm muzzle = (CEventTerm) effectPart(flash, 7).getData();
                    effectPart(shot, 7).setData(copy(muzzle, CEventTerm.class));
                    var lateEffect = at(value, 3, 48, CEventEffect.class, 40, 40);
                    unit(value, 3, 48).getSkillInfoObjectList().remove(lateEffect);
                    CEventChange end = copy(normalEnd, CEventChange.class);
                    setFrames(end, 12, 12);
                    unit(value, 3, 71).setSkillInfoObjectList(new ArrayList<>(List.of(end)));
                    retimePhase(value, 3, 1, 5);
                });

        appendOne(mek, waz, mine, "0009", "マイン・援護射撃", "DX_MINE_RETREAT", 2,
                "正面へパルス弾を撃ちながら地雷を置く。撃ち終わりに次の武装へ移れ、残った地雷も爆発する。", value -> {
                    CEventEffect drop = realLaunch(value, 1);
                    CEventEffect shot = copy(realLaunch(pulse, 2), CEventEffect.class);
                    aimStraight(shot);
                    setFrames(shot, drop.getStartFrame(), drop.getStartFrame());
                    unit(value, 1, 48).getSkillInfoObjectList().add(shot);
                    replaceSix(at(value, 1, 19, CEventValRandom.class, 10, 25), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 19, 3, 0, 0);
                    replaceGravity(value, 1, 10);
                    addConstant(value, 1, 21, 2, 0, 50);
                    replaceSix(at(value, 1, 18, CEventValRandom.class, 10, 25), List.of(0, 8, 0, 0, 0, 0));
                    addConstant(value, 1, 18, 3, 26, 0);
                    var recovery = at(value, 1, 47, CEventVal.class, 11, 46);
                    recovery.setInt2(1);
                    recovery.setInt4(1);
                    addGate(value, 2, 0, ordinaryGate);
                    retimePhase(value, 0, 1, 4);
                    retimePhase(value, 1, 1, 4);
                }, weapon(mek, waz, pulse, "パルスライフル", "0001"));
    }

    private static CEventEffect.CEventEffectUnit effectPart(CEventEffect effect, int slot) {
        return effect.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == slot && u.getBuffer() == 1)
                .findFirst().orElseThrow();
    }

    private static void aimStraight(CEventEffect shot) {
        setSix((CEventValRandom) effectPart(shot, 29).getData(), List.of(0, 0, 0, 0, 0, 0));
        setSix((CEventValRandom) effectPart(shot, 31).getData(), List.of(0, 32, 0, 0, 32, 0));
    }

    private static void appendOne(Mek mek, Waz waz, Waz.Skill source, String sequence,
                                  String name, String english, int heat, String description,
                                  Consumer<Waz.Skill> edit, Mek.MekWeaponInfo... materials) {

        var sourceWeapon = weapon(mek, waz, source, source.getSkillNameJapanese(), sequence);
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source, name, english, heat, description, value -> {
            edit.accept(value);
            clearActionHeat(value);
        }, materials);
    }

    private static <T extends SkillInfoObject> T at(Waz.Skill value, int phase, int slot, Class<T> type, int start, int end) {
        return event(value, phase, slot, type, start, end, start, end);
    }

    private static SkillUnit unit(Waz.Skill value, int phase, int slot) {
        var units = value.getPhasesInfo().get(phase - 1).getSkillUnitCollection();
        var matches = units.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (matches.size() != 1) throw invalid("P" + phase + " slot" + slot + " が一意ではない");
        return matches.get(0);
    }

    private static void replaceSix(CEventValRandom value, List<Integer> target) {

        setSix(value, target);
    }

    private static void setSix(CEventValRandom value, List<Integer> target) {
        value.setInt1(target.get(0)); value.setInt2(target.get(1)); value.setInt3(target.get(2));
        value.setInt4(target.get(3)); value.setInt5(target.get(4)); value.setInt6(target.get(5));
    }

    private static void replaceGravity(Waz.Skill value, int phase, int frame) {
        CEventValRandom gravity = at(value, phase, 21, CEventValRandom.class, frame, frame);

        setSix(gravity, List.of(0, 50, 0, 0, 50, 0));
    }

    private static void addConstant(Waz.Skill skill, int phase, int slot, int type, int frame, int number) {
        if ((slot == 21 && type != 2) || ((slot == 18 || slot == 19) && type != 3))
            throw invalid("定数イベントの型が槽位に合わない");
        SkillUnit target = additionalUnit(skill, phase, slot);
        if (target.getSkillInfoObjectList().stream().anyMatch(e -> frames(e, frame, frame)))
            throw invalid("定数イベントの追加位置が既に占有されている");
        CEventValRandom value = new CEventValRandom(type);
        setFrames(value, frame, frame);
        value.setSlotNum(slot);
        setSix(value, List.of(0, number, 0, 0, number, 0));
        target.getSkillInfoObjectList().add(value);
        target.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame));
    }

    private static void addGate(Waz.Skill skill, int phase, int frame, CEventVal donor) {
        CEventVal gate = copy(donor, CEventVal.class);
        setFrames(gate, frame, frame);
        SkillUnit target = additionalUnit(skill, phase, 47);
        if (target.getSkillInfoObjectList().stream().anyMatch(e -> frames(e, frame, frame)))
            throw invalid("取消窓が既に占有されている");
        gate.setSlotNum(47);
        target.getSkillInfoObjectList().add(gate);
        target.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame));
    }

    private static SkillUnit additionalUnit(Waz.Skill skill, int phase, int slot) {
        var units = skill.getPhasesInfo().get(phase - 1).getSkillUnitCollection();
        var matches = units.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (matches.size() > 1) throw invalid("追加先の槽位が重複している");
        if (matches.size() == 1) return matches.get(0);
        SkillUnit created = new SkillUnit(slot, "追加武装の専用イベント");
        units.add(created);
        units.sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        return created;
    }

    private static CEventWazaSelect effectReference(CEventEffect effect) {
        var matches = effect.getCeventEffectUnitList().stream()
                .filter(u -> Integer.valueOf(3).equals(u.getUnitSlotNum())).toList();
        if (matches.size() != 1 || !Integer.valueOf(1).equals(matches.get(0).getBuffer())
                || !(matches.get(0).getData() instanceof CEventWazaSelect ref)
                || !Integer.valueOf(4).equals(ref.getTypeId()) || ref.getWazFileNo() == null
                || ref.getWazSequenceNo() == null || ref.getWazSequenceNo() < 0)
            throw invalid("EffectのWAZ参照署名が変更された");
        return ref;
    }

    private static CEventEffect realLaunch(Waz.Skill skill, int phase) {
        var matches = unit(skill, phase, 48).getSkillInfoObjectList().stream()
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast)
                .filter(e -> effectReference(e).getWazFileNo() > 0).toList();
        if (matches.size() != 1) throw invalid("実弾発射供体が一意ではない");
        CEventEffect launch = matches.get(0);

        var count = launch.getCeventEffectUnitList().stream()
                .filter(u -> Integer.valueOf(4).equals(u.getUnitSlotNum())).toList();
        if (count.size() != 1 || !Integer.valueOf(1).equals(count.get(0).getBuffer())
                || !(count.get(0).getData() instanceof CEventValRandom))
            throw invalid("実弾発射数が不明");
        return launch;
    }

    private static void setFrames(SkillInfoObject value, int start, int end) {
        value.setStartFrame(start); value.setEndFrame(end);
    }

    private static <T> T copy(T value, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(value), type);
        } catch (IOException error) {
            throw new IllegalStateException("Yuri追加武装の独立DTO複製に失敗", error);
        }
    }

    private static IllegalStateException invalid(String text) {
        return new IllegalStateException("Yuri追加武装の供体を拒否: " + text);
    }

}
