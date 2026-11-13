package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** Motoki専用。既存空投と私有ビームを同じ検査済みバッチで公開し、原公共図は変更しない。 */
final class MotokiAdditionalVariants {
    private static final List<String> NEW_NAMES = List.of("ワンツー・離脱", "ドリル・確定突き", "排熱弾・即発", "ガンポッド・三連点射", "ビーム・短照射");
    private static final List<String> NEW_ENGLISH = List.of("DX_MOTOKI_ONE_TWO_EXIT", "DX_MOTOKI_DRILL_CONFIRM", "DX_MOTOKI_QUICK_EXHAUST", "DX_MOTOKI_THREE_SHOT_GUNPOD", "DX_MOTOKI_SHORT_BEAM");
    private static final String BEAM_JP = "ビーム・制圧弾", BEAM_EN = "DX_MOTOKI_BEAM_PROJECTILE";
    private MotokiAdditionalVariants() { }

    private static void appendStaged(Mek mek, Waz waz) {
        var punch = donor(waz, "ワンツーブロー", "0017", 2);
        var drill = donor(waz, "吸い込み：ドリル", "0020", 5);
        var exhaust = donor(waz, "吸い込み：エグゾーストキャノン", "E_FINGER04", 8);
        var pod = donor(waz, "ガンポッド", "GATRING04", 3);
        var beam = donor(waz, "ビーム", "0021", 1);

        append(mek, waz, punch, "ワンツーブロー", "0001", 0, 7,
                "二発で打ち切るワンツー。押し続けても繰り返さず、二発目から追撃かダッシュでの離脱を選べる。", s -> {

            attack(at(s, 1, 41, CEventHit.class, 18, 22), 18, 22, 90).run();

            attack(at(s, 1, 41, CEventHit.class, 42, 46), 42, 46, 120).run();

            attackEntries(s); counter(s, 0); counter(s, 1); clear(s, 1, 46);
            gate(s, 1, 47, 53); set(s, 1, 71, List.of(end(54))); clip(s, 1, 54);
        });

        append(mek, waz, drill, "ドリル", "0003", 1, 5,
                "短く突き出したドリルが当たると、締めの一突きへ移る。空振りでは追い続けず、素早く構え直す。", s -> {

            attack(singleEvent(s, 2, 41, CEventHit.class), 0, 138, 45).run();

            attack(singleEvent(s, 4, 41, CEventHit.class), 0, 2, 90).run();
            var e = effects(s, 1);

            attackEntries(s);
            poses(s, 0, new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10}, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 10, 11, 12);
            window(at(s, 0, 52, CEventSe.class, 7, 7), 2, 2);
            window(at(s, 0, 52, CEventSe.class, 29, 29), 6, 6);
            window(at(s, 0, 52, CEventSe.class, 37, 37), 8, 8);
            window(at(s, 0, 53, CEventVoice.class, 55, 55), 3, 3);
            set(s, 0, 71, List.of(input(12, 1))); clip(s, 0, 12);
            poses(s, 1, new int[]{0, 1}, 0, 3, 4, 8);
            var contact = singleEvent(s, 2, 41, CEventHit.class); window(contact, 0, 8); contact.setHitCount(1);
            List<SkillInfoObject> visual = new ArrayList<>();
            for (int i : List.of(1, 2)) {
                var v = e.get(i); window(v, 0, 8);
                for (var u : v.getCeventEffectUnitList()) window(u.getData(), 0, 8); visual.add(v);
            }
            set(s, 1, 48, visual); set(s, 1, 71, List.of(route(0, 8, hit(), List.of(0, 1), List.of(3)), input(9, 4)));
            clip(s, 1, 9);
            limitedRecovery(s, 2, 1, 4);
            set(s, 3, 71, List.of(input(4, 4))); clip(s, 3, 4);
            limitedRecovery(s, 4, 12, -1); gate(s, 4, 0, 11);
        });

