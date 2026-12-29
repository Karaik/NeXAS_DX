package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;

/** Sou人間砲弾だけのlevel/release二状態を、同宿主の私有制御弾へ保存する。 */
public final class SouHumanCannonCounterFixer {
    private static final String PUBLIC_JP = "★蒼：人間砲弾";
    private static final String PUBLIC_EN = "HEATBOMB06";
    private static final String PRIVATE_JP = "★蒼：人間砲弾・制御";
    private static final String PRIVATE_EN = "DX_SOU_HUMAN_CANNON_CONTROL";
    private static final int RELEASE_OFFSET = 16;
    private static final List<MainSignature> FAMILY = List.of(
            new MainSignature("人間砲弾Lv1", "N_HOUDAN01"),
            new MainSignature("人間砲弾Lv2", "N_HOUDAN02"),
            new MainSignature("人間砲弾Lv3", "N_HOUDAN03"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouHumanCannonCounterFixer() { }

    public static void fix(FollowupMekaContext context) {
        // Existing MEK-only probes still exercise only the older Sou customization.
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        Waz main = context.getReboundWaz();
        List<LocatedSkill> callers = new ArrayList<>();
        for (MainSignature signature : FAMILY)
            callers.add(find(main.getSkillList(), signature.japanese(), signature.english(), 0, main.getSkillList().size()));

        LocatedSkill publicChild = find(location.host().getSkillList(), PUBLIC_JP, PUBLIC_EN,
                location.sourceBase(), location.sourceEnd());

        LocatedSkill installed = findPrivate(location.host());
        boolean repeated = installed != null;
        int privateIndex = repeated ? installed.index() : location.host().getSkillList().size();
        if (repeated && privateIndex < location.sourceEnd())
            throw invalid("私有制御弾が元の公共追加区間内に存在します");

        validateMekCaller(context, callers.get(2));

        // Every edit below is on an independent candidate. The public prototype is never edited.
        Waz.Skill privateChild = buildPrivateController(publicChild.skill());

        if (repeated) {

            // Validated repeats retain list, Skill, GRP entry, and inherited view identities.
            return;
        }
        List<Waz.Skill> patchedCallers = new ArrayList<>();
        for (int i = 0; i < callers.size(); i++) {
            Waz.Skill copy = copy(callers.get(i).skill(), Waz.Skill.class);
            CEventChange wait = changes(copy, 0, 1, 1).get(0);
            wait.getBsdxInfoCollectionList1().get(0).setParamList(new ArrayList<>(List.of(RELEASE_OFFSET - 1)));
            List<CEventChange> flight = changes(copy, 1, 5, 0);
            for (int level = 0; level < 4; level++)
                flight.get(level).getBsdxInfoCollectionList1().get(0)
                        .setParamList(new ArrayList<>(List.of(RELEASE_OFFSET + level)));
            controllerReference(copy).setWazSequenceNo(privateIndex);

            patchedCallers.add(copy);
        }
        List<Waz.Skill> hostSkills = new ArrayList<>(location.host().getSkillList());
        hostSkills.add(privateChild);
        List<Waz.Skill> mainSkills = new ArrayList<>(main.getSkillList());
        for (int i = 0; i < callers.size(); i++) mainSkills.set(callers.get(i).index(), patchedCallers.get(i));
        int count = Math.addExact(location.host().getSkillList().size(), 1);
        if (hostSkills.size() != count || mainSkills.size() != main.getSkillList().size())
            throw invalid("公開前の主WAZ/公共WAZ件数が一致しません");

        // No reads, callbacks, or validation remain after this point.
        location.host().setSkillList(hostSkills);
        main.setSkillList(mainSkills);
        location.group().setParam(count);
    }

    private static Location resolve(FollowupMekaContext context) {
        if (context.getBaseline() == null || context.getConvertedBundle() == null
                || context.getConvertedBundle().getPreparedBaselineBundle() != context.getBaseline()
                || context.getBaseline().getWazByFileName() == null
                || context.getBaseline().getWazaGroupGrp() == null
                || context.getReboundMek() == null || context.getReboundMek().getMekBasicInfo() == null
                || context.getReboundWaz().getSkillList() == null)
            throw invalid("Souの最終基線/主WAZ/MEK共有ビューが不足または不一致です");
        BheCommonProjectileAppendPlan plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        if (plan == null) throw invalid("継承した公共append planがありません");
        int sourceTama = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        int sourceEffect = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("effect.waz");
        Integer targetGroup = plan.getSourceWazIndexToTargetIndex().get(sourceTama);
        String name = plan.getSourceWazIndexToTargetFileName().get(sourceTama);
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(sourceTama);
        Integer sourceCount = plan.getSourceWazIndexToTargetSkillCount().get(sourceTama);
        Integer effectGroup = plan.getSourceWazIndexToTargetIndex().get(sourceEffect);
        Integer effectBase = plan.getSourceWazIndexToTargetSkillBase().get(sourceEffect);
        if (sourceTama < 0 || sourceEffect < 0 || targetGroup == null || name == null || name.isBlank()
                || base == null || base < 0 || sourceCount == null || sourceCount <= 0
                || effectGroup == null || effectGroup < 0 || effectBase == null || effectBase < 0
                || plan.getCommonProjectileWazFiles().stream().noneMatch(name::equalsIgnoreCase))
            throw invalid("Tama05宿主/出力/源区間またはEffectの計画が不正です");
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream()
                .filter(entry -> name.equalsIgnoreCase(entry.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || hosts.get(0).getValue().getSkillList() == null)
            throw invalid("Tama05の最終宿主が一意ではありません");
        Waz host = hosts.get(0).getValue();
        long sourceEnd = (long) base + sourceCount;
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        if (sourceEnd > host.getSkillList().size() || targetGroup < 0 || targetGroup >= groups.size()
                || groups.get(targetGroup) == null || !Objects.equals(groups.get(targetGroup).getParam(), host.getSkillList().size()))
            throw invalid("公共宿主の源区間またはWazaGroup件数が一致しません");
        WazaGroupGrp.WazaGroupEntry group = groups.get(targetGroup);
        String stem = name.toLowerCase(Locale.ROOT).replace(".waz", "");
        if (!stem.equalsIgnoreCase(group.getWazaCodeName()) && !stem.equalsIgnoreCase(group.getWazaDisplayName()))
            throw invalid("公共宿主のGRP身份が計画と一致しません");
        Integer mainGroup = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        if (mainGroup == null || mainGroup < 0 || mainGroup >= groups.size()
                || context.getGrpAppendPlan() == null || context.getGrpAppendPlan().getWazaGroupIndex() != mainGroup
                || groups.get(mainGroup) == null
                || !Objects.equals(groups.get(mainGroup).getParam(), context.getReboundWaz().getSkillList().size()))
            throw invalid("Sou主WAZの最終groupまたは件数が一致しません");
        return new Location(host, group, targetGroup, base, (int) sourceEnd, effectGroup, effectBase);
    }

    private static void validateMekCaller(FollowupMekaContext context, LocatedSkill level3) {
        var map = context.getReboundMek().getMekWeaponInfoMap();
        if (map == null) throw invalid("Sou武装表がありません");
        var weapons = map.values().stream().filter(Objects::nonNull)
                .filter(w -> "人間砲弾".equals(w.getWeaponName()) && "N_HOUDAN".equals(w.getWeaponSequence())).toList();
        if (weapons.size() != 1 || !Objects.equals(weapons.get(0).getWazSequence(), level3.index())
                || !Integer.valueOf(0).equals(weapons.get(0).getWeaponCategory())
                || !Integer.valueOf(0).equals(weapons.get(0).getWeaponType())
                || !Integer.valueOf(0).equals(weapons.get(0).getWeaponIdentifier()))
            throw invalid("Sou人間砲弾の既存MEK入口が変更されています");
    }

    private static LocatedSkill find(List<Waz.Skill> skills, String japanese, String english, int start, int end) {
        LocatedSkill match = null;
        for (int i = start; i < end; i++) {
            Waz.Skill value = skills.get(i);
            if (value != null && japanese.equals(value.getSkillNameJapanese()) && english.equals(value.getSkillNameEnglish())) {
                if (match != null) throw invalid("技能双名が重複しています: " + english);
                match = new LocatedSkill(i, value);
            }
        }
        if (match == null) throw invalid("技能双名が存在しません: " + japanese + "/" + english);
        return match;
    }

    private static LocatedSkill findPrivate(Waz host) {
        LocatedSkill match = null;
        for (int i = 0; i < host.getSkillList().size(); i++) {
            Waz.Skill skill = host.getSkillList().get(i);
            if (skill == null) continue;
            boolean jp = PRIVATE_JP.equals(skill.getSkillNameJapanese()), en = PRIVATE_EN.equals(skill.getSkillNameEnglish());
            if (!jp && !en) continue;
            if (!jp || !en || match != null) throw invalid("私有制御弾の双名が占有/重複しています");
            match = new LocatedSkill(i, skill);
        }
        return match;
    }

    private static Waz.Skill buildPrivateController(Waz.Skill prototype) {
        Waz.Skill child = copy(prototype, Waz.Skill.class);
        child.setSkillNameJapanese(PRIVATE_JP);
        child.setSkillNameEnglish(PRIVATE_EN);
        SkillUnit initial = optionalSlot(child, 0, 35);
        if (initial == null) {
            initial = new SkillUnit(35, "Sou私有level初期化");
            child.getPhasesInfo().get(0).getSkillUnitCollection().add(initial);
            child.getPhasesInfo().get(0).getSkillUnitCollection().sort(Comparator.comparing(SkillUnit::getUnitQuantity));
        }
        initial.setSkillInfoObjectList(new ArrayList<>(List.of(point(0, 0))));
        // Replace the sole zero producer. Appending +16 behind it would be hidden by first-active.
        slot(child, 7, 35).setSkillInfoObjectList(new ArrayList<>(List.of(point(1, RELEASE_OFFSET))));
        return child;
    }

    private static CEventVal point(int operation, int amount) {
        CEventVal value = new CEventVal(0);
        value.setSlotNum(35); value.setStartFrame(0); value.setEndFrame(0);
        value.setInt1(0); value.setInt2(amount); value.setInt3(operation); value.setInt4(amount);
        return value;
    }

    private static List<CEventChange> changes(Waz.Skill skill, int phase, int count, int loops) {
        SkillUnit slot = slot(skill, phase, 71);
        if (slot.getSkillInfoObjectList().size() < count) throw invalid("Required Change event is missing");
        List<CEventChange> values = new ArrayList<>();
        for (SkillInfoObject value : slot.getSkillInfoObjectList()) {
            if (!(value instanceof CEventChange change) || change.getBsdxInfoCollectionList1() == null
                    || change.getBsdxInfoCollectionList1().isEmpty() || change.getBsdxInfoCollectionList2() == null)
                throw invalid("Change event is missing");
            values.add(change);
        }
        return values;
    }

    private static CEventWazaSelect controllerReference(Waz.Skill caller) {
        SkillInfoObject first = slot(caller, 0, 48).getSkillInfoObjectList().get(0);
        if (!(first instanceof CEventEffect effect)) throw invalid("最初の発射がEffectではありません");
        return effectReference(effect);
    }

    private static CEventWazaSelect effectReference(CEventEffect effect) {
        if (effect.getCeventEffectUnitList() == null) throw invalid("Effect内部参照がありません");
        var refs = effect.getCeventEffectUnitList().stream().filter(Objects::nonNull)
                .filter(unit -> Integer.valueOf(3).equals(unit.getUnitSlotNum())).toList();
        if (refs.size() != 1 || !Integer.valueOf(1).equals(refs.get(0).getBuffer())
                || !(refs.get(0).getData() instanceof CEventWazaSelect ref)
                || !Integer.valueOf(4).equals(ref.getTypeId()))
            throw invalid("EffectのWAZ選択署名が変更されています");
        return ref;
    }

    private static SkillUnit optionalSlot(Waz.Skill skill, int phase, int number) {
        if (skill.getPhasesInfo() == null || !Integer.valueOf(skill.getPhasesInfo().size()).equals(skill.getPhaseQuantity())
                || phase < 0 || phase >= skill.getPhasesInfo().size()) throw invalid("Phase is missing");
        var data = skill.getPhasesInfo().get(phase);
        if (data == null || data.getSkillUnitCollection() == null) throw invalid("phaseのslot表がありません");
        var values = data.getSkillUnitCollection().stream().filter(Objects::nonNull)
                .filter(unit -> Integer.valueOf(number).equals(unit.getUnitQuantity())).toList();
        if (values.size() > 1) throw invalid("slotが重複しています: " + number);
        return values.isEmpty() ? null : values.get(0);
    }

    private static SkillUnit slot(Waz.Skill skill, int phase, int number) {
        SkillUnit value = optionalSlot(skill, phase, number);
        if (value == null) throw invalid("必要なslotがありません: " + number);
        return value;
    }

    private static boolean frames(SkillInfoObject value, int start, int end) {
        return value != null && Integer.valueOf(start).equals(value.getStartFrame()) && Integer.valueOf(end).equals(value.getEndFrame());
    }

    private static <T> T copy(T source, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(source), type);
        } catch (IOException error) {
            throw new IllegalStateException("Sou人間砲弾の独立コピーに失敗", error);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("Sou人間砲弾counter拒否: " + message);
    }

    private record MainSignature(String japanese, String english) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
    private record Location(Waz host, WazaGroupGrp.WazaGroupEntry group, int targetGroup,
                            int sourceBase, int sourceEnd, int effectGroup, int effectBase) { }
}
