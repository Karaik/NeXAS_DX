package com.giga.nexas.transfer.bhe2bsdx.meka.yuri;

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

/** Yuri専用の六武装。既存の重做を基線に、追加分だけを独立したバッチとして公開する。 */
final class YuriAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private YuriAdditionalVariants() { }

    static void append(Mek mek, Waz waz) {
        Mek stagedMek = copy(mek, Mek.class);
        Waz stagedWaz = copy(waz, Waz.class);
        appendStaged(stagedMek, stagedWaz);
        publishNewRows(mek, waz, stagedMek, stagedWaz);
    }

    private static void publishNewRows(Mek mek, Waz waz, Mek stagedMek, Waz stagedWaz) {
        int oldWeapons = mek.getMekWeaponInfoMap().size();
        int oldSkills = waz.getSkillList().size();
        int appended = stagedMek.getMekWeaponInfoMap().size() - oldWeapons;
        if (appended < 0 || stagedWaz.getSkillList().size() - oldSkills != appended)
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

    private static void appendStaged(Mek mek, Waz waz) {
        var dagger = skill(waz, "ダガー", "0007", 1);
        var assassin = skill(waz, "アサシンダガー", "STRAIGHT04", 4);
        var sidestep = skill(waz, "サイドステップキック", "SIDESTEPKICK04", 2);
        var pulse = skill(waz, "パルスライフル", "RIFLE4", 3);
        var sniper = skill(waz, "スナイパーライフル", "RIFLE04", 4);
        var mine = skill(waz, "マインスイーパ：避", "MINE_S05", 2);

        CEventVal ordinaryGate = at(pulse, 2, 47, CEventVal.class, 3, 3);

        CEventChange normalEnd = at(dagger, 1, 71, CEventChange.class, 43, 43);

        appendOne(mek, waz, dagger, "PUNCH", "ダガー・刻み", "DX_DAGGER_LINK", 3,
                "踏み込みを抑えて短いダガーを放ち、早めに次の武装へ移る。近くの相手を刻み、地上で攻めを組み立てる。", value -> {
                    replaceSix(at(value, 1, 18, CEventValRandom.class, 11, 12), List.of(0, 28, 0, 0, 4, 0));

                    requireRealLaunch(value, 1);

                    CEventVal unlock = at(value, 1, 47, CEventVal.class, 20, 20);

                    setFrames(unlock, 14, 14);
                    replaceGravity(value, 1, 0);

                });

        appendOne(mek, waz, assassin, "0004", "アサシンダガー・速刺", "DX_ASSASSIN_QUICK", 7,
                "刺し込む直前の動きを速めたアサシンダガー。強い一撃を素早く差し込み、近距離で次のダガーへつなぐ。", value -> {

                    CEventHit hit = singleEvent(value, 3, 41, CEventHit.class);
                    attack(hit, 44, 50, 180).run();

                    CEventEffect decoration = at(value, 3, 48, CEventEffect.class, 0, 52);

                    // この一つのEffectは全子項が親と同じ相対0..52窓を使う。Hit内部には降りない。
                    for (var inner : decoration.getCeventEffectUnitList())
                        setFrames(inner.getData(), inner.getData().getStartFrame() * 2 / 3,
                                inner.getData().getEndFrame() * 2 / 3);
                    compressTopLevel(value, 3, 2, 3);
                    addConstant(value, 3, 21, 2, 0, 50);
                });

        appendOne(mek, waz, sidestep, "NAGE", "サイドステップ・地走", "DX_SIDESTEP_GROUND", 5,
                "跳び上がらず、地面を横へ滑って蹴る。相手の近くに残りやすく、ダガーへのつなぎに向く。高く浮いた相手には届きにくい。", value -> {

                    SkillUnit tracking = unit(value, 1, 20);
                    if (!tracking.getSkillInfoUnknownList().isEmpty()) throw invalid("追尾跳躍slotに未審査のFFが存在する");
                    value.getPhasesInfo().get(0).getSkillUnitCollection().remove(tracking);
                    replaceSix(at(value, 1, 19, CEventValRandom.class, 29, 46), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 19, 3, 0, 0);
                    replaceSix(at(value, 2, 19, CEventValRandom.class, 0, 9), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 21, 2, 0, 50);
                    replaceGravity(value, 2, 0);
                    replaceSix(at(value, 1, 18, CEventValRandom.class, 14, 28), List.of(0, 40, 0, 0, 4, 0));
                    attack(at(value, 1, 41, CEventHit.class, 18, 42), 18, 42, 130).run();
                    CEventVal sd = at(value, 1, 47, CEventVal.class, 0, 53);

                    if (!unit(value, 1, 47).getSkillInfoUnknownList().isEmpty())
                        throw invalid("地走の取消slotに未審査のFFが存在する");
                    sd.setEndFrame(42);
                    addGate(value, 1, 43, ordinaryGate);
                });

        appendOne(mek, waz, pulse, "0001", "パルス・三点射", "DX_PULSE_THREE", 4,
                "最大三発の短い連射で相手を牽制する。撃ち続けずに接近へ切り替えやすく、残量やボタンを離すタイミングによっては早く終わる。", value -> {
                    CEventVal budget = at(value, 1, 35, CEventVal.class, 0, 0);

                    requireRealLaunch(value, 2);

                    CEventVal heat = at(value, 2, 40, CEventVal.class, 0, 0);
                    heat.setInt4(0);
                    budget.setInt4(3);
                });

        appendOne(mek, waz, sniper, "0002", "狙撃・一射離脱", "DX_SNIPER_SINGLE", 10,
                "短く照準を合わせて一発放ち、発射後すぐ別の武装へつなげられる狙撃。照準中にボタンを離すと構えを解く。", value -> {

                    requireRealLaunch(value, 2); // native aiming child remains at its original entry

                    requireRealLaunch(value, 3);
                    CEventVal heat = at(value, 3, 40, CEventVal.class, 3, 3);
                    heat.setInt4(0);

                    CEventEffect lateDecoration = at(value, 3, 48, CEventEffect.class, 40, 40);
                    if (!Integer.valueOf(0).equals(effectReference(lateDecoration).getWazFileNo()))
                        throw invalid("狙撃P3後半Effectが装飾ではない");

                    shortenSniperAim(value);
                    compressTopLevel(value, 1, 3, 5);
                    replaceSix(at(value, 3, 18, CEventValRandom.class, 3, 7), List.of(0, 0, 0, 0, 0, 0));
                    unit(value, 3, 48).getSkillInfoObjectList().remove(lateDecoration);
                    CEventChange end = copy(normalEnd, CEventChange.class);
                    setFrames(end, 24, 24);
                    unit(value, 3, 71).setSkillInfoObjectList(new ArrayList<>(List.of(end)));
                });

        appendOne(mek, waz, mine, "0009", "マイン・置き逃げ", "DX_MINE_RETREAT", 5,
                "地面に一枚のマインを残し、低い姿勢で間合いを外す。追ってくる相手を牽制し、離れた位置から射撃を組み立てる。", value -> {
                    replaceSix(at(value, 1, 19, CEventValRandom.class, 10, 25), List.of(0, 0, 0, 0, 0, 0));
                    addConstant(value, 1, 19, 3, 0, 0);
                    replaceGravity(value, 1, 10);
                    addConstant(value, 1, 21, 2, 0, 50);
                    requireRealLaunch(value, 1);

                    replaceSix(at(value, 1, 18, CEventValRandom.class, 10, 25), List.of(0, 28, 0, 0, 0, 0));
                    addConstant(value, 1, 18, 3, 26, 0);

                });
    }

    private static void appendOne(Mek mek, Waz waz, Waz.Skill source, String sequence,
                                  String name, String english, int heat, String description,
                                  Consumer<Waz.Skill> edit) {

        var sourceWeapon = weapon(mek, waz, source, source.getSkillNameJapanese(), sequence);
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source, name, english, heat, description, edit);
    }

    private static void shortenSniperAim(Waz.Skill value) {
        var routes = unit(value, 2, 71).getSkillInfoObjectList();
        var limits = routes.stream().filter(CEventChange.class::isInstance).map(CEventChange.class::cast)
                .filter(c -> c.getStartFrame() > 0 && c.getStartFrame().equals(c.getEndFrame())).toList();
        if (limits.size() != 1) throw invalid("狙撃の照準期限が一意ではない");
        CEventChange limit = limits.get(0);
        int limitIndex = routes.indexOf(limit);
        CEventChange fire = copy(singleEvent(value, 1, 71, CEventChange.class), CEventChange.class);
        // Keep the native reticle and release-to-holster branch; bound only this variant's wait.
        compressTopLevel(value, 2, 12, limit.getStartFrame());
        setFrames(fire, 12, 12);
        routes.set(limitIndex, fire);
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

    private static void requireRealLaunch(Waz.Skill skill, int phase) {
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
    }

    private static void compressTopLevel(Waz.Skill value, int phase, int numerator, int denominator) {
        for (var unit : value.getPhasesInfo().get(phase - 1).getSkillUnitCollection())
            for (var event : unit.getSkillInfoObjectList())
                setFrames(event, event.getStartFrame() * numerator / denominator, event.getEndFrame() * numerator / denominator);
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
