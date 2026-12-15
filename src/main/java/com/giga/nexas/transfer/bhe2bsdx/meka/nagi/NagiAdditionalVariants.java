package com.giga.nexas.transfer.bhe2bsdx.meka.nagi;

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

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.retimePhase;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** Nagi専用の六武装バッチ。元技能と公共弾体を変更せず、全検査後に追加行だけ公開する。 */
final class NagiAdditionalVariants {
    private static final List<String> NEW_NAMES = List.of("斬上げ・接続", "乱れ突き・三連", "転移突き・追撃", "盾打ち・突進", "シールドショット");
    private static final List<String> NEW_ENGLISH = List.of("DX_NAGI_CLOSE_LAUNCH", "DX_NAGI_THREE_THRUST", "DX_NAGI_TRANSFER_LINK", "DX_NAGI_BASH_CONFIRM", "DX_NAGI_SINGLE_REFLECT");
    private static final String PROJECTILE_JP = "転移突き・継続弾", PROJECTILE_EN = "DX_NAGI_TRANSFER_PROJECTILE";
    private static final String RETURN_JP = "◆凪：シールドショット弾";
    private static final String RETURN_EN = "DX_NAGI_PIN_RETURN";
    private NagiAdditionalVariants() { }

    private static void appendStaged(Mek mek, Waz waz) {
        var slash = donor(waz, "シールド：ディフレクト", "0016", 2);
        var launch = donor(waz, "斬り上げ", "CLOW06", 2);
        var thrust = donor(waz, "乱れ突き", "0002", 4);
        var transfer = donor(waz, "転移突き", "WARP_P1_04", 2);
        var bash = donor(waz, "シールド：シールドバッシュ", "HAMMER04", 4);
        var reflect = donor(waz, "シールド：単発リフレクション", "0017", 3);
        int group = mek.getMekBasicInfo().getWazFileSequence();

        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, slash, "シールド：ディフレクト", "0018"), slash,
                "踏み込み斬り", "DX_QUICK_DEFLECT", 2,
                "前に踏み込み、剣気をまとった刃で横一文字に斬る。斬り抜けた直後から次の武装へつなげられる。", s -> {
            attackEntries(s);
            limitedRecovery(s, 0, 1, 1);
            retimePhase(s, 1, 1, 4);
            var cut = singleEvent(s, 2, 41, CEventHit.class);
            cut.setInt13(0);
            cut.setInt16(0);
            cut.setSelfStunFrame(1);
            window(singleEvent(s, 2, 15, CEventTerm.class), 0, 0);
            var edge = copy(effects(thrust, 2).get(0), CEventEffect.class);
            window(edge, cut.getStartFrame(), cut.getStartFrame());
            unit(s, 1, 48).getSkillInfoObjectList().add(edge);
            attack(cut, cut.getStartFrame(), Math.max(cut.getEndFrame(), 9), 150).run();
            set(s, 1, 18, List.of(six(3, 0, 5, 0, 20, 0, 0, 12, 0),
                    six(3, 6, 6, 0, 0, 0, 0, 0, 0)));
            gate(s, 1, 6, 13);
            set(s, 1, 71, List.of(end(14)));
            clip(s, 1, 14);
        }, weapon(mek, waz, thrust, "乱れ突き", "0020"));

        append(mek, waz, launch, "斬り上げ", "0028", 0, 2,
                "短く踏み込んで正面を斬り上げる。刃が届いたら、浮いた相手に突きを重ねられる。", s -> {
            attackEntries(s);
            set(s, 0, 18, List.of(six(3, 0, 3, 0, 20, 0, 0, 16, 0)));
            set(s, 0, 71, List.of(next(3)));
            clip(s, 0, 3);
            retimePhase(s, 1, 1, 2);
            var blade = singleEvent(s, 2, 41, CEventHit.class);
            blade.setInt13(0);
            blade.setInt16(0);
            blade.setSelfStunFrame(1);
            gate(s, 1, 6, 13);
            set(s, 1, 71, List.of(end(14)));
            clip(s, 1, 14);
        });

        append(mek, waz, thrust, "乱れ突き", "0020", 1, 2,
                "剣を前に突き出し、三発の刺突を続けて放つ。最後の一突きからすぐに動ける。", s -> {
            attackEntries(s);
            for (int p : List.of(0, 1)) limitedRecovery(s, p, 1, 2);
            var strikes = effects(s, 2);
            for (int i = 0; i < strikes.size(); i++) window(strikes.get(i), i * 2, i * 2);
            poses(s, 2, new int[]{0, 2, 4, 6, 8, 10, 11}, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6);
            set(s, 2, 18, List.of(six(3, 0, 5, 0, 12, 0, 0, 4, 0)));
            gate(s, 2, 5, 6);
            set(s, 2, 71, List.of(next(6)));
            clip(s, 2, 6);
            limitedRecovery(s, 3, 3, -1);
            gate(s, 3, 0, 2);
        });

        append(mek, waz, transfer, "転移突き", "0035", 2, 2,
                "転移させた剣を正面へ放つ。発射の直後から斬上げや次の射撃につなげられる。", s -> {
            attackEntries(s);
            retimePhase(s, 0, 1, 9);
            retimePhase(s, 1, 1, 5);
            int fired = 4;
            for (var emitter : effects(s, 0)) window(emitter, fired, fired);
            gate(s, 0, fired + 1, fired + 3);
            set(s, 0, 71, List.of(next(fired + 4)));
            gate(s, 1, 0, 3);
            set(s, 1, 71, List.of(end(4)));
            clip(s, 1, 4);
        });

        append(mek, waz, bash, "シールド：シールドバッシュ", "0004", 3, 2,
                "盾を突き出して正面へ突進する。命中すれば斬上げへ移り、空振りでもすぐに構え直す。", s -> {
            attackEntries(s);
            set(s, 0, 71, List.of(input(0, 3)));
            for (int p : List.of(1, 2)) limitedRecovery(s, p, 1, 3);
            retimePhase(s, 3, 1, 2);
            var shield = singleEvent(s, 4, 41, CEventHit.class);
            shield.setInt13(0);
            shield.setInt16(0);
            shield.setSelfStunFrame(1);
            attack(shield, shield.getStartFrame(), 6, 130).run();
            set(s, 3, 18, List.of(six(3, 0, 5, 0, 24, 0, 0, 12, 0),
                    six(3, 6, 6, 0, 0, 0, 0, 0, 0)));
            var launchIndex = waz.getSkillList().indexOf(skill(waz, NEW_NAMES.get(0), NEW_ENGLISH.get(0), 2));
            set(s, 3, 71, List.of(route(6, 6, hit(), List.of(1), List.of(group, launchIndex)), end(14)));
            gate(s, 3, 7, 13);
            clip(s, 3, 14);
        }, weapon(mek, waz, launch, "斬り上げ", "0028"));

        append(mek, waz, reflect, "シールド：単発リフレクション", "0036", 4, 2,
                "盾から正面に衝撃弾を放つ。地上で当てると相手の足が止まり、踏み込んで追撃できる。", s -> {
            attackEntries(s);
            limitedRecovery(s, 0, 1, 1);
            // The original return stays attached to the shield. Keep its launch position and facing only.
            effects(s, 1).get(0).getCeventEffectUnitList().removeIf(u -> u.getUnitSlotNum() == 25);
            set(s, 1, 71, List.of(next(1)));
            retimePhase(s, 2, 1, 6);
            set(s, 2, 71, List.of(end(9)));
            gate(s, 2, 1, 8);
            clip(s, 2, 9);
        });
    }

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void appendAll(FollowupMekaContext context) {
        Mek mek = context.getReboundMek(); Waz waz = context.getReboundWaz();

        Mek stagedMek = copy(mek, Mek.class);
        Waz stagedWaz = copy(waz, Waz.class);
        int startWeapon = stagedMek.getMekWeaponInfoMap().size();
        int startSkill = stagedWaz.getSkillList().size();
        var previous = stagedWaz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> "DX_QUICK_DEFLECT".equals(s.getSkillNameEnglish())).findFirst();
        if (previous.isPresent()) {
            startSkill = stagedWaz.getSkillList().indexOf(previous.get());
            final int first = startSkill;
            startWeapon = stagedMek.getMekWeaponInfoMap().entrySet().stream()
                    .filter(e -> Objects.equals(e.getValue().getWazSequence(), first)).map(Map.Entry::getKey)
                    .findFirst().orElseThrow(() -> invalid("斬撃の装備行がない"));
            var oldSkills = stagedWaz.getSkillList();
            int suffix = oldSkills.size() - startSkill;
            if (startWeapon + 6 != stagedMek.getMekWeaponInfoMap().size() || (suffix != 7 && suffix != 8)
                    || !PROJECTILE_EN.equals(oldSkills.get(startSkill + 6).getSkillNameEnglish())
                    || (suffix == 8 && !RETURN_EN.equals(oldSkills.get(startSkill + 7).getSkillNameEnglish()))) {
                throw invalid("既存の追加武装が末尾に揃っていない");
            }
            for (int i = 1; i < 6; i++) {
                if (!NEW_ENGLISH.get(i - 1).equals(oldSkills.get(startSkill + i).getSkillNameEnglish())
                        || !Objects.equals(stagedMek.getMekWeaponInfoMap().get(startWeapon + i).getWazSequence(), startSkill + i)) {
                    throw invalid("既存の追加武装と技能の参照が一致しない");
                }
            }
            oldSkills.subList(startSkill, oldSkills.size()).clear();
            for (int i = 0; i < 6; i++) stagedMek.getMekWeaponInfoMap().remove(startWeapon + i);
            var block = stagedMek.getMekMaterialBlock();
            block.getTrailingEntries().subList(startWeapon, startWeapon + 6).clear();
            block.getEntries().subList(block.getRegularEntries().size() + startWeapon, block.getEntries().size()).clear();
        }
        appendStaged(stagedMek, stagedWaz);
        var skills = stagedWaz.getSkillList();
        var transfer = skill(stagedWaz, NEW_NAMES.get(2), NEW_ENGLISH.get(2), 2);
        var shot = skill(stagedWaz, NEW_NAMES.get(4), NEW_ENGLISH.get(4), 3);
        int group = stagedMek.getMekBasicInfo().getWazFileSequence();
        for (var entry : List.of(Map.entry(effects(transfer, 0).get(0), privateTransferProjectile(context)),
                Map.entry(effects(shot, 1).get(0), privateReflectedShot(context)))) {
            var reference = (CEventWazaSelect) effectData(entry.getKey(), 3);
            reference.setWazFileNo(group);
            reference.setWazSequenceNo(skills.size());
            skills.add(entry.getValue());
        }
        var weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        for (int i = startWeapon; i < startWeapon + 6; i++) weapons.put(i, stagedMek.getMekWeaponInfoMap().get(i));
        var result = new ArrayList<>(waz.getSkillList().subList(0, startSkill));
        result.addAll(skills.subList(startSkill, skills.size()));
        var block = mek.getMekMaterialBlock();
        var trailing = new ArrayList<>(block.getTrailingEntries().subList(0, startWeapon));
        trailing.addAll(stagedMek.getMekMaterialBlock().getTrailingEntries().subList(startWeapon, startWeapon + 6));
        var entries = new ArrayList<>(block.getRegularEntries());
        entries.addAll(trailing);
        mek.setMekWeaponInfoMap(weapons);
        waz.setSkillList(result);
        block.setTrailingEntries(trailing);
        block.setEntries(entries);
    }

    private static Waz.Skill privateReflectedShot(FollowupMekaContext context) {
        var projectile = copyCommonProjectile(context, "tama04.waz", "◆凪：単発リフレクション", "HADOUHOU10");
        // The native reflection waits for an incoming object, then despawns if its owner changes action.
        // Our equipped shot travels from the shield immediately and lives through the player's next input.
        projectile.getPhasesInfo().get(0).getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() != 0);
        set(projectile, 0, 71, List.of(input(0, 2)));
        projectile.getPhasesInfo().get(2).getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 11);
        set(projectile, 2, 18, List.of(six(3, 0, 0, 0, 32, 0, 0, 32, 0)));
        set(projectile, 2, 71, List.of(route(21, 21, always(), List.of(4), List.of())));
        var hit = singleEvent(projectile, 3, 41, CEventHit.class);
        attack(hit, hit.getStartFrame(), hit.getEndFrame(), 65).run();
        var ground = hit.getCeventHitUnitList().stream().filter(u -> u.getUnitSlotNum() == 17 && u.getBuffer() != 0)
                .map(CEventHit.CEventHitUnit::getData).filter(CEventNokezori.class::isInstance)
                .map(CEventNokezori.class::cast).toList();
        if (ground.size() != 1) throw invalid("返弹需要唯一的地面受击反应");
        ground.get(0).setInt3(56);
        ground.get(0).setInt8(4);
        projectile.setSkillNameJapanese(RETURN_JP);
        projectile.setSkillNameEnglish(RETURN_EN);
        return projectile;
    }

    private static Waz.Skill copyCommonProjectile(FollowupMekaContext context, String fileName, String japanese, String english) {
        if (context.getBaseline() == null || context.getConvertedBundle() == null
                || context.getConvertedBundle().getCommonProjectileAppendPlan() == null)
            throw invalid(fileName + " 缺少最终公共弹体上下文");
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf(fileName);
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        Integer count = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        Integer group = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        String file = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        if (base == null || count == null || group == null || file == null || base < 0 || count <= 0 || group < 0)
            throw invalid(fileName + " 公共弹体追加范围不完整");
        var files = context.getBaseline().getWazByFileName().entrySet().stream()
                .filter(e -> file.equalsIgnoreCase(e.getKey())).toList();
        if (files.size() != 1 || files.get(0).getValue() == null
                || files.get(0).getValue().getSkillList() == null
                || (long) base + count > files.get(0).getValue().getSkillList().size())
            throw invalid(fileName + " 最终公共弹体文件不完整");
        var matches = files.get(0).getValue().getSkillList().subList(base, base + count).stream()
                .filter(Objects::nonNull).filter(v -> japanese.equals(v.getSkillNameJapanese()) && english.equals(v.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw invalid(japanese + " 资源身份缺失或不唯一");
        Waz.Skill source = matches.get(0);
        requireAbsoluteResources(JSON.valueToTree(source));
        return copy(source, Waz.Skill.class);
    }

    private static Waz.Skill privateTransferProjectile(FollowupMekaContext context) {
        var result = copyCommonProjectile(context, "tama05.waz", "◆凪：転移剣：横", "0271");
        for (int p = 0; p < 3; p++) {
            var candidates = unit(result, p, 71).getSkillInfoObjectList().stream().map(e -> (CEventChange) e)
                    .filter(e -> e.getBsdxInfoCollectionList1().size() == 1
                            && List.of(2, 8, 9).equals(e.getBsdxInfoCollectionList1().get(0).getTypeList())).toList();
            if (candidates.size() != 1) throw invalid("転移弾の父変化条件が一意ではない");
            CEventChange parent = candidates.get(0);

            var predicate = parent.getBsdxInfoCollectionList1().get(0);
            predicate.setTypeList(new ArrayList<>(List.of(2, 1, 0)));
            predicate.setIntList3(new ArrayList<>(List.of(2, 0)));
        }

        result.setSkillNameJapanese(PROJECTILE_JP); result.setSkillNameEnglish(PROJECTILE_EN);
        return result;
    }

    private static void requireAbsoluteResources(JsonNode node) {
        for (String key : List.of("spmFileSequence", "wazFileNo")) if (node.has(key)
                && (!node.path(key).canConvertToInt() || node.path(key).intValue() < 0))
            throw invalid("転移弾に未解決の本ファイル相対資源がある: " + key);
        node.forEach(NagiAdditionalVariants::requireAbsoluteResources);
    }

    private static Waz.Skill donor(Waz waz, String jp, String en, int phases) {
        return skill(waz, jp, en, phases);
    }

    private static void append(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                               int variant, int heat, String description, Consumer<Waz.Skill> editor, Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                NEW_NAMES.get(variant), NEW_ENGLISH.get(variant), heat, description, editor, materials);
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
    private static SkillInfoObject effectData(CEventEffect e, int slot) {
        var found = e.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitSlotNum()) && Integer.valueOf(1).equals(u.getBuffer())).toList();
        if (found.size() != 1 || found.get(0).getData() == null) throw invalid("Effect内层槽位漂移"); return found.get(0).getData();
    }

    private static void limitedRecovery(Waz.Skill s, int p, int frames, int nextEntry) {
        var pose = copy(sprites(s, p).get(0), CEventSprite.class); window(pose, 0, frames);
        s.getPhasesInfo().get(p).setSkillUnitCollection(new ArrayList<>());
        set(s, p, 0, List.of(pose)); physics(s, p); setArmor(s, p, 0, 0); counter(s, p); speedZero(s, p, 0);
        set(s, p, 71, List.of(nextEntry < 0 ? end(frames) : input(frames, nextEntry)));
    }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("追加武装DTO复制失败", e); } }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Nagi新六武装输入不符: " + message); }

    private static CEventVal val(int frame, int end, int value) { var v = new CEventVal(0); window(v, frame, end); v.setInt1(0); v.setInt2(value); v.setInt3(0); v.setInt4(value); return v; }
    private static CEventValRandom six(int type, int start, int end, int a, int b, int c, int d, int e, int f) {
        var v = new CEventValRandom(type); window(v, start, end); v.setInt1(a); v.setInt2(b); v.setInt3(c); v.setInt4(d); v.setInt5(e); v.setInt6(f); return v;
    }
}
