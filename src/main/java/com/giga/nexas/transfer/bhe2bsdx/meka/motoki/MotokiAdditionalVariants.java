package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateProjectileReaction;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 岩永礎の追加武装。地上での打撃、爆撃と独立した直進ビームを同じバッチで公開する。 */
final class MotokiAdditionalVariants {
    private static final List<String> NEW_NAMES = List.of("ワンツー・離脱", "ドリル・確定突き", "排熱弾・即発", "ガンポッド・三連点射", "ビーム・短照射");
    private static final List<String> NEW_ENGLISH = List.of("DX_MOTOKI_ONE_TWO_EXIT", "DX_MOTOKI_DRILL_CONFIRM", "DX_MOTOKI_QUICK_EXHAUST", "DX_MOTOKI_THREE_SHOT_GUNPOD", "DX_MOTOKI_SHORT_BEAM");
    private static final String BEAM_JP = "ビーム・制圧弾", BEAM_EN = "DX_MOTOKI_BEAM_PROJECTILE";
    private static final String POD_NAME = "ガンポッド・牽制弾";
    private static final String POD_ENGLISH = "DX_MOTOKI_GUNPOD_PROJECTILE";
    private MotokiAdditionalVariants() { }

    private static void appendStaged(Mek mek, Waz waz, int beamIndex, int gunpodIndex) {
        var punch = skill(waz, "ワンツーブロー", "0017", 2);
        var drill = skill(waz, "吸い込み：ドリル", "0020", 5);
        var exhaust = skill(waz, "吸い込み：エグゾーストキャノン", "E_FINGER04", 8);
        var pod = skill(waz, "ガンポッド", "GATRING04", 3);
        var beam = skill(waz, "ビーム", "0021", 1);

        append(mek, waz, punch, "ワンツーブロー", "0001", 0, 2,
                "前進しながら左右の拳を続けて打ち込む。一発目から武装を切り替えられ、撃ち切ると小さく後退する。", target -> {
                    var action = PrivateWeaponAction.begin(target, 5, 14);
                    action.step(0, 5, 24);
                    action.pose(punch, 1, 13, 0, 0);
                    action.pose(punch, 1, 18, 1, 2);
                    action.pose(punch, 1, 19, 3, 4);
                    action.pose(punch, 1, 21, 5, 5);
                    action.pose(punch, 1, 38, 6, 6);
                    action.pose(punch, 1, 42, 7, 8);
                    action.pose(punch, 1, 43, 9, 10);
                    action.pose(punch, 1, 45, 11, 12);
                    action.pose(punch, 1, 49, 13, 14);
                    action.strike(punch, 1, 18, 1, 5, 48);
                    action.strike(punch, 1, 42, 7, 12, 62);
                    action.sound(punch, 1, 13, 1);
                    action.sound(punch, 1, 42, 7);
                    action.step(12, 13, -9);
                });

        append(mek, waz, drill, "ドリル", "0003", 1, 2,
                "踏み込んで正面の敵にドリルを突き刺す。短い二段突きの途中から次の武装へつなげられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 4, 12);
                    action.step(0, 5, 26);
                    action.pose(drill, 1, 0, 0, 2);
                    action.pose(drill, 1, 2, 3, 5);
                    action.pose(drill, 3, 0, 6, 8);
                    action.pose(drill, 3, 3, 9, 12);
                    action.strike(drill, 1, 0, 1, 5, 34);
                    action.strike(drill, 3, 0, 6, 9, 52);
                    action.sound(drill, 0, 37, 0);
                    action.sound(drill, 3, 0, 6);
                });