        append(mek, waz, exhaust, "エグゾーストキャノン", "0005", 2, 7,
                "吸い込みや溜めを挟まず、排熱弾をすぐに放つ。近距離の追撃と短い連係の締めに使う。", s -> {

            attack(singleEvent(s, 4, 41, CEventHit.class), 1, 1, 60).run();
            var e = effects(s, 3);

            attackEntries(s);
            poses(s, 0, new int[]{0}, 0, 10); set(s, 0, 71, List.of(input(10, 3))); counter(s, 0); clip(s, 0, 10);
            var fallbackPose = copy(sprites(s, 7).get(0), CEventSprite.class);
            for (int p : List.of(1, 2, 4, 5, 6)) {
                if (sprites(s, p).isEmpty()) set(s, p, 0, List.of(copy(fallbackPose, CEventSprite.class)));
                limitedRecovery(s, p, 1, 7);
            }
            set(s, 3, 71, List.of(input(10, 7))); counter(s, 3); clip(s, 3, 10);
            poses(s, 7, new int[]{0, 1}, 0, 11, 12, 18);
            physics(s, 7); setArmor(s, 7, 0, 0); counter(s, 7);
            gate(s, 7, 0, 9); set(s, 7, 71, List.of(end(10))); clip(s, 7, 10);
        });

        append(mek, waz, pod, "ガンポッド", "0006", 3, 5,
                "三度だけ点射して構え直すガンポッド。撃ち続けず、既に捕らえた相手への追撃に使う。", s -> {
            var e = effects(s, 1);

            attackEntries(s);
            poses(s, 0, new int[]{0, 1, 2, 3, 4, 5, 6, 13}, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 6, 7, 9, 10, 10);
            window(at(s, 0, 52, CEventSe.class, 14, 14), 7, 7);
            set(s, 0, 71, List.of(next(10))); counter(s, 0); clip(s, 0, 10);
            List<SkillInfoObject> shots = new ArrayList<>();
            for (int frame : List.of(0, 2, 4)) for (int i = 0; i < 4; i++) shots.add(movedEmitter(e.get((frame == 2 ? 4 : 0) + i), frame, false));
            set(s, 1, 48, shots); clear(s, 1, 40, 41, 46); counter(s, 1);
            var originalPoses = sprites(s, 1); var lastPose = copy(originalPoses.get(0), CEventSprite.class); window(lastPose, 4, 5);
            unit(s, 1, 0).getSkillInfoObjectList().add(lastPose);
            window(at(s, 1, 6, CEventSpriteYure.class, 0, 2), 0, 4);
            var sound = at(s, 1, 52, CEventSe.class, 0, 0); List<SkillInfoObject> sounds = new ArrayList<>();
            for (int frame : List.of(0, 2, 4)) { var v = copy(sound, CEventSe.class); window(v, frame, frame); sounds.add(v); }
            set(s, 1, 52, sounds); set(s, 1, 71, List.of(next(5))); clip(s, 1, 5);
            poses(s, 2, new int[]{0, 1, 2, 3, 4, 5, 6, 7}, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 16);
            set(s, 2, 10, List.of(six(3, 0, 0, 0, 0, 0, 0, 0, 0)));
            set(s, 2, 24, List.of(val(0, 0, 100))); counter(s, 2);
            gate(s, 2, 0, 9); set(s, 2, 71, List.of(end(10))); clip(s, 2, 10);
        });

