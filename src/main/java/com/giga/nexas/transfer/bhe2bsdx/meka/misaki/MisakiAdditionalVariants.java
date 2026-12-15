package com.giga.nexas.transfer.bhe2bsdx.meka.misaki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.retimePhase;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 六つの装備と専用の手刀を、原武装の後にまとめて登録する。 */
final class MisakiAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private MisakiAdditionalVariants() { }

    static void append(Mek mek, Waz waz, FollowupMekaContext context) {
        Mek stagedMek = copy(mek, Mek.class);
        Waz stagedWaz = copy(waz, Waz.class);
        int firstWeapon = mek.getMekWeaponInfoMap().size();
        int firstSkill = waz.getSkillList().size();
        var previous = stagedWaz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> "DX_PINCER_HANDS".equals(s.getSkillNameEnglish())).findFirst();
        if (previous.isPresent()) {
            firstSkill = stagedWaz.getSkillList().indexOf(previous.get());
            firstWeapon -= 6;
            int suffix = stagedWaz.getSkillList().size() - firstSkill;
            if (firstWeapon < 0 || (suffix < 6 || suffix > 8)
                    || (suffix >= 7 && !"DX_MISAKI_QUICK_CHOP".equals(stagedWaz.getSkillList().get(firstSkill + 6).getSkillNameEnglish()))) {
                throw invalid("既存の転移手六武装が末尾に揃っていない");
            }
            for (int i = 0; i < 6; i++) {
                if (!Objects.equals(stagedMek.getMekWeaponInfoMap().get(firstWeapon + i).getWazSequence(), firstSkill + i)) {
                    throw invalid("既存武装の装備行と技能が対応しない");
                }
            }
            stagedWaz.getSkillList().subList(firstSkill, stagedWaz.getSkillList().size()).clear();
            for (int i = 0; i < 6; i++) stagedMek.getMekWeaponInfoMap().remove(firstWeapon + i);
            var block = stagedMek.getMekMaterialBlock();
            block.getTrailingEntries().subList(firstWeapon, firstWeapon + 6).clear();
            block.getEntries().subList(block.getRegularEntries().size() + firstWeapon, block.getEntries().size()).clear();
        }
        appendStaged(stagedMek, stagedWaz, context);
        var weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        for (int i = firstWeapon; i < firstWeapon + 6; i++) weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        var skills = new ArrayList<>(waz.getSkillList().subList(0, firstSkill));
        skills.addAll(stagedWaz.getSkillList().subList(firstSkill, stagedWaz.getSkillList().size()));
        var material = mek.getMekMaterialBlock();
        var trailing = new ArrayList<>(material.getTrailingEntries().subList(0, firstWeapon));
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries().subList(firstWeapon, firstWeapon + 6));
        var entries = new ArrayList<>(material.getRegularEntries());
        entries.addAll(trailing);
        mek.setMekWeaponInfoMap(weapons);
        waz.setSkillList(skills);
        material.setTrailingEntries(trailing);
        material.setEntries(entries);
    }

    private static void appendStaged(Mek mek, Waz waz, FollowupMekaContext context) {
        var front = donor(waz, "転移手：前方ビターン", "WARP_P1_11", 3);
        var rear = donor(waz, "転移手：後方ビターン", "WARP_P1_09", 3);
        var ore = donor(waz, "鉱石発射", "WARP_P1_08", 3);
        var hands = donor(waz, "転移手：掴み", "WARP_P1_06", 4);
        var spear = donor(waz, "本気：血水晶のヤリ", "BEAM04", 3);
        var sword = donor(waz, "本気：血水晶のツルギ", "S_HAMMER06", 4);
        var floor = donor(waz, "転移手：床召還", "G_BIT07", 1);

        var hand = common(context, "◆みさき：転移チョップ", "0279");
        var chop = copy(hand.body, Waz.Skill.class);
        chop.setSkillNameJapanese("◆みさき：速手刀");
        chop.setSkillNameEnglish("DX_MISAKI_QUICK_CHOP");
        retimePhase(chop, 0, 1, 3);
        retimePhase(chop, 1, 1, 7);
        var slash = singleEvent(chop, 2, 41, CEventHit.class);
        slash.setInt13(0);
        slash.setInt16(0);
        slash.setSelfStunFrame(1);
        int group = mek.getMekBasicInfo().getWazFileSequence();
        int chopIndex = waz.getSkillList().size() + 6;
        var frontWeapon = weapon(mek, waz, front, "転移手：前方ビターン", "0037");
        var rearWeapon = weapon(mek, waz, rear, "転移手：後方ビターン", "0033");

        CharacterWeaponVariants.append(mek, waz, frontWeapon, front, "転移手・挟撃", "DX_PINCER_HANDS", 2,
                "正面の敵の足元に転移手を落とし、続いて反対側からも打つ。二撃目を放った直後に動ける。", value -> {
            retimePhase(value, 0, 1, 6);
            routeTo(value, 0, 2, 1);
            retimePhase(value, 1, 1, 3);
            var forward = effects(value, 1);
            aimChop(forward.get(0), group, chopIndex, 0);
            aimChop(forward.get(1), group, chopIndex, 38);
            var additional = unit(value, 1, 48, false).getSkillInfoObjectList();
            var back = effects(rear, 1);
            for (int i = 0; i < back.size(); i++) {
                var emitter = copy(back.get(i), CEventEffect.class);
                framesTo(emitter, 4, 4);
                if (i < 2) aimChop(emitter, group, chopIndex, i == 0 ? 0 : 38);
                additional.add(emitter);
            }
            gate(value, 1, 5);
            retimePhase(value, 2, 1, 5);
            gate(value, 2, 0);
        }, rearWeapon);

        var oreBullet = common(context, "◆みさき：塊：本体", "0303");
        appendOne(mek, waz, ore, "鉱石発射", "0017", "鉱石・二拍射", "DX_ORE_DOUBLE_TAP",
                "正面に鉱石を二発続けて放つ。二発目が出たら、転移手や血晶槍を重ねられる。", value -> {
            retimePhase(value, 0, 1, 4);
            retimePhase(value, 1, 1, 4);
            var first = onlyEffect(value, 1);
            requireLaunch(first, oreBullet);
            var second = copy(first, CEventEffect.class);
            framesTo(second, 4, 4);
            unit(value, 1, 48, false).getSkillInfoObjectList().add(second);
            unlock(value, 1, 5);
            retimePhase(value, 2, 1, 4);
            unlock(value, 2, 0);
        });

        appendOne(mek, waz, hands, "転移手：掴み", "0025", "転移手・連打", "DX_HAND_TWO_REACH",
                "相手の正面に転移手を二度続けて叩き込む。最初の一撃から攻撃が続き、二撃目を放ったら動ける。", value -> {
            for (int p = 0; p < 4; p++) {
                retimePhase(value, p, 1, 8);
                value.getPhasesInfo().get(p).getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 35);
            }
            routeTo(value, 0, 2, 1);
            for (int p : List.of(1, 2)) {
                var strike = copy(effects(front, 1).get(0), CEventEffect.class);
                aimChop(strike, group, chopIndex, 0);
                unit(value, p, 48, false).getSkillInfoObjectList().set(0, strike);
                routeTo(value, p, 4, p + 1);
            }
            gate(value, 2, 1);
            gate(value, 3, 0);
        }, frontWeapon);

        var spearBullet = common(context, "◆みさき：鉱石ヤリ", "0042");
        var piercing = copy(spearBullet.body, Waz.Skill.class);
        piercing.setSkillNameJapanese("◆みさき：血晶槍・足止め");
        piercing.setSkillNameEnglish("DX_MISAKI_STAGGER_SPEAR");
        var oldHit = singleEvent(piercing, 6, 41, CEventHit.class);
        // Keep the spear's timed collision and use the same complete native strike as the front hand.
        var spearHit = copy(slash, CEventHit.class);
        attack(spearHit, oldHit.getStartFrame(), oldHit.getEndFrame(), 24).run();
        spearHit.setMinDamage(oldHit.getMinDamage());
        spearHit.setHitCount(oldHit.getHitCount());
        spearHit.setHitInterval(oldHit.getHitInterval());
        // The engine selects 17 or 19 for a grounded victim according to the projectile's own height.
        for (var hitSlot : spearHit.getCeventHitUnitList()) {
            if (hitSlot.getUnitSlotNum() == 17 || hitSlot.getUnitSlotNum() == 19) {
                var stagger = (CEventNokezori)hitSlot.getData();
                stagger.setInt3(26);
                stagger.setInt8(2);
            }
        }
        unit(piercing, 5, 41, false).setSkillInfoObjectList(new ArrayList<>(List.of(spearHit)));
        appendOne(mek, waz, spear, "本気：血水晶のヤリ", "0024", "血晶槍・短束", "DX_CRYSTAL_SHORT_SPEAR",
                "血晶槍を正面へ短く連射する。狙いを中央に集め、射撃を終えたらすぐ次の武装へつなぐ。", value -> {
            retimePhase(value, 0, 1, 5);
            setVal(singleEvent(value, 1, 28, CEventVal.class), 100);
            retimePhase(value, 1, 1, 6);
            var volley = onlyEffect(value, 1);
            requireLaunch(volley, spearBullet);
            reference(volley).setWazFileNo(group);
            reference(volley).setWazSequenceNo(chopIndex + 1);
            setSix((CEventValRandom)effectData(volley, 29), List.of(0, 0, 0, 0, -2, 4));
            setSix((CEventValRandom)effectData(volley, 10), List.of(0, 8, 0, 0, 8, 0));
            unlock(value, 1, volley.getEndFrame());
            retimePhase(value, 2, 1, 6);
            setVal(singleEvent(value, 3, 28, CEventVal.class), 100);
            gate(value, 2, 0);
        });

        var swordBullet = common(context, "◆みさき：ツルギ", "0319");
        appendOne(mek, waz, sword, "本気：血水晶のツルギ", "0022", "血晶剣・帰着", "DX_CRYSTAL_SWORD_RETURN",
                "短く踏み込み、正面を血晶剣で斬る。地上からすぐに振り抜き、刃を戻しながら次の攻撃へ移れる。", value -> {
            for (int p = 0; p < 3; p++) {
                value.getPhasesInfo().get(p).getSkillUnitCollection().removeIf(u ->
                        List.of(7, 19, 20, 21, 33, 36, 47, 48, 49, 54).contains(u.getUnitQuantity()));
                routeTo(value, p, p == 0 ? 1 : 0, 3);
            }
            retimePhase(value, 3, 1, 5);
            for (int slot : List.of(27, 28)) {
                for (var event : unit(value, 3, slot, false).getSkillInfoObjectList()) setVal((CEventVal)event, 100);
            }
            var strike = effects(value, 3).get(0);
            requireLaunch(strike, swordBullet);
            setSix((CEventValRandom)effectData(strike, 10), List.of(0, 72, 0, 0, 72, 0));
            setSix((CEventValRandom)effectData(strike, 11), List.of(0, 12, 0, 0, 12, 0));
            unlock(value, 3, strike.getStartFrame() + 1);
        });

        var floorBullet = common(context, "◆みさき：床召還", "0304");
        appendOne(mek, waz, floor, "転移手：床召還", "0034", "床召還・重ね置き", "DX_FLOOR_DOUBLE_MARK",
                "正面の敵の足元に二度続けて転移手を出す。二つ目を置いた直後から、手が動く間に追撃できる。", value -> {
            retimePhase(value, 0, 1, 5);
            var first = onlyEffect(value, 0);
            requireLaunch(first, floorBullet);
            var second = copy(first, CEventEffect.class);
            framesTo(second, first.getStartFrame() + 4, first.getStartFrame() + 4);
            unit(value, 0, 48, false).getSkillInfoObjectList().add(second);
            unlock(value, 0, second.getStartFrame() + 1);
        });
        waz.getSkillList().add(chop);
        waz.getSkillList().add(piercing);
    }

    private static void aimChop(CEventEffect emitter, int group, int index, int distance) {
        var reference = reference(emitter);
        reference.setWazFileNo(group);
        reference.setWazSequenceNo(index);
        setSix((CEventValRandom)effectData(emitter, 10), List.of(0, distance, 0, 0, distance, 0));
    }

    private static void routeTo(Waz.Skill skill, int p, int frame, int destination) {
        var change = changes(skill, p).get(0);
        always(change);
        phase(change, destination);
        framesTo(change, frame, frame);
        unit(skill, p, 71, false).setSkillInfoObjectList(new ArrayList<>(List.of(change)));
    }

    private static void unlock(Waz.Skill value, int p, int frame) {
        var gate = singleEvent(value, p + 1, 47, CEventVal.class);
        setVal(gate, 1);
        framesTo(gate, frame, frame);
        unit(value, p, 47, false).getSkillInfoUnknownList().clear();
    }

    private static void appendOne(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                                  String name, String english, String description, Consumer<Waz.Skill> edit,
                                  Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                name, english, 2, description, edit, materials);
    }

    private static Waz.Skill donor(Waz waz, String jp, String en, int phases) {
        return skill(waz, jp, en, phases);
    }
    private static Reference common(FollowupMekaContext context, String jp, String en) {
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup), count = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup), group = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        String file = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        if (base == null || count == null || group == null || file == null || base < 0 || count <= 0 || group < 0 || context.getBaseline() == null) throw invalid("公共追加計画が不完全");
        var files = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> file.equalsIgnoreCase(e.getKey())).toList();
        if (files.size() != 1 || files.get(0).getValue().getSkillList().size() < (long) base + count) throw invalid("公共宿主が不完全");
        List<Integer> matches = new ArrayList<>();
        for (int i = base; i < base + count; i++) { var s = files.get(0).getValue().getSkillList().get(i); if (s != null && jp.equals(s.getSkillNameJapanese()) && en.equals(s.getSkillNameEnglish())) matches.add(i); }
        if (matches.size() != 1) throw invalid("公共弾の双名が一意ではない: " + jp);
        return new Reference(group, matches.get(0), files.get(0).getValue().getSkillList().get(matches.get(0)));
    }
    private static SkillUnit unit(Waz.Skill s, int p, int slot, boolean create) {
        var list = s.getPhasesInfo().get(p).getSkillUnitCollection(); var matches = list.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (matches.size() > 1 || (matches.isEmpty() && !create)) throw invalid("P" + p + " slot" + slot + " が一意ではない");
        if (!matches.isEmpty()) return matches.get(0); var result = new SkillUnit(slot, "追加武装専用"); list.add(result); list.sort(Comparator.comparing(SkillUnit::getUnitQuantity)); return result;
    }
    private static List<CEventEffect> effects(Waz.Skill s, int p) { return unit(s, p, 48, false).getSkillInfoObjectList().stream().map(e -> { if (!(e instanceof CEventEffect effect)) throw invalid("Effect型が変更された"); return effect; }).toList(); }
    private static List<CEventChange> changes(Waz.Skill s, int p) { return unit(s, p, 71, false).getSkillInfoObjectList().stream().map(e -> { if (!(e instanceof CEventChange c)) throw invalid("Change型が変更された"); return c; }).toList(); }
    private static CEventEffect onlyEffect(Waz.Skill s, int p) { var list = effects(s, p); if (list.size() != 1) throw invalid("発射窓が変更された"); return list.get(0); }
    private static SkillInfoObject effectData(CEventEffect e, int slot) { var values = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum()) && Integer.valueOf(1).equals(u.getBuffer())).toList(); if (values.size() != 1 || values.get(0).getData() == null) throw invalid("Effect子槽が変更された"); return values.get(0).getData(); }
    private static CEventWazaSelect reference(CEventEffect e) { if (!(effectData(e, 3) instanceof CEventWazaSelect r)) throw invalid("発射参照型が変更された"); return r; }
    private static void requireLaunch(CEventEffect e, Reference expected) { var r = reference(e); if (!Integer.valueOf(expected.group).equals(r.getWazFileNo()) || !Integer.valueOf(expected.skill).equals(r.getWazSequenceNo())) throw invalid("公共弾参照が変更された"); if (!(effectData(e, 4) instanceof CEventValRandom)) throw invalid("発射数型が変更された"); }

    private static void always(CEventChange c) { c.setFlag(1); c.setInt1(0); BsdxInfoCollection condition = collection(0, List.of(0), List.of()); c.setBsdxInfoCollectionList1(new ArrayList<>(List.of(condition))); }
    private static void phase(CEventChange c, int p) { c.setBsdxInfoCollectionList2(new ArrayList<>(List.of(collection(16, List.of(0, 1), List.of(p))))); }
    private static BsdxInfoCollection collection(int root, List<Integer> types, List<Integer> params) { var c = new BsdxInfoCollection(); c.setInt1(root); c.setInt2(0); c.setTypeList(new ArrayList<>(types)); c.setParamList(new ArrayList<>(params)); return c; }

    private static void setVal(CEventVal v, int number) { v.setInt1(0); v.setInt2(number); v.setInt3(0); v.setInt4(number); }

    private static void setSix(CEventValRandom v, List<Integer> values) { v.setInt1(values.get(0)); v.setInt2(values.get(1)); v.setInt3(values.get(2)); v.setInt4(values.get(3)); v.setInt5(values.get(4)); v.setInt6(values.get(5)); }
    private static void gate(Waz.Skill s, int p, int frame) { var v = new CEventVal(0); v.setSlotNum(47); framesTo(v, frame, frame); setVal(v, 1); add(s, p, 47, v); }
    private static void add(Waz.Skill s, int p, int slot, SkillInfoObject event) { var u = unit(s, p, slot, true); if (u.getSkillInfoObjectList().stream().anyMatch(e -> frames(e, event.getStartFrame(), event.getEndFrame()))) throw invalid("追加先の時刻が占有されている"); u.getSkillInfoObjectList().add(event); u.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame)); }
    private static void framesTo(SkillInfoObject e, int start, int end) { e.setStartFrame(start); e.setEndFrame(end); }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("Misaki DTOコピー失敗", e); } }
    private static IllegalStateException invalid(String message) { return new IllegalStateException("Misaki追加武装入力不符: " + message); }
    private record Reference(int group, int skill, Waz.Skill body) { }
}