        append(mek, waz, exhaust, "エグゾーストキャノン", "0005", 2, 2,
                "正面に排熱弾を放ち、地上の敵を爆風に巻き込む。発射直後から別の武装に切り替えられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 9);
                    action.pose(exhaust, 3, 0, 0, 0);
                    action.pose(exhaust, 3, 2, 1, 3);
                    action.pose(exhaust, 3, 5, 4, 9);
                    action.shot(exhaust, 3, 1, 0, 0, 32, -6);
                    action.shot(exhaust, 3, 1, 1, 0, 32, 6);
                    action.sound(exhaust, 3, 0, 0);
                });

        append(mek, waz, pod, "ガンポッド", "0006", 3, 2,
                "正面に三発の機関弾を低く撃ち込み、地上の敵を短くひるませる。初弾から次の武装へ移れる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 10);
                    action.pose(pod, 1, 0, 0, 1);
                    action.pose(pod, 1, 2, 2, 3);
                    action.pose(pod, 1, 0, 4, 6);
                    action.pose(pod, 2, 11, 7, 10);
                    for (int frame : List.of(0, 2, 4)) {
                        var shot = action.shot(pod, 1, frame == 2 ? 2 : 0, 0, frame, 54, 0);
                        var reference = projectileReference(shot);
                        reference.setWazFileNo(mek.getMekBasicInfo().getWazFileSequence());
                        reference.setWazSequenceNo(gunpodIndex);
                        action.sound(pod, 1, 0, frame);
                    }
                });

        append(mek, waz, beam, "ビーム", "0010", 4, 3,
                "構えと同時に低い直進ビームを放つ。すぐに別の攻撃へ移れ、放った光束は独立して飛ぶ。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 9);
                    action.pose(beam, 0, 36, 0, 4);
                    action.pose(beam, 0, 66, 5, 9);
                    var shot = action.shot(beam, 0, 36, 0, 0, 40, 0);
                    var reference = projectileReference(shot);
                    reference.setWazFileNo(mek.getMekBasicInfo().getWazFileSequence());
                    reference.setWazSequenceNo(beamIndex);
                    action.sound(beam, 0, 26, 0);
                });
    }

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    static void appendAll(FollowupMekaContext context) {
        Mek mek = context.getReboundMek(); Waz waz = context.getReboundWaz();
        Waz.Skill beamBody = privateBeamProjectile(context, waz);
        Mek stagedMek = copy(mek, Mek.class); Waz stagedWaz = copy(waz, Waz.class);
        boolean hadGunpod = removeGunpod(stagedWaz);
        boolean existing = removeNewBatch(stagedMek, stagedWaz);
        if (hadGunpod && !existing) throw invalid("三連点射の専用弾だけが存在する");
        MotokiFlightBombVariant.append(stagedMek, stagedWaz);
        int beamIndex = stagedWaz.getSkillList().size() + NEW_NAMES.size();
        appendStaged(stagedMek, stagedWaz, beamIndex, beamIndex + 1);
        stagedWaz.getSkillList().add(beamBody);
        stagedWaz.getSkillList().add(privateGunpod(context, stagedWaz));
        if (hadGunpod) return;
        if (existing) {
            // Complete the previous six-weapon batch in place. The other seven private WAZ rows keep their indices.
            int gunpodRow = stagedMek.getMekWeaponInfoMap().size() - 2;
            var weapon = stagedMek.getMekWeaponInfoMap().get(gunpodRow);
            var upgraded = new ArrayList<>(waz.getSkillList());
            upgraded.set(weapon.getWazSequence(), stagedWaz.getSkillList().get(weapon.getWazSequence()));
            upgraded.add(stagedWaz.getSkillList().get(beamIndex + 1));
            mek.getMekWeaponInfoMap().get(gunpodRow).setWeaponDescription(weapon.getWeaponDescription());
            waz.setSkillList(upgraded);
            return;
        }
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

    private static CEventWazaSelect projectileReference(CEventEffect shot) {
        return shot.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect) u.getData()).findFirst().orElseThrow();
    }

    private static Waz.Skill privateGunpod(FollowupMekaContext context, Waz waz) {
        var pod = skill(waz, "ガンポッド", "GATRING04", 3);
        var shot = pod.getPhasesInfo().get(1).getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 48)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventEffect.class::cast)
                .filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        var punch = skill(waz, "ワンツーブロー", "0017", 2);
        var firstPunch = punch.getPhasesInfo().get(1).getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 41)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventHit.class::cast)
                .min(Comparator.comparing(CEventHit::getStartFrame)).orElseThrow();
        return PrivateProjectileReaction.copy(context, projectileReference(shot), firstPunch, POD_NAME, POD_ENGLISH, 17, 19);
    }

    private static boolean removeGunpod(Waz waz) {
        var skills = waz.getSkillList();
        var matching = skills.stream().filter(Objects::nonNull).filter(s -> POD_ENGLISH.equals(s.getSkillNameEnglish())
                || POD_NAME.equals(s.getSkillNameJapanese())).toList();
        if (matching.isEmpty()) return false;
        var last = skills.get(skills.size() - 1);
        if (matching.size() != 1 || matching.get(0) != last || !POD_ENGLISH.equals(last.getSkillNameEnglish())
                || !POD_NAME.equals(last.getSkillNameJapanese())) throw invalid("三連点射の専用弾が重複または末尾以外にある");
        skills.remove(skills.size() - 1);
        return true;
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
                attack(hit, hit.getStartFrame(), hit.getEndFrame(), 36).run();
                for (var child : hit.getCeventHitUnitList()) if (child.getData() instanceof CEventNokezori reaction) {
                    reaction.setInt3(20); reaction.setInt8(3);
                }
            }
        PrivateWeaponAction.clearActionHeat(result);
        result.setSkillNameJapanese(BEAM_JP); result.setSkillNameEnglish(BEAM_EN);
        return result;
    }

    private static void requireAbsoluteBeamResources(JsonNode node) {
        for (String field : List.of("spmFileSequence", "wazFileNo")) if (node.has(field)
                && (!node.path(field).canConvertToInt() || node.path(field).intValue() < 0))
            throw invalid("私有ビームに本ファイル相対参照がある: " + field);
        node.forEach(MotokiAdditionalVariants::requireAbsoluteBeamResources);
    }

    private static void append(Mek mek, Waz waz, Waz.Skill source, String sourceName, String sequence,
                               int variant, int heat, String description, Consumer<Waz.Skill> editor, Mek.MekWeaponInfo... materials) {
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, source, sourceName, sequence), source,
                NEW_NAMES.get(variant), NEW_ENGLISH.get(variant), heat, description, editor, materials);
    }
    private static <T> T copy(T value, Class<T> type) { try { return JSON.readValue(JSON.writeValueAsBytes(value), type); } catch (IOException e) { throw new IllegalStateException("追加武装DTO复制失败", e); } }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Motoki新六武装输入不符: " + message); }

}
