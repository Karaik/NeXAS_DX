package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.clearActionHeat;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.retimePhase;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 私有Riseと五武装を一つのNaoto専用バッチとして検査し、新規行だけ公開する。 */
final class NaotoAdditionalVariants {
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String FOLLOWUP_JP = "クロー・起動突き：追撃", FOLLOWUP_EN = "DX_CLAW_DEPLOY_RISE_FOLLOWUP";

    private static final String STRAIGHT_EN = "DX_NAOTO_QUICK_STRAIGHT";

    private NaotoAdditionalVariants() { }

    static void append(Mek mek, Waz waz, FollowupMekaContext context) {
        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class);
        int firstWeapon = mek.getMekWeaponInfoMap().size();
        int firstSkill = waz.getSkillList().size();
        var previous = stagedWaz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> "DX_HIT_CONFIRM_ONE_TWO".equals(s.getSkillNameEnglish())).findFirst();
        if (previous.isPresent()) {
            firstSkill = stagedWaz.getSkillList().indexOf(previous.get());
            firstWeapon -= 6;
            int suffix = stagedWaz.getSkillList().size() - firstSkill;
            if (firstWeapon < 0 || (suffix != 7 && suffix != 8 && suffix != 10)
                    || !FOLLOWUP_EN.equals(stagedWaz.getSkillList().get(firstSkill + 2).getSkillNameEnglish())
                    || (suffix >= 8 && !STRAIGHT_EN.equals(stagedWaz.getSkillList().get(firstSkill + 7).getSkillNameEnglish()))) {
                throw invalid("既存の追加武装が末尾に揃っていない");
            }
            for (int i = 0; i < 6; i++) {
                int target = firstSkill + i + (i >= 2 ? 1 : 0);
                if (!Objects.equals(stagedMek.getMekWeaponInfoMap().get(firstWeapon + i).getWazSequence(), target)) {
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
        Waz.Skill hook = donor(waz, "ステップインフック", "STRAIGHT05", 1);
        Waz.Skill deploy = donor(waz, "クロー：展開", "STRAIGHT10", 2);
        Waz.Skill rise = donor(waz, "クロー：ライズネイル", "STRAIGHT08", 1);
        Waz.Skill down = donor(waz, "クロー：ダウンネイル", "STRAIGHT09", 1);
        Waz.Skill machinegun = donor(waz, "マシンガン", "GATRING4", 3);
        Waz.Skill explosive = donor(waz, "炸裂弾", "0004", 3);
        var storage = donor(waz, "クロー：収納", "STRAIGHT11", 1);
        var straight = donor(waz, "ストレートパンチ", "STRAIGHT04", 1);
        int group = mek.getMekBasicInfo().getWazFileSequence();
        var riseWeapon = weapon(mek, waz, rise, "ライズネイル", "0008");
        var storageWeapon = weapon(mek, waz, storage, "クロー収納", "0016");
        var straightWeapon = weapon(mek, waz, straight, "ストレートパンチ", "0003");
        var rightPunch = copy(straight, Waz.Skill.class);
        // Use the same normal Straight as the current build, including when reapplying to a generated WAZ.
        NaotoStraightRework.prepare(rightPunch, copy(straightWeapon, Mek.MekWeaponInfo.class)).run();
        rightPunch.setSkillNameJapanese("ワンツー・右ストレート");
        rightPunch.setSkillNameEnglish(STRAIGHT_EN);
        retimePhase(rightPunch, 0, 1, 4);
        var straightHit = singleEvent(rightPunch, 1, 41, CEventHit.class);
        enableHitCancel(straightHit);
        openCancel(rightPunch, 0, straightHit.getStartFrame() + 1);
        int quickStraight = waz.getSkillList().size() + 7;
        NaotoCustomizer.appendJab(mek, waz, quickStraight, straightWeapon);

        appendOne(mek, waz, hook, "ステップインフック", "0002", "フック・リターン", "DX_HOOK_RETURN",
                "踏み込みながら素早くフックを放つ。小さく下がる間に次の武装へつなげられる。", value -> {
            unit(value, 0, 18, false).getSkillInfoObjectList().remove(1);
            var impactSound = unit(value, 0, 52, false).getSkillInfoObjectList().get(1);
            int swing = singleEvent(value, 1, 41, CEventHit.class).getStartFrame();
            framesTo(impactSound, swing, swing);
            shortenRush(value, 5, 6);
            var punch = singleEvent(value, 1, 41, CEventHit.class);
            enableHitCancel(punch);
            var drive = (CEventValRandom)unit(value, 0, 18, false).getSkillInfoObjectList().get(0);
            framesTo(drive, 0, punch.getStartFrame() - 1);
            setSix(drive, List.of(0, 24, 0, 0, 16, 0));
            restore(value, 0, punch.getStartFrame());
            addSpeed(value, 0, punch.getEndFrame() + 1, punch.getEndFrame() + 3, -8);
            addSpeed(value, 0, punch.getEndFrame() + 4, punch.getEndFrame() + 4, 0);
            openCancel(value, 0, punch.getEndFrame() + 1);
        });

        var helper = copy(rise, Waz.Skill.class);
        helper.setSkillNameJapanese(FOLLOWUP_JP);
        helper.setSkillNameEnglish(FOLLOWUP_EN);
        shortenRush(helper, 4, 5);
        var riseHits = unit(helper, 0, 41, false).getSkillInfoObjectList();
        for (var hit : riseHits) enableHitCancel((CEventHit)hit);
        int raised = riseHits.get(1).getEndFrame() + 1;
        finishClaw(helper, storage, raised);
        int helperIndex = waz.getSkillList().size();
        waz.getSkillList().add(helper);
        appendOne(mek, waz, deploy, "クロー展開", "0015", "クロー・起動突き", "DX_CLAW_DEPLOY_RISE",
                "クローを開くと同時に前へ突き上げる。二段目を出したら爪をたたみ、次の攻撃へ移れる。", value -> {
            for (int p = 0; p < value.getPhasesInfo().size(); p++) {
                retimePhase(value, p, 1, 12);
                var routes = changes(value, p);
                var fire = routes.get(routes.size() - 1);
                jump(fire, group, helperIndex);
                framesTo(fire, 2, 2);
                unit(value, p, 71, false).setSkillInfoObjectList(new ArrayList<>(List.of(fire)));
                var flash = effects(value, p).get(0);
                framesTo(flash, 1, 1);
                value.getPhasesInfo().get(p).getSkillUnitCollection().removeIf(u ->
                        u.getUnitQuantity() == 40 || u.getUnitQuantity() == 47);
            }
        }, riseWeapon, storageWeapon);

        appendOne(mek, waz, down, "ダウンネイル", "0014", "ダウンネイル・収納", "DX_DOWN_NAIL_RETRACT",
                "正面に踏み込んでクローを振り下ろす。爪をたたむ間にジャブや射撃へ切り替えられる。", value -> {
            retimePhase(value, 0, 1, 6);
            var hits = unit(value, 0, 41, false).getSkillInfoObjectList();
            for (var hit : hits) enableHitCancel((CEventHit)hit);
            var drive = (CEventValRandom)unit(value, 0, 18, false).getSkillInfoObjectList().get(0);
            framesTo(drive, 0, hits.get(0).getStartFrame() - 1);
            setSix(drive, List.of(0, 20, 0, 0, 14, 0));
            finishClaw(value, storage, hits.get(1).getEndFrame() + 1);
        }, storageWeapon);

        var strike = singleEvent(hook, 1, 41, CEventHit.class);
        var hotRound = privateRound(context, effects(machinegun, 1).get(0), strike, 18,
                "◆直翔：三点射弾", "DX_NAOTO_BURST_ROUND");
        var slug = privateRound(context, effects(explosive, 1).get(0), strike, 24,
                "◆直翔：交差炸裂弾", "DX_NAOTO_CROSS_SLUG");
        appendOne(mek, waz, machinegun, "マシンガン", "0005", "マシンガン・三点射", "DX_MACHINEGUN_THREE_BURST",
                "構えた銃から正面に三発を連射する。三発目の直後から別の武装で攻め続けられる。", value -> {
            retimePhase(value, 0, 1, 8);
            var ready = changes(value, 0).get(0);
            framesTo(ready, 3, 3);
            clearActionHeat(value);
            var routes = changes(value, 1);
            var exit = routes.stream().filter(c -> hasPhaseDestination(c, List.of(0, 0), List.of())).findFirst().orElseThrow();
            framesTo(exit, 8, 8);
            unit(value, 1, 71, false).setSkillInfoObjectList(new ArrayList<>(List.of(exit)));
            var originals = effects(value, 1);
            pointAt(originals.get(0), group, quickStraight + 1);
            List<SkillInfoObject> shots = new ArrayList<>();
            for (int frame : List.of(0, 3, 6)) for (var emitter : originals) {
                var shot = copy(emitter, CEventEffect.class);
                framesTo(shot, frame, frame);
                shots.add(shot);
            }
            unit(value, 1, 48, false).setSkillInfoObjectList(shots);
            var hold = (CEventSprite)unit(value, 1, 0, false).getSkillInfoObjectList().get(1);
            hold.setEndFrame(8);
            setVal(singleEvent(value, 1, 27, CEventVal.class), 100);
            openCancel(value, 1, 7);
            retimePhase(value, 2, 1, 6);
            openCancel(value, 2, 0);
        });

        appendOne(mek, waz, explosive, "炸裂弾", "0013", "炸裂弾・交差連射", "DX_EXPLOSIVE_STAGGER",
                "左右の発射口から正面へ炸裂弾を続けて放つ。二発目が出たらすぐに動ける。", value -> {
            retimePhase(value, 0, 1, 8);
            retimePhase(value, 1, 1, 4);
            var shells = effects(value, 1);
            // The old two barrels diverged by 15 degrees. Both rounds now cross the opponent's centre.
            for (int i : List.of(0, 2)) {
                pointAt(shells.get(i), group, quickStraight + 2);
                var angle = (CEventValRandom)effectData(shells.get(i), 29);
                setSix(angle, List.of(0, 0, 0, 0, 0, 0));
            }
            for (int i : List.of(2, 3)) framesTo(shells.get(i), 4, 4);
            openCancel(value, 1, 5);
            retimePhase(value, 2, 1, 6);
            openCancel(value, 2, 0);
        });
        waz.getSkillList().add(rightPunch);
        waz.getSkillList().add(hotRound);
        waz.getSkillList().add(slug);
    }

    private static Waz.Skill privateRound(FollowupMekaContext context, CEventEffect emitter, CEventHit model, int power,
                                          String name, String english) {
        var ref = (CEventWazaSelect)effectData(emitter, 3);
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        var file = plan.getSourceWazIndexToTargetIndex().entrySet().stream()
                .filter(e -> e.getValue().equals(ref.getWazFileNo()))
                .map(e -> plan.getSourceWazIndexToTargetFileName().get(e.getKey())).findFirst().orElseThrow();
        var host = context.getBaseline().getWazByFileName().entrySet().stream()
                .filter(e -> file.equalsIgnoreCase(e.getKey())).map(Map.Entry::getValue).findFirst().orElseThrow();
        var bullet = copy(host.getSkillList().get(ref.getWazSequenceNo()), Waz.Skill.class);
        bullet.setSkillNameJapanese(name);
        bullet.setSkillNameEnglish(english);
        for (var phase : bullet.getPhasesInfo()) for (var slot : phase.getSkillUnitCollection()) {
            if (slot.getUnitQuantity() != 41) continue;
            var impacts = slot.getSkillInfoObjectList();
            for (int i = 0; i < impacts.size(); i++) {
                var old = (CEventHit)impacts.get(i);
                var hit = copy(model, CEventHit.class);
                attack(hit, old.getStartFrame(), old.getEndFrame(), power).run();
                hit.setMinDamage(old.getMinDamage());
                hit.setHitCount(old.getHitCount());
                hit.setHitInterval(old.getHitInterval());
                for (var hitSlot : hit.getCeventHitUnitList()) {
                    if (hitSlot.getUnitSlotNum() == 17 || hitSlot.getUnitSlotNum() == 19) {
                        var reaction = (CEventNokezori)hitSlot.getData();
                        reaction.setInt3(26);
                        reaction.setInt8(2);
                    }
                }
                enableHitCancel(hit);
                impacts.set(i, hit);
            }
        }
        return bullet;
    }

    private static void enableHitCancel(CEventHit hit) {
        hit.setSelfStunFrame(1); // The last field of the native Hit is the cancel flag.
        hit.setInt13(0);
        hit.setInt16(0);
    }

    private static void pointAt(CEventEffect emitter, int group, int index) {
        var ref = (CEventWazaSelect)effectData(emitter, 3);
        ref.setWazFileNo(group);
        ref.setWazSequenceNo(index);
    }

    private static void shortenRush(Waz.Skill s, int launch, int divisor) {
        // Keep the dust and streak emitted with the lunge. The repeated preparatory dust cues
        // otherwise force extra ticks before the first active sprite on the compressed clock.
        unit(s, 0, 48, false).getSkillInfoObjectList().removeIf(e -> e.getStartFrame() != launch);
        retimePhase(s, 0, 1, divisor);
    }

    private static void finishClaw(Waz.Skill s, Waz.Skill storage, int frame) {
        // Put the fold sprites on this attack's clock. Entering the original storage WAZ would lock input for 23 extra ticks.
        var sprites = unit(s, 0, 0, false).getSkillInfoObjectList();
        sprites.removeIf(pose -> pose.getStartFrame() >= frame);
        for (var pose : sprites) pose.setEndFrame(Math.min(pose.getEndFrame(), frame - 1));
        int end = frame;
        for (var source : unit(storage, 0, 0, false).getSkillInfoObjectList()) {
            var pose = copy((CEventSprite)source, CEventSprite.class);
            framesTo(pose, end, end + 1);
            sprites.add(pose);
            end += 2;
        }
        restore(s, 0, frame);
        openCancel(s, 0, frame);
        var exit = singleEvent(s, 1, 71, CEventChange.class);
        var normalExit = singleEvent(storage, 1, 71, CEventChange.class);
        exit.setBsdxInfoCollectionList2(copy(normalExit, CEventChange.class).getBsdxInfoCollectionList2());
        framesTo(exit, end - 1, end - 1);
    }

    static void openCancel(Waz.Skill s, int p, int frame) {
        var gate = new CEventVal(0);
        gate.setSlotNum(47);
        framesTo(gate, frame, frame);
        setVal(gate, 1);
        var slot = unit(s, p, 47, true);
        slot.setSkillInfoObjectList(new ArrayList<>(List.of(gate)));
        slot.getSkillInfoUnknownList().clear();
    }

    private static void appendOne(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                                  String name, String en, String description, Consumer<Waz.Skill> edit,
                                  Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                name, en, 2, description, edit, materials);
    }

    private static boolean hasPhaseDestination(CEventChange route, List<Integer> type, List<Integer> parameters) {
        var destinations = route.getBsdxInfoCollectionList2();
        if (destinations == null || destinations.size() != 1) return false;
        var target = destinations.get(0);
        return target != null && Integer.valueOf(16).equals(target.getInt1())
                && type.equals(target.getTypeList()) && parameters.equals(target.getParamList());
    }

    private static Waz.Skill donor(Waz waz, String jp, String en, int phases) {
        return skill(waz, jp, en, phases);
    }
    private static SkillUnit unit(Waz.Skill s, int p, int slot, boolean create) { var list = s.getPhasesInfo().get(p).getSkillUnitCollection(); var found = list.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList(); if (found.size() > 1 || (found.isEmpty() && !create)) throw invalid("P" + p + " slot" + slot + " が一意ではない"); if (!found.isEmpty()) return found.get(0); var result = new SkillUnit(slot, "追加武装専用"); list.add(result); list.sort(Comparator.comparing(SkillUnit::getUnitQuantity)); return result; }
    private static List<CEventEffect> effects(Waz.Skill s, int p) { return unit(s, p, 48, false).getSkillInfoObjectList().stream().map(e -> { if (!(e instanceof CEventEffect effect)) throw invalid("Effect型が変更された"); return effect; }).toList(); }
    private static List<CEventChange> changes(Waz.Skill s, int p) { return unit(s, p, 71, false).getSkillInfoObjectList().stream().map(e -> { if (!(e instanceof CEventChange c)) throw invalid("Change型が変更された"); return c; }).toList(); }
    private static SkillInfoObject effectData(CEventEffect e, int slot) { var found = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum()) && Integer.valueOf(1).equals(u.getBuffer())).toList(); if (found.size() != 1 || found.get(0).getData() == null) throw invalid("Effect子槽が変更された"); return found.get(0).getData(); }
    private static void jump(CEventChange c, int group, int skill) { var target = new BsdxInfoCollection(); target.setInt1(16); target.setInt2(0); target.setTypeList(new ArrayList<>(List.of(1))); target.setParamList(new ArrayList<>(List.of(group, skill))); c.setBsdxInfoCollectionList2(new ArrayList<>(List.of(target))); }

    private static void setVal(CEventVal v, int number) { v.setInt1(0); v.setInt2(number); v.setInt3(0); v.setInt4(number); }

    private static void setSix(CEventValRandom v, List<Integer> values) { v.setInt1(values.get(0)); v.setInt2(values.get(1)); v.setInt3(values.get(2)); v.setInt4(values.get(3)); v.setInt5(values.get(4)); v.setInt6(values.get(5)); }
    private static void gravity(Waz.Skill s, int p, int frame) { var v = new CEventValRandom(2); v.setSlotNum(21); framesTo(v, frame, frame); setSix(v, List.of(0, 50, 0, 0, 50, 0)); add(s, p, 21, v); }
    private static void modifier(Waz.Skill s, int p, int slot, int frame) { var v = new CEventVal(0); v.setSlotNum(slot); framesTo(v, frame, frame); setVal(v, 100); add(s, p, slot, v); }
    private static void restore(Waz.Skill s, int p, int frame) { gravity(s, p, frame); modifier(s, p, 27, frame); modifier(s, p, 28, frame); }
    private static void addSpeed(Waz.Skill s, int p, int start, int end, int speed) { var v = new CEventValRandom(3); v.setSlotNum(18); framesTo(v, start, end); setSix(v, List.of(0, speed, 0, 0, speed, 0)); add(s, p, 18, v); }
    private static void add(Waz.Skill s, int p, int slot, SkillInfoObject e) { var u = unit(s, p, slot, true); u.getSkillInfoObjectList().removeIf(v -> frames(v, e.getStartFrame(), e.getEndFrame())); u.getSkillInfoObjectList().add(e); u.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame)); }
    private static void framesTo(SkillInfoObject e, int start, int end) { e.setStartFrame(start); e.setEndFrame(end); }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("Naoto DTOコピー失敗", e); } }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Naoto追加武装入力不符: " + message); }
}