        append(mek, waz, beam, "ビーム", "0010", 4, 10,
                "短い構えを装甲で守り、移動しながら長めに照射する。キャンセルで次の攻めを選べ、放ったビームは飛び続ける。", MotokiAdditionalVariants::shortBeam);
    }

    private static void shortBeam(Waz.Skill s) {
        var e = effects(s, 0);

        noCharge(s); physics(s, 0); setArmor(s, 0, 0, 4);
        poses(s, 0, new int[]{0, 1, 2, 3}, 0, 3, 4, 11, 12, 59, 60, 67);
        var vibration = at(s, 0, 6, CEventSpriteYure.class, 6, 20); window(vibration, 4, 11); set(s, 0, 6, List.of(vibration));
        var turn = singleEvent(s, 1, 10, CEventValRandom.class); window(turn, 0, 11);
        set(s, 0, 10, List.of(turn, six(3, 60, 60, 0, 0, 0, 0, 0, 0)));
        set(s, 0, 24, List.of(val(0, 0, 100), val(60, 60, 100)));
        window(at(s, 0, 45, CEventEscape.class, 0, 36), 0, 12);
        window(e.get(0), 12, 59);
        for (var u : e.get(0).getCeventEffectUnitList()) window(u.getData(), 0, 47);
        set(s, 0, 48, List.of(e.get(0))); gate(s, 0, 0, 66);
        var initialSe = at(s, 0, 52, CEventSe.class, 0, 0); var launchSe = at(s, 0, 52, CEventSe.class, 26, 26); window(launchSe, 5, 5);
        set(s, 0, 52, List.of(initialSe, launchSe));
        var voice = at(s, 0, 53, CEventVoice.class, 30, 30); window(voice, 8, 8); set(s, 0, 53, List.of(voice));
        window(at(s, 0, 70, CEventVal.class, 36, 36), 12, 12);
        unit(s, 0, 21).getSkillInfoObjectList().add(six(2, 60, 60, 0, 50, 0, 0, 50, 0));
        for (int slot : List.of(27, 28)) unit(s, 0, slot).getSkillInfoObjectList().add(val(60, 60, 100));
        unit(s, 0, 36).getSkillInfoObjectList().add(val(12, 12, 0));
        unit(s, 0, 36).getSkillInfoObjectList().add(val(60, 60, 0));
        set(s, 0, 71, List.of(end(67))); clip(s, 0, 67);
    }

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void appendAll(FollowupMekaContext context) {
        Mek mek = context.getReboundMek(); Waz waz = context.getReboundWaz();
        Waz.Skill beamBody = privateBeamProjectile(context, waz);
        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class);
        boolean existing = removeNewBatch(stagedMek, stagedWaz);
        MotokiFlightBombVariant.append(stagedMek, stagedWaz);
        appendStaged(stagedMek, stagedWaz);
        int beamIndex = stagedWaz.getSkillList().size(); stagedWaz.getSkillList().add(beamBody);
        var beam = skill(stagedWaz, NEW_NAMES.get(4), NEW_ENGLISH.get(4), 1);
        var reference = (CEventWazaSelect) effectData(effects(beam, 0).get(0), 3);
        reference.setWazFileNo(stagedMek.getMekBasicInfo().getWazFileSequence()); reference.setWazSequenceNo(beamIndex);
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
        long helpers = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> BEAM_JP.equals(s.getSkillNameJapanese()) || BEAM_EN.equals(s.getSkillNameEnglish())).count();
        if (names == 0 && identities == 0 && helpers == 0) return false;
        if (names != 5 || identities != 5 || helpers != 1) throw invalid("新增五武装或私有ビーム身份缺失、重复或只存在一半");
        int firstWeapon = mek.getMekWeaponInfoMap().size() - 5, firstSkill = waz.getSkillList().size() - 6;
        var b = mek.getMekMaterialBlock();
        if (firstWeapon < 0 || firstSkill < 0 || b == null || b.getTrailingEntries().size() != mek.getMekWeaponInfoMap().size())
            throw invalid("新增五武装尾表或Material布局不完整");
        for (int i = 0; i < 5; i++) {
            var w = mek.getMekWeaponInfoMap().get(firstWeapon + i); var s = waz.getSkillList().get(firstSkill + i);
            if (w == null || !NEW_NAMES.get(i).equals(w.getWeaponName()) || !Integer.valueOf(firstSkill + i).equals(w.getWazSequence())
                    || !NEW_NAMES.get(i).equals(s.getSkillNameJapanese()) || !NEW_ENGLISH.get(i).equals(s.getSkillNameEnglish()))
                throw invalid("新增五武装必须保持完整双名、引用和尾部顺序");
        }
        Waz.Skill helper = waz.getSkillList().get(firstSkill + 5);
        if (!BEAM_JP.equals(helper.getSkillNameJapanese()) || !BEAM_EN.equals(helper.getSkillNameEnglish()))
            throw invalid("私有ビーム必须保持批次尾部身份");
        for (int i = 0; i < 5; i++) mek.getMekWeaponInfoMap().remove(firstWeapon + i);
        waz.getSkillList().subList(firstSkill, firstSkill + 6).clear();
        b.getTrailingEntries().subList(firstWeapon, firstWeapon + 5).clear();
        b.getEntries().subList(b.getRegularEntries().size() + firstWeapon, b.getEntries().size()).clear();
        return true;
    }

    private static Waz.Skill privateBeamProjectile(FollowupMekaContext context, Waz waz) {
        if (context.getBaseline() == null || context.getConvertedBundle() == null
                || context.getConvertedBundle().getCommonProjectileAppendPlan() == null)
            throw invalid("私有ビームには最終公共追加コンテキストが必要");
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama04.waz");
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup), count = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        Integer group = plan.getSourceWazIndexToTargetIndex().get(sourceGroup); String file = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        if (base == null || count == null || group == null || file == null || base < 0 || count <= 0 || group < 0)
            throw invalid("私有ビームの公共追加範囲が不完全");
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> file.equalsIgnoreCase(e.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || hosts.get(0).getValue().getSkillList() == null
                || (long) base + count > hosts.get(0).getValue().getSkillList().size()) throw invalid("私有ビームの公共宿主が不完全");
        var matches = hosts.get(0).getValue().getSkillList().subList(base, base + count).stream()
                .filter(Objects::nonNull).filter(v -> "◆礎：直進ビーム".equals(v.getSkillNameJapanese()) && "0177".equals(v.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw invalid("光束资源身份缺失或不唯一");
        Waz.Skill source = matches.get(0);
        requireAbsoluteBeamResources(JSON.valueToTree(source));
        Waz.Skill result = copy(source, Waz.Skill.class);
        for (var phase : result.getPhasesInfo()) for (var body : phase.getSkillUnitCollection())
            if (Integer.valueOf(41).equals(body.getUnitQuantity())) for (var event : body.getSkillInfoObjectList()) {
                CEventHit hit = (CEventHit) event;
                attack(hit, hit.getStartFrame(), hit.getEndFrame(), 60).run();
                for (var child : hit.getCeventHitUnitList()) if (child.getData() instanceof CEventNokezori reaction) {
                    reaction.setInt3(20); reaction.setInt8(3);
                }
            }
        result.setSkillNameJapanese(BEAM_JP); result.setSkillNameEnglish(BEAM_EN);
        return result;
    }

    private static void requireAbsoluteBeamResources(JsonNode node) {
        for (String field : List.of("spmFileSequence", "wazFileNo")) if (node.has(field)
                && (!node.path(field).canConvertToInt() || node.path(field).intValue() < 0))
            throw invalid("私有ビームに本ファイル相対参照がある: " + field);
        node.forEach(MotokiAdditionalVariants::requireAbsoluteBeamResources);
    }

    private static Waz.Skill donor(Waz waz, String jp, String en, int phases) {
        return skill(waz, jp, en, phases);
    }

    private static void append(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                               int variant, int heat, String description, Consumer<Waz.Skill> editor, Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                NEW_NAMES.get(variant), NEW_ENGLISH.get(variant), heat, description, editor, materials);
    }
    private static <T extends SkillInfoObject> T at(Waz.Skill s, int p, int slot, Class<T> type, int start, int end) {
        return event(s, p + 1, slot, type, start, end, start, end);
    }
    private static SkillUnit unit(Waz.Skill s, int p, int slot) {
        var units = s.getPhasesInfo().get(p).getSkillUnitCollection();
        var found = units.stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (found.size() > 1) throw invalid("槽位重复");
        if (!found.isEmpty()) return found.get(0);
        SkillUnit u = new SkillUnit(slot, "追加武装専用"); units.add(u); units.sort(Comparator.comparing(SkillUnit::getUnitQuantity)); return u;
    }
    private static void set(Waz.Skill s, int p, int slot, List<? extends SkillInfoObject> events) {
        SkillUnit u = unit(s, p, slot); u.setSkillInfoObjectList(new ArrayList<>(events)); u.setSkillInfoUnknownList(new ArrayList<>());
    }
    private static void clear(Waz.Skill s, int p, int... slots) { for (int slot : slots) s.getPhasesInfo().get(p).getSkillUnitCollection().removeIf(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())); }
    private static List<CEventEffect> effects(Waz.Skill s, int p) { return unit(s, p, 48).getSkillInfoObjectList().stream().map(e -> {
        if (!(e instanceof CEventEffect v)) throw invalid("Effect类型漂移"); return v;
    }).toList(); }
    private static List<CEventSprite> sprites(Waz.Skill s, int p) { return unit(s, p, 0).getSkillInfoObjectList().stream().map(e -> {
        if (!(e instanceof CEventSprite v)) throw invalid("Sprite类型漂移"); return v;
    }).toList(); }
    private static void window(SkillInfoObject e, int start, int end) { e.setStartFrame(start); e.setEndFrame(end); }
    private static void poses(Waz.Skill s, int p, int[] indices, int... windows) {
        var source = sprites(s, p); List<SkillInfoObject> result = new ArrayList<>();
        if (windows.length != indices.length * 2) throw invalid("姿势时间表不完整");
        for (int i = 0; i < indices.length; i++) { var v = copy(source.get(indices[i]), CEventSprite.class); window(v, windows[i * 2], windows[i * 2 + 1]); result.add(v); }
        set(s, p, 0, result);
    }
    private static void clip(Waz.Skill s, int p, int last) {
        for (var u : s.getPhasesInfo().get(p).getSkillUnitCollection()) {
            u.setSkillInfoUnknownList(new ArrayList<>());
            u.getSkillInfoObjectList().removeIf(e -> e.getStartFrame() > last);
            for (var e : u.getSkillInfoObjectList()) if (e.getEndFrame() > last) {
                if (e instanceof CEventEffect) throw invalid("多帧Effect必须显式校准内层时间");
                e.setEndFrame(last);
            }
        }
        // Only new private copies call clip: remove units emptied by this batch's Charge/loop removal or timing edit.
        s.getPhasesInfo().get(p).getSkillUnitCollection().removeIf(u ->
                u.getSkillInfoObjectList().isEmpty() && u.getSkillInfoUnknownList().isEmpty());
    }
    private static void noCharge(Waz.Skill s) {
        for (var p : s.getPhasesInfo()) for (var u : p.getSkillUnitCollection()) {
            u.getSkillInfoObjectList().removeIf(CEventCharge.class::isInstance); u.setSkillInfoUnknownList(new ArrayList<>());
        }
    }

    private static void physics(Waz.Skill s, int p) {
        set(s, p, 21, List.of(six(2, 0, 0, 0, 50, 0, 0, 50, 0)));
        set(s, p, 27, List.of(val(0, 0, 100))); set(s, p, 28, List.of(val(0, 0, 100)));
    }
    private static void attackEntries(Waz.Skill s) {
        noCharge(s);
        for (int p = 0; p < s.getPhasesInfo().size(); p++) { physics(s, p); setArmor(s, p, 0, 0); }
    }
    private static void setArmor(Waz.Skill s, int p, int frame, int value) {
        var v = val(frame, frame, value); v.setInt2(0); set(s, p, 36, List.of(v));
    }
    private static void counter(Waz.Skill s, int p) { set(s, p, 35, List.of(val(0, 0, 0))); }
    private static void gate(Waz.Skill s, int p, int frame, int sdLast) {
        List<SkillInfoObject> result = new ArrayList<>(); result.add(val(frame, frame, 1));
        if (sdLast > frame) result.add(val(frame + 1, sdLast, 3)); set(s, p, 47, result);
    }
    private static void speedZero(Waz.Skill s, int p, int frame) { var v = six(3, frame, frame, 0, 0, 0, 0, 0, 0); unit(s, p, 18).getSkillInfoObjectList().add(v); }
    private static BsdxInfoCollection term(int root, List<Integer> types, List<Integer> params, List<Integer> objects) {
        var v = new BsdxInfoCollection(); v.setInt1(root); v.setInt2(0); v.setTypeList(new ArrayList<>(types)); v.setParamList(new ArrayList<>(params)); v.setIntList3(new ArrayList<>(objects)); return v;
    }
    private static CEventChange route(int start, int end, BsdxInfoCollection condition, List<Integer> types, List<Integer> params) {
        var c = new CEventChange(34); window(c, start, end); c.setFlag(1); c.setInt1(0);
        c.setBsdxInfoCollectionList1(new ArrayList<>(List.of(condition))); c.setBsdxInfoCollectionList2(new ArrayList<>(List.of(term(16, types, params, List.of())))); return c;
    }
    private static BsdxInfoCollection always() { return term(0, List.of(0), List.of(), List.of()); }
    private static BsdxInfoCollection hit() { return term(0, List.of(2, 6, 0, 0), List.of(0), List.of(0, 0)); }
    private static CEventChange next(int frame) { return route(frame, frame, always(), List.of(0, 0), List.of()); }
    private static CEventChange end(int frame) { return route(frame, frame, always(), List.of(0, 2), List.of()); }
    private static CEventChange input(int frame, int entry) { return route(frame, frame, always(), List.of(0, 1), List.of(entry)); }
    private static CEventChange jump(int frame, int group, int index) { return route(frame, frame, always(), List.of(1), List.of(group, index)); }

    private static SkillInfoObject effectData(CEventEffect e, int slot) {
        var found = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum()) && Integer.valueOf(1).equals(u.getBuffer())).toList();
        if (found.size() != 1 || found.get(0).getData() == null) throw invalid("Effect内层槽位漂移"); return found.get(0).getData();
    }

    private static CEventEffect movedEmitter(CEventEffect source, int frame, boolean single) {
        var e = copy(source, CEventEffect.class); window(e, frame, frame);
        if (single) for (var u : e.getCeventEffectUnitList()) window(u.getData(), 0, 0);
        return e;
    }
    private static void limitedRecovery(Waz.Skill s, int p, int frames, int nextEntry) {
        var pose = copy(sprites(s, p).get(0), CEventSprite.class); window(pose, 0, frames);
        s.getPhasesInfo().get(p).setSkillUnitCollection(new ArrayList<>());
        set(s, p, 0, List.of(pose)); physics(s, p); setArmor(s, p, 0, 0); counter(s, p); speedZero(s, p, 0);
        set(s, p, 71, List.of(nextEntry < 0 ? end(frames) : input(frames, nextEntry)));
    }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("追加武装DTO复制失败", e); } }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Motoki新六武装输入不符: " + message); }

    private static CEventVal val(int frame, int end, int value) { var v = new CEventVal(0); window(v, frame, end); v.setInt1(0); v.setInt2(value); v.setInt3(0); v.setInt4(value); return v; }
    private static CEventValRandom six(int type, int start, int end, int a, int b, int c, int d, int e, int f) {
        var v = new CEventValRandom(type); window(v, start, end); v.setInt1(a); v.setInt2(b); v.setInt3(c); v.setInt4(d); v.setInt5(e); v.setInt6(f); return v;
    }
}
