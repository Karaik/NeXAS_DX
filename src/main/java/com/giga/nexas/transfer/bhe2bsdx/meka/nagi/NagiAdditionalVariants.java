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

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** Nagi専用の六武装バッチ。元技能と公共弾体を変更せず、全検査後に追加行だけ公開する。 */
final class NagiAdditionalVariants {
    private static final List<String> NEW_NAMES = List.of("斬上げ・接続", "乱れ突き・三連", "転移突き・追撃", "盾打ち・反攻", "単発リフレクト・解放");
    private static final List<String> NEW_ENGLISH = List.of("DX_NAGI_CLOSE_LAUNCH", "DX_NAGI_THREE_THRUST", "DX_NAGI_TRANSFER_LINK", "DX_NAGI_BASH_CONFIRM", "DX_NAGI_SINGLE_REFLECT");
    private static final String PROJECTILE_JP = "転移突き・継続弾", PROJECTILE_EN = "DX_NAGI_TRANSFER_PROJECTILE";
    private static final String RETURN_JP = "◆凪：返り弾・足止め";
    private static final String RETURN_EN = "DX_NAGI_PIN_RETURN";
    private static final String RETURN_DESCRIPTION = "射撃を一度だけ返す。返り弾が地上の相手に当たると、押し戻しを抑えて足を止める。命中を見てダッシュで間合いを詰めよう。";
    private NagiAdditionalVariants() { }

    static void releaseCounterArmor(Waz.Skill copy) {
        setArmor(copy, 1, 0, 0);
    }

