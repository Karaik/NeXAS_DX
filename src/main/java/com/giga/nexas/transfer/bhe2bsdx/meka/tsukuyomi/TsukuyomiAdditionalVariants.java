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
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.*;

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

        CEventValRandom gravityTemplate = at(swift, 1, 21, CEventValRandom.class, 0, 0);

        append(mek, waz, "袈裟", "PUNCH", "PUNCH", 1, "袈裟・一閃", "DX_KESA_ISSEN", 2,
                "正面へ踏み込み、袈裟に斬る。振り抜いたところで次の武装を出せる。追撃せずにいると納刀する。", copy -> {
                    var stride = singleEvent(copy, 1, 18, CEventValRandom.class);
                    replace(stride, List.of(0, 40, 0, 0, 8, 0));
                    stride.setStartFrame(4);
                    var hit = singleEvent(copy, 1, 41, CEventHit.class);
                    directHit(hit, 55, hit.getStartFrame(), hit.getEndFrame());
                    cancel(copy, 1, hit.getEndFrame() + 1, gate);
                    retimePhase(copy, 0, f -> f <= 10 ? f / 2 : 5 + Math.min(f - 10, 3) * 2 + Math.max(f - 13, 0) / 4);
                }, sheathWeapon);

        append(mek, waz, "打突", "0001", "NAGE", 1, "打突・留め", "DX_DATOTSU_HOLD", 2,
                "短く踏み込んで正面を突き、相手の手前で止まる。突き終わりに次の斬撃を重ねられる。", copy -> {
                    // The original plays eight running poses before it even raises the blade.
                    var running = at(copy, 1, 0, CEventSprite.class, 9, 10);
                    events(copy, 1, 0).removeIf(e -> e instanceof CEventSprite s && s != running
                            && Objects.equals(s.getActionGroupNumber(), running.getActionGroupNumber()));
                    running.setEndFrame(27);
                    replace(at(copy, 1, 18, CEventValRandom.class, 9, 31), List.of(0, 30, 0, 0, 10, 0));
                    replace(at(copy, 1, 18, CEventValRandom.class, 40, 48), List.of(0, 10, 0, 0, 2, 0));
                    replace(at(copy, 1, 19, CEventValRandom.class, 9, 31), List.of(0, 0, 0, 0, 0, 0));
                    replace(at(copy, 1, 19, CEventValRandom.class, 42, 42), List.of(1, 0, 0, 0, 0, 0));
                    gravity(at(copy, 1, 21, CEventValRandom.class, 0, 0));
                    directHit(at(copy, 1, 41, CEventHit.class, 43, 50), 70, 43, 50);
                    cancel(copy, 1, 49, gate);
                    retimePhase(copy, 0, f -> f <= 43 ? f / 6 : 7 + Math.min(f - 43, 8) + Math.max(f - 51, 0) / 4);
                }, sheathWeapon);

        append(mek, waz, "一威", "0005", "SWORD_KAITEN", 2, "一威・止刃", "DX_ICHII_BRAKE", 3,
                "踏み込んで横一文字に斬り、刃を止める。正面の敵を捉えた位置から、そのまま次の攻撃へ移れる。", copy -> {
                    // Enter the slash itself. The donor's first phase only looks for an enemy in range.
                    copy.getSkillSuffixList().remove(0);
                    CEventTerm facing = singleEvent(copy, 2, 15, CEventTerm.class);
                    facing.setStartFrame(0);
                    facing.setEndFrame(5);
                    replace(at(copy, 2, 18, CEventValRandom.class, 0, 5), List.of(0, 16, 0, 0, 6, 0));
                    replace(at(copy, 2, 18, CEventValRandom.class, 8, 10), List.of(0, 16, 0, 0, 4, 0));
                    replace(at(copy, 2, 18, CEventValRandom.class, 11, 24), List.of(1, 0, 0, 0, 0, 0));
                    gravity(at(copy, 2, 21, CEventValRandom.class, 20, 20));
                    add(copy, 2, 21, constant(gravityTemplate, 2, 11, 50));
                    directHit(at(copy, 2, 41, CEventHit.class, 7, 10), 105, 7, 15);
                    CEventVal release = singleEvent(copy, 2, 47, CEventVal.class);
                    release.setInt2(1);
                    release.setInt4(1);
                    retimePhase(copy, 1, f -> f <= 15 ? f * 3 / 4 : 11 + (f - 15) / 5);
                }, sheathWeapon);

        append(mek, waz, "逆風", "0003", "SWORD_TATE", 3, "逆風・返し", "DX_GYAKUFU_RETURN", 2,
                "踏み込みながら正面を斬り上げ、命中すると低い返し斬りを重ねる。どちらの斬撃からも次の武装へつなげられる。", copy -> {
                    CEventValRandom approach = at(copy, 1, 18, CEventValRandom.class, 17, 23);
                    replace(approach, List.of(0, 28, 0, 0, 12, 0));
                    approach.setStartFrame(8);
                    directHit(at(copy, 1, 41, CEventHit.class, 24, 27), 90, 24, 31);
                    cancel(copy, 1, 28, gate);
                    gravity(at(copy, 1, 21, CEventValRandom.class, 0, 0));
                    replace(at(copy, 2, 19, CEventValRandom.class, 14, 16), List.of(0, 12, 0, 0, 4, 0));
                    directHit(at(copy, 2, 41, CEventHit.class, 10, 11), 80, 10, 16);
                    var cancelSlot = copy.getPhasesInfo().get(1).getSkillUnitCollection().stream()
                            .filter(u -> u.getUnitQuantity() == 47).findFirst().orElseThrow();
                    cancelSlot.getSkillInfoUnknownList().clear();
                    singleEvent(copy, 2, 47, CEventVal.class).setEndFrame(11);
                    cancel(copy, 2, 12, gate);
                    cancel(copy, 3, 0, gate);
                    retimePhase(copy, 0, f -> f <= 24 ? f / 4 : 6 + (f - 24) / 2);
                    retimePhase(copy, 1, 1, 2);
                    retimePhase(copy, 2, 1, 4);
                    // The return slash can descend while sheathing. Waiting for landing holds the weapon on a tap.
                    var landing = copy.getPhasesInfo().get(1).getSkillUnitCollection().stream()
                            .filter(u -> u.getUnitQuantity() == 71).findFirst().orElseThrow();
                    var recovery = copy(singleEvent(sheath, 1, 71, CEventChange.class), CEventChange.class);
                    recovery.setStartFrame(11);
                    recovery.setEndFrame(11);
                    landing.getSkillInfoUnknownList().clear();
                    landing.setSkillInfoObjectList(new ArrayList<>(List.of(recovery)));
                }, sheathWeapon);

        append(mek, waz, "銃撃", "G_LAUNCHER04", "0008", 3, "銃撃・離脱", "DX_GUNSHOT_RETREAT", 2,
                "正面へすばやく撃ち、発射後に一歩退く。弾が飛ぶ間に刀や次の射撃を出せる。", copy -> {
                    gravity(at(copy, 3, 21, CEventValRandom.class, 18, 18));
                    CEventValRandom retreat = constant(gravityTemplate, 3, 18, 0);
                    retreat.setEndFrame(25);
                    retreat.setInt2(-8);
                    add(copy, 3, 18, retreat);
                    retimePhase(copy, 1, 1, 4);
                    retimePhase(copy, 2, 1, 4);
                });

        append(mek, waz, "切返", "0004", "KIRIKAESHI", 1, "切返・二連", "DX_KIRIKAESHI_DOUBLE", 3,
                "短く踏み込み、正面を素早く二度薙ぐ。二撃目に合わせて次の武装へ切り替えられる。", copy -> {
                    CEventHit hit = singleEvent(copy, 1, 41, CEventHit.class);
                    directHit(hit, 100, 54, 65);
                    hit.setHitCount(2);
                    hit.setHitInterval(3);
                    CEventValRandom step = at(copy, 1, 18, CEventValRandom.class, 54, 59);
                    replace(step, List.of(0, 24, 0, 0, 8, 0));
                    step.setStartFrame(24);
                    replace(at(copy, 1, 18, CEventValRandom.class, 60, 63), List.of(0, 12, 0, 0, 4, 0));
                    cancel(copy, 1, 62, gate);
                    retimePhase(copy, 0, f -> f <= 54 ? f / 9 : 6 + Math.min(f - 54, 12) + Math.max(f - 66, 0) / 5);
                }, sheathWeapon);

        // Add the private recovery after copying the original phase layout, before publishing any rows.
        for (int i = targetMek.getMekWeaponInfoMap().size(); i < mek.getMekWeaponInfoMap().size(); i++) {
            var action = waz.getSkillList().get(mek.getMekWeaponInfoMap().get(i).getWazSequence());
            if (!"DX_GUNSHOT_RETREAT".equals(action.getSkillNameEnglish())) shortSheath(action, sheath, gate);
        }
        publishAppended(targetMek, targetWaz, mek, waz);
    }

    private static void shortSheath(Waz.Skill skill, Waz.Skill sheath, CEventVal gate) {
        int entry = skill.getSkillSuffixList().size();
        for (var phase : skill.getPhasesInfo()) {
            int afterStrike = phase.getSkillUnitCollection().stream()
                    .filter(u -> u.getUnitQuantity() == 41).flatMap(u -> u.getSkillInfoObjectList().stream())
                    .mapToInt(SkillInfoObject::getEndFrame).max().orElse(2) + 2;
            for (var unit : phase.getSkillUnitCollection()) {
                if (unit.getUnitQuantity() != 71) continue;
                for (var event : unit.getSkillInfoObjectList()) {
                    CEventChange change = (CEventChange) event;
                    var route = change.getBsdxInfoCollectionList2().get(0);
                    if (!List.of(1).equals(route.getTypeList())) continue;
                    route.setTypeList(new ArrayList<>(List.of(0, 1)));
                    route.setParamList(new ArrayList<>(List.of(entry)));
                    change.setStartFrame(afterStrike);
                    change.setEndFrame(afterStrike);
                }
            }
        }
        // NEXT from the short local sheath exhausts this weapon's own entry list.
        int last = skill.getPhasesInfo().size();
        var suffix = new Waz.Skill.SkillSuffix();
        suffix.setInt1(last);
        suffix.setInt2(0);
        skill.getSkillSuffixList().add(suffix);
        skill.getPhasesInfo().add(copy(sheath.getPhasesInfo().get(0), Waz.Skill.SkillPhase.class));
        skill.setPhaseQuantity(last + 1);
        cancel(skill, last + 1, 0, gate);
        retimePhase(skill, last, 1, 6);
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
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source, name, english, heat, description, value -> {
            edit.accept(value);
            clearActionHeat(value);
        }, materials);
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