    private static void appendStaged(Mek mek, Waz waz) {
        var launch = donor(waz, "斬り上げ", "CLOW06", 2);
        var thrust = donor(waz, "乱れ突き", "0002", 4);
        var transfer = donor(waz, "転移突き", "WARP_P1_04", 2);
        var bash = donor(waz, "シールド：シールドバッシュ", "HAMMER04", 4);
        var reflect = donor(waz, "シールド：単発リフレクション", "0017", 3);
        var ending = donor(waz, "シールド：終了", "0015", 1);
        var endingWeapon = weapon(mek, waz, ending, "シールド：終了", "0016");
        var launchWeapon = weapon(mek, waz, launch, "斬り上げ", "0028");

        int group = mek.getMekBasicInfo().getWazFileSequence(), endIndex = waz.getSkillList().indexOf(ending);

        append(mek, waz, launch, "斬り上げ", "0028", 0, 6,
                "近ければすぐに斬り上げ、離れていれば短く踏み込む。届かないときは打ち切り、命中から三連突きへつなぎたい。", s -> {
            var close = at(s, 0, 71, CEventChange.class, 12, 23);

            attack(at(s, 1, 41, CEventHit.class, 7, 21), 7, 21, 120).run();

            attackEntries(s); window(close, 0, 23);
            set(s, 0, 71, List.of(close, end(24))); speedZero(s, 0, 23);
            gate(s, 1, 22, 31); set(s, 1, 71, List.of(end(32)));
            clip(s, 0, 24); clip(s, 1, 32);
        });
        int launchIndex = waz.getSkillList().indexOf(skill(waz, NEW_NAMES.get(0), NEW_ENGLISH.get(0), 2));

        append(mek, waz, thrust, "乱れ突き", "0020", 1, 5,
                "短い準備から三度だけ突きを放ち、盾を解いて終える。押し続けても連打を繰り返さず、近距離の追撃に使う。", s -> {
            var e = effects(s, 2);

            attackEntries(s);
            poses(s, 0, new int[]{0, 1, 2}, 0, 1, 2, 3, 4, 5);
            poses(s, 1, new int[]{0, 1, 2}, 0, 1, 2, 3, 4, 5);
            for (int p : List.of(0, 1)) { set(s, p, 71, List.of(input(5, 2))); counter(s, p); clip(s, p, 5); }
            for (int i = 0; i < 3; i++) window(e.get(i), i * 3, i * 3);
            poses(s, 2, new int[]{0, 2, 4, 6, 8, 10, 11}, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 8);
            set(s, 2, 71, List.of(next(8))); counter(s, 2); clip(s, 2, 8);
            poses(s, 3, new int[]{0, 1, 2, 3}, 0, 0, 1, 9, 10, 13, 14, 18);
            set(s, 3, 18, List.of(six(3, 0, 0, 0, 0, 0, 0, 0, 0)));
            gate(s, 3, 0, 9); counter(s, 3); set(s, 3, 71, List.of(jump(10, group, endIndex))); clip(s, 3, 10);
        }, endingWeapon);

        append(mek, waz, transfer, "転移突き", "0035", 2, 8,
                "転移の突きを早めに放ち、短く構え直す。斬上げや三連突きの追撃に使い、弾の命中を見て次の攻めを選ぶ。", s -> {
            var e = effects(s, 0);

            attackEntries(s);
            poses(s, 0, new int[]{0, 1, 2, 3}, 0, 3, 4, 11, 12, 13, 14, 39);
            window(at(s, 0, 6, CEventSpriteYure.class, 40, 62), 14, 36);
            window(at(s, 0, 10, CEventValRandom.class, 20, 20), 8, 8);
            window(at(s, 0, 52, CEventSe.class, 36, 36), 10, 10);
            window(at(s, 0, 53, CEventVoice.class, 30, 30), 4, 4);
            window(at(s, 0, 70, CEventVal.class, 55, 55), 29, 29);
            for (var v : e) window(v, 14, 14);
            gate(s, 0, 16, 38); set(s, 0, 71, List.of(next(39))); clip(s, 0, 39);
            poses(s, 1, new int[]{0, 1, 2}, 0, 2, 3, 12, 13, 16);
            set(s, 1, 71, List.of(end(16))); clip(s, 1, 16);
        });

        append(mek, waz, bash, "シールド：シールドバッシュ", "0004", 3, 10,
                "盾で踏み込み、命中したときだけ斬上げへつなぐ。空中では着地を待ち、着地できなければ攻撃せず盾を解く。", s -> {
            var groundRoutes = unit(s, 0, 71).getSkillInfoObjectList().stream().map(e -> (CEventChange) e).toList();
            var ground = groundRoutes.stream().filter(c -> List.of(2, 7, 16).equals(c.getBsdxInfoCollectionList1().get(0).getTypeList())).toList();
            if (ground.size() != 1) throw invalid("盾打地面分支漂移");

            var land = at(s, 2, 71, CEventChange.class, 8, 105);

            attack(at(s, 3, 41, CEventHit.class, 4, 7), 4, 7, 300).run();

            attackEntries(s);
            set(s, 0, 71, List.of(ground.get(0), input(0, 2)));
            poses(s, 1, new int[]{0, 1}, 0, 7, 8, 14);
            window(at(s, 1, 18, CEventValRandom.class, 5, 20), 5, 12);
            var stop = at(s, 1, 18, CEventValRandom.class, 21, 21); window(stop, 13, 13);
            set(s, 1, 71, List.of(input(14, 3))); clip(s, 1, 14);
            poses(s, 2, new int[]{0, 1}, 0, 7, 8, 91);
            set(s, 2, 19, List.of(six(3, 0, 0, 0, 0, 0, 0, 0, 0)));
            window(land, 8, 90); set(s, 2, 71, List.of(land, jump(91, group, endIndex))); clip(s, 2, 91);
            poses(s, 3, new int[]{0, 1, 2, 3, 4, 5, 6}, 0, 2, 3, 4, 5, 6, 7, 14, 15, 17, 18, 21, 22, 24);
            // Native MEKAHIT requires the current Hit: after clock7 collision,
            // before clock8 retires slot41. An expired Hit leaves the shared cache unchanged.
            set(s, 3, 71, List.of(route(7, 7, hit(), List.of(1), List.of(group, launchIndex)), jump(24, group, endIndex)));
            gate(s, 3, 8, 23); clip(s, 3, 24);
        }, launchWeapon, endingWeapon);

        append(mek, waz, reflect, "シールド：単発リフレクション", "0036", 4, 6,
                RETURN_DESCRIPTION, s -> {
            var guard = at(s, 0, 71, CEventChange.class, 5, 98);

            CEventVal on = at(s, 0, 36, CEventVal.class, 5, 5), off = at(s, 0, 36, CEventVal.class, 99, 99);

            noCharge(s); for (int p = 0; p < 3; p++) physics(s, p);
            poses(s, 0, new int[]{0, 1, 2}, 0, 4, 5, 17, 18, 32);
            window(guard, 5, 17); window(off, 18, 18);
            var entryArmor = val(0, 0, 0);
            set(s, 0, 36, List.of(entryArmor, on, off));
            set(s, 0, 71, List.of(guard, jump(24, group, endIndex))); gate(s, 0, 19, 23); clip(s, 0, 24);
            poses(s, 2, new int[]{0, 1, 2, 3, 4, 5, 6, 7}, 0, 5, 6, 13, 14, 15, 16, 20, 21, 22, 23, 24, 25, 27, 28, 30);
            window(at(s, 2, 6, CEventSpriteYure.class, 26, 61), 16, 20);
            window(at(s, 2, 10, CEventValRandom.class, 23, 23), 14, 14);
            window(at(s, 2, 52, CEventSe.class, 24, 24), 13, 13);
            window(at(s, 2, 52, CEventSe.class, 72, 72), 21, 21);
            window(at(s, 2, 53, CEventVoice.class, 26, 26), 14, 14);
            window(at(s, 2, 70, CEventVal.class, 26, 26), 14, 14);
            setArmor(s, 2, 14, 0); gate(s, 2, 15, 21);
            set(s, 2, 71, List.of(jump(22, group, endIndex))); clip(s, 2, 22);
        }, endingWeapon);
    }

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void appendAll(FollowupMekaContext context) {
        Mek mek = context.getReboundMek(); Waz waz = context.getReboundWaz();

        Waz.Skill projectile = privateTransferProjectile(context);
        Waz.Skill reflectedShot = privateReflectedShot(context);
        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class);
        boolean existing = removeNewBatch(stagedMek, stagedWaz);
        NagiCustomizer.appendBase(stagedMek, stagedWaz);
        appendStaged(stagedMek, stagedWaz);
        int projectileIndex = stagedWaz.getSkillList().size();
        stagedWaz.getSkillList().add(projectile);
        var transfer = skill(stagedWaz, NEW_NAMES.get(2), NEW_ENGLISH.get(2), 2);
        var reference = (CEventWazaSelect) effectData(effects(transfer, 0).get(0), 3);
        reference.setWazFileNo(stagedMek.getMekBasicInfo().getWazFileSequence());
        reference.setWazSequenceNo(projectileIndex);
        if (existing) {
            installReflectedShot(mek, waz, reflectedShot);
            return;
        }
        installReflectedShot(stagedMek, stagedWaz, reflectedShot);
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
                .filter(s -> PROJECTILE_JP.equals(s.getSkillNameJapanese()) || PROJECTILE_EN.equals(s.getSkillNameEnglish())).count();
        var returns = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> RETURN_JP.equals(s.getSkillNameJapanese()) || RETURN_EN.equals(s.getSkillNameEnglish())).toList();
        if (names == 0 && identities == 0 && helpers == 0 && returns.isEmpty()) return false;
        if (!returns.isEmpty() && (returns.size() != 1 || returns.get(0) != waz.getSkillList().get(waz.getSkillList().size() - 1)
                || !RETURN_JP.equals(returns.get(0).getSkillNameJapanese()) || !RETURN_EN.equals(returns.get(0).getSkillNameEnglish())))
            throw invalid("私有返弾必须保持批次尾部身份");
        if (names != 5 || identities != 5 || helpers != 1) throw invalid("新增五武装或私有突刺弾身份缺失、重复或只存在一半");
        int firstWeapon = mek.getMekWeaponInfoMap().size() - 5, firstSkill = waz.getSkillList().size() - 6 - returns.size();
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
        if (!PROJECTILE_JP.equals(helper.getSkillNameJapanese()) || !PROJECTILE_EN.equals(helper.getSkillNameEnglish()))
            throw invalid("私有突刺弾必须保持批次尾部身份");
        for (int i = 0; i < 5; i++) mek.getMekWeaponInfoMap().remove(firstWeapon + i);
        waz.getSkillList().subList(firstSkill, waz.getSkillList().size()).clear();
        b.getTrailingEntries().subList(firstWeapon, firstWeapon + 5).clear();
        b.getEntries().subList(b.getRegularEntries().size() + firstWeapon, b.getEntries().size()).clear();
        return true;
    }

    private static void installReflectedShot(Mek mek, Waz waz, Waz.Skill projectile) {
        var shield = skill(waz, NEW_NAMES.get(4), NEW_ENGLISH.get(4), 3);
        var row = weapon(mek, waz, shield, NEW_NAMES.get(4), "0036");
        var emitter = (CEventWazaSelect) effectData(effects(shield, 1).get(0), 3);
        int group = mek.getMekBasicInfo().getWazFileSequence();
        List<Waz.Skill> skills = waz.getSkillList();
        if (RETURN_EN.equals(skills.get(skills.size() - 1).getSkillNameEnglish())) {
            if (!Objects.equals(emitter.getWazFileNo(), group)
                    || !Objects.equals(emitter.getWazSequenceNo(), skills.size() - 1))
                throw invalid("单发反射与私有返弹引用不一致");
            return;
        }
        var expanded = new ArrayList<>(skills);
        expanded.add(projectile);
        emitter.setWazFileNo(group);
        emitter.setWazSequenceNo(skills.size());
        row.setWeaponDescription(RETURN_DESCRIPTION);
        waz.setSkillList(expanded);
    }

    private static Waz.Skill privateReflectedShot(FollowupMekaContext context) {
        var projectile = copyCommonProjectile(context, "tama04.waz", "◆凪：単発リフレクション", "HADOUHOU10");
        var hit = singleEvent(projectile, 3, 41, CEventHit.class);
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

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Nagi新六武装输入不符: " + message); }

    private static CEventVal val(int frame, int end, int value) { var v = new CEventVal(0); window(v, frame, end); v.setInt1(0); v.setInt2(value); v.setInt3(0); v.setInt4(value); return v; }
    private static CEventValRandom six(int type, int start, int end, int a, int b, int c, int d, int e, int f) {
        var v = new CEventValRandom(type); window(v, start, end); v.setInt1(a); v.setInt2(b); v.setInt3(c); v.setInt4(d); v.setInt5(e); v.setInt6(f); return v;
    }
}
