package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiRawSourceBundle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Sou Cool Gain preserves charge/return and gives each private cooling entity one raw-heat pulse. */
final class SouCoolGainReturnProtocolFixer {
    private static final String BODY_JP = "★蒼：クールゲイン：本体・回収", BODY_EN = "DX_SOU_COOL_GAIN_BODY";
    private static final String ICE_JP = "★蒼：クールゲイン：氷・回収", ICE_EN = "DX_SOU_COOL_GAIN_ICE";
    private static final String COOLING_JP = "★蒼：クールゲイン：熱冷却・専用", COOLING_EN = "DX_SOU_COOL_GAIN_COOLING";
    private static final List<SourceSignature> MAIN = List.of(
            new SourceSignature("クールゲインLv1", "C_GAIN01"),
            new SourceSignature("クールゲインLv2", "C_GAIN02"),
            new SourceSignature("クールゲインLv3", "C_GAIN03"));
    private static final List<SourceSignature> PUBLIC = List.of(
            new SourceSignature("★蒼：クールゲイン：本体", "0344"),
            new SourceSignature("★蒼：クールゲイン：氷", "0345"),
            new SourceSignature("★蒼：クールゲイン：熱冷却", "0346"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouCoolGainReturnProtocolFixer() { }

    static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        List<RawSkill> rawMain = new ArrayList<>(), rawPublic = new ArrayList<>();
        for (SourceSignature signature : MAIN) rawMain.add(requireSource(location.rawMain(), signature));
        for (SourceSignature signature : PUBLIC) rawPublic.add(requireSource(location.rawTama(), signature));

        List<LocatedSkill> publicSkills = new ArrayList<>();
        for (int i = 0; i < PUBLIC.size(); i++) {
            LocatedSkill actual = findTarget(location.host(), PUBLIC.get(i), location.sourceBase(), location.sourceEnd());
            if (actual.index() != Math.addExact(location.sourceBase(), rawPublic.get(i).index()))
                throw invalid("Public skill is outside its original source position");
            validateTargetShape(actual.skill(), PUBLIC.get(i));

            publicSkills.add(actual);
        }
        LocatedSkill body = findPrivate(location, BODY_JP, BODY_EN), ice = findPrivate(location, ICE_JP, ICE_EN);
        LocatedSkill cooling = findPrivate(location, COOLING_JP, COOLING_EN);
        boolean anyInstalled = body != null || ice != null || cooling != null;
        if (anyInstalled && (body == null || ice == null || cooling == null))
            throw invalid("Incomplete private body/ice/cooling installation; legacy two-member families are not migrated");
        int bodyIndex = body == null ? location.host().getSkillList().size() : body.index();
        int iceIndex = Math.addExact(bodyIndex, 1), coolingIndex = Math.addExact(bodyIndex, 2);
        if (anyInstalled && (ice.index() != iceIndex || cooling.index() != coolingIndex))
            throw invalid("Private body/ice/cooling order changed");
        Waz.Skill expectedBody = buildBody(publicSkills.get(0).skill(), publicSkills.get(1).index(), iceIndex,
                publicSkills.get(2).index(), coolingIndex, location.hostGroup());
        Waz.Skill expectedIce = buildIce(publicSkills.get(1).skill());
        Waz.Skill expectedCooling = buildCooling(publicSkills.get(2).skill());
        if (body != null) {
            validateTargetShape(body.skill(), new SourceSignature(BODY_JP, BODY_EN));
            validateTargetShape(ice.skill(), new SourceSignature(ICE_JP, ICE_EN));
            validateTargetShape(cooling.skill(), new SourceSignature(COOLING_JP, COOLING_EN));

        }
        List<LocatedSkill> callers = new ArrayList<>();
        List<Waz.Skill> candidates = new ArrayList<>();
        for (int level = 0; level < MAIN.size(); level++) {
            LocatedSkill actual = findTarget(location.main(), MAIN.get(level), 0, location.main().getSkillList().size());
            validateTargetShape(actual.skill(), MAIN.get(level));

            Waz.Skill candidate = copy(actual.skill(), Waz.Skill.class);
            if (body == null) patchMain(candidate, bodyIndex);

            callers.add(actual); candidates.add(candidate);
        }
        validateMek(context, callers.get(2).index());
        // Later legitimate private appends are allowed. A verified repeat publishes nothing.
        if (body != null) return;
        List<Waz.Skill> newMain = new ArrayList<>(location.main().getSkillList());
        for (int i = 0; i < callers.size(); i++) newMain.set(callers.get(i).index(), candidates.get(i));
        List<Waz.Skill> newHost = new ArrayList<>(location.host().getSkillList());
        newHost.add(expectedBody); newHost.add(expectedIce); newHost.add(expectedCooling);
        int count = Math.addExact(location.host().getSkillList().size(), 3);
        if (newHost.size() != count || bodyIndex != count - 3 || iceIndex != count - 2 || coolingIndex != count - 1)
            throw invalid("Private append positions do not match the candidate host");
        // All validation and candidate construction finish before publishing the three shared views.
        location.main().setSkillList(newMain);
        location.host().setSkillList(newHost);
        location.group().setParam(count);
    }

    private static Location resolve(FollowupMekaContext context) {
        if (context.getConvertedBundle() == null || context.getConvertedBundle().getRawSourceBundle() == null
                || context.getBaseline() == null || context.getConvertedBundle().getPreparedBaselineBundle() != context.getBaseline()
                || context.getBaseline().getWazaGroupGrp() == null || context.getBaseline().getWazaGroupGrp().getWazaList() == null
                || context.getBaseline().getWazByFileName() == null || context.getReboundWaz().getSkillList() == null
                || context.getReboundMek() == null || context.getReboundMek().getMekBasicInfo() == null)
            throw invalid("Sou最終main/MEK/基線共有ビューが不足または不一致です");
        TsukuyomiRawSourceBundle raw = context.getConvertedBundle().getRawSourceBundle();
        com.giga.nexas.dto.bhe.waz.Waz rawMain = sourceWaz(raw.getWazByFileName(), "sou.waz");
        com.giga.nexas.dto.bhe.waz.Waz rawTama = sourceWaz(raw.getCommonProjectileWazByFileName(), "tama05.waz");
        if (rawMain.getSkillList() == null || rawTama.getSkillList() == null) throw invalid("元技能表がありません");
        BheCommonProjectileAppendPlan plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        if (plan == null || sourceGroup < 0) throw invalid("継承公共planがありません");
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        Integer hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        Integer sourceBase = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        Integer sourceCount = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        if (hostName == null || hostGroup == null || sourceBase == null || sourceCount == null || sourceBase < 0
                || sourceCount != rawTama.getSkillList().size()
                || plan.getCommonProjectileWazFiles().stream().noneMatch(hostName::equalsIgnoreCase))
            throw invalid("Tama05の元source slice/出力planが不正です");
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || hosts.get(0).getValue().getSkillList() == null)
            throw invalid("Tama05最終宿主が一意ではありません");
        Waz host = hosts.get(0).getValue();
        int sourceEnd = Math.addExact(sourceBase, sourceCount);
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        if (hostGroup < 0 || hostGroup >= groups.size() || groups.get(hostGroup) == null || sourceEnd > host.getSkillList().size()
                || !Objects.equals(groups.get(hostGroup).getParam(), host.getSkillList().size()))
            throw invalid("Tama05宿主source sliceまたはGRP件数が不一致です");
        WazaGroupGrp.WazaGroupEntry group = groups.get(hostGroup);
        String stem = hostName.replaceAll("(?i)\\.waz$", "");
        if (!stem.equalsIgnoreCase(group.getWazaCodeName()) && !stem.equalsIgnoreCase(group.getWazaDisplayName()))
            throw invalid("Tama05宿主のGRP身份が不一致です");
        Integer mainGroup = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        if (mainGroup == null || mainGroup < 0 || mainGroup >= groups.size() || groups.get(mainGroup) == null
                || context.getGrpAppendPlan() == null || context.getGrpAppendPlan().getWazaGroupIndex() != mainGroup
                || !Objects.equals(groups.get(mainGroup).getParam(), context.getReboundWaz().getSkillList().size()))
            throw invalid("Sou mainのgroup/件数が不一致です");
        return new Location(context.getReboundWaz(), host, group, hostGroup, sourceBase, sourceEnd, rawMain, rawTama);
    }

    private static com.giga.nexas.dto.bhe.waz.Waz sourceWaz(Map<String, com.giga.nexas.dto.bhe.waz.Waz> files, String name) {
        if (files == null) throw invalid("元WAZ表がありません");
        var matches = files.entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey())).toList();
        if (matches.size() != 1 || matches.get(0).getValue() == null) throw invalid("元WAZが一意ではありません: " + name);
        return matches.get(0).getValue();
    }

    private static RawSkill requireSource(com.giga.nexas.dto.bhe.waz.Waz source, SourceSignature signature) {
        RawSkill found = null;
        for (int i = 0; i < source.getSkillList().size(); i++) {
            var skill = source.getSkillList().get(i);
            if (skill == null || !signature.japanese().equals(skill.getSkillNameJapanese()) || !signature.english().equals(skill.getSkillNameEnglish())) continue;
            if (found != null) throw invalid("元技能双名が重複しています: " + signature.english());
            found = new RawSkill(i, skill);
        }
        if (found == null) throw invalid("元技能双名がありません: " + signature.english());

        return found;
    }

    private static LocatedSkill findTarget(Waz waz, SourceSignature signature, int start, int end) {
        LocatedSkill found = null;
        for (int i = start; i < end; i++) {
            Waz.Skill skill = waz.getSkillList().get(i);
            if (skill == null || !signature.japanese().equals(skill.getSkillNameJapanese()) || !signature.english().equals(skill.getSkillNameEnglish())) continue;
            if (found != null) throw invalid("最終技能双名が重複しています: " + signature.english());
            found = new LocatedSkill(i, skill);
        }
        if (found == null) throw invalid("最終技能双名がありません: " + signature.english());
        return found;
    }

    private static LocatedSkill findPrivate(Location location, String japaneseName, String englishName) {
        LocatedSkill found = null;
        for (int i = 0; i < location.host().getSkillList().size(); i++) {
            Waz.Skill skill = location.host().getSkillList().get(i);
            if (skill == null) continue;
            boolean japanese = japaneseName.equals(skill.getSkillNameJapanese()), english = englishName.equals(skill.getSkillNameEnglish());
            if (!japanese && !english) continue;
            if (!japanese || !english || found != null || i < location.sourceEnd())
                throw invalid("Private identity is partial, duplicated, or inside the public source slice: " + englishName);
            found = new LocatedSkill(i, skill);
        }
        return found;
    }

    private static void validateTargetShape(Waz.Skill skill, SourceSignature signature) {
        if (skill.getPhasesInfo() == null || skill.getSkillSuffixList() == null
                || !Objects.equals(skill.getPhaseQuantity(), skill.getPhasesInfo().size())) throw invalid("Skill structure is missing");
        for (var suffix : skill.getSkillSuffixList()) {
            if (suffix == null || suffix.getInt1() == null || suffix.getInt2() == null
                    || suffix.getInt2() <= 0 && (suffix.getInt1() < 0 || suffix.getInt1() >= skill.getPhasesInfo().size()))
                throw invalid("Skill entry is outside its phases");
        }
        for (var phase : skill.getPhasesInfo()) {
            if (phase == null || phase.getSkillUnitCollection() == null) throw invalid("Phase slots are missing");
            Set<Integer> slots = new HashSet<>();
            for (var unit : phase.getSkillUnitCollection()) {
                if (unit == null || unit.getUnitQuantity() == null || unit.getUnitQuantity() < 0 || unit.getUnitQuantity() >= 72
                        || !slots.add(unit.getUnitQuantity()) || unit.getSkillInfoObjectList() == null || unit.getSkillInfoUnknownList() == null
                        || unit.getSkillInfoObjectList().stream().anyMatch(Objects::isNull) || unit.getSkillInfoUnknownList().stream().anyMatch(Objects::isNull))
                    throw invalid("Slot structure is invalid");
            }
        }
    }

    private static Waz.Skill buildBody(Waz.Skill prototype, int publicIceIndex, int privateIceIndex,
                                       int publicCoolingIndex, int privateCoolingIndex, int hostGroup) {
        Waz.Skill body = copy(prototype, Waz.Skill.class);
        body.setSkillNameJapanese(BODY_JP); body.setSkillNameEnglish(BODY_EN);
        var values = slot(body, 1, 35).getSkillInfoObjectList();
        if (values.isEmpty()) throw invalid("Body counter event is missing");
        // BHE phase1 writes only channel4=1. Its downgraded scalar0 must not erase the charge accumulated by phase0.
        values.remove(0);
        if (slot(body, 0, 48).getSkillInfoObjectList().size() < 4) throw invalid("Body emission graph changed");
        for (int i = 0; i < 4; i++) {
            CEventWazaSelect reference = reference(effect(body, 0, i));
            if (!Integer.valueOf(hostGroup).equals(reference.getWazFileNo()) || !Integer.valueOf(publicIceIndex).equals(reference.getWazSequenceNo()))
                throw invalid("Body no longer emits the original public ice");
            reference.setWazSequenceNo(privateIceIndex);
        }
        if (slot(body, 1, 48).getSkillInfoObjectList().isEmpty()) throw invalid("Body cooling emission graph changed");
        CEventWazaSelect cooling = reference(effect(body, 1, 0));
        if (!Integer.valueOf(hostGroup).equals(cooling.getWazFileNo()) || !Integer.valueOf(publicCoolingIndex).equals(cooling.getWazSequenceNo()))
            throw invalid("Body no longer emits the original public cooling entity");
        cooling.setWazSequenceNo(privateCoolingIndex);
        // Keep the original cooling packet/interval, phase0 +7, phase1 -1, phase2 scalar0 and 20f exit.
        return body;
    }

    private static Waz.Skill buildCooling(Waz.Skill prototype) {
        Waz.Skill cooling = copy(prototype, Waz.Skill.class);
        cooling.setSkillNameJapanese(COOLING_JP); cooling.setSkillNameEnglish(COOLING_EN);
        var units = cooling.getPhasesInfo().get(0).getSkillUnitCollection();
        if (units.stream().anyMatch(unit -> Integer.valueOf(40).equals(unit.getUnitQuantity())))
            throw invalid("Public cooling unexpectedly has a heat slot");
        CEventVal heat = new CEventVal(0);
        heat.setStartFrame(0); heat.setEndFrame(0);
        heat.setInt1(0); heat.setInt2(0); heat.setInt3(0); heat.setInt4(-100);
        SkillUnit heatUnit = new SkillUnit(40, "Cool Gain raw heat pulse");
        heatUnit.getSkillInfoObjectList().add(heat);
        units.add(heatUnit);
        units.sort(java.util.Comparator.comparingInt(SkillUnit::getUnitQuantity));
        // DX slot40 routes a projectile's current-minus-previous heat contribution to its root before the 0f exit.
        // BHE int10=-100 acts after a confirmed self Hit; this local adaptation instead acts on entity activation.
        // Preserve the original Hit, effects and exit, and do not add a repeating heat FF.
        return cooling;
    }

    private static Waz.Skill buildIce(Waz.Skill prototype) {
        Waz.Skill ice = copy(prototype, Waz.Skill.class);
        ice.setSkillNameJapanese(ICE_JP); ice.setSkillNameEnglish(ICE_EN);
        for (int phase : List.of(5, 6)) {
            var events = slot(ice, phase, 71).getSkillInfoObjectList();
            if (events.size() < 2 || !(events.get(0) instanceof CEventChange signal) || !(events.get(1) instanceof CEventChange absent)
                    || signal.getBsdxInfoCollectionList1().isEmpty() || absent.getBsdxInfoCollectionList1().isEmpty())
                throw invalid("Ice return decision graph changed");
            var predicate = signal.getBsdxInfoCollectionList1().get(0);
            predicate.setTypeList(new ArrayList<>(phase == 5 ? List.of(2, 8, 7) : List.of(2, 0, 0, 2)));
            predicate.setParamList(new ArrayList<>(phase == 5 ? List.of() : List.of(0)));
            predicate.setIntList3(new ArrayList<>(phase == 5 ? List.of(0, 0) : List.of(2, 0)));
            absent.getBsdxInfoCollectionList1().get(0).setIntList3(new ArrayList<>(List.of(2, 0)));
            // Native PARENT_TURN is true even for NULL; test the direct parent NULL first to enter the existing phase7 fade.
            slot(ice, phase, 71).setSkillInfoObjectList(new ArrayList<>(List.of(absent, signal)));
        }
        return ice;
    }

    private static void patchMain(Waz.Skill main, int privateIndex) {
        reference(effect(main, 0, 0)).setWazSequenceNo(privateIndex);
    }

    private static CEventWazaSelect reference(CEventEffect event) {
        var references = event.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(3).equals(u.getUnitSlotNum())).toList();
        if (references.size() != 1 || !Integer.valueOf(1).equals(references.get(0).getBuffer())
                || !(references.get(0).getData() instanceof CEventWazaSelect reference))
            throw invalid("WAZ reference is missing or ambiguous");
        return reference;
    }

    private static SkillUnit slot(Waz.Skill skill, int phase, int slot) {
        if (skill.getPhasesInfo() == null || phase < 0 || phase >= skill.getPhasesInfo().size()) throw invalid("Phase is missing");
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (matches.size() != 1) throw invalid("必要なslotが一意ではありません: " + slot);
        return matches.get(0);
    }

    private static CEventEffect effect(Waz.Skill skill, int phase, int ordinal) {
        var events = slot(skill, phase, 48).getSkillInfoObjectList();
        if (events.size() <= ordinal || !(events.get(ordinal) instanceof CEventEffect effect) || !Integer.valueOf(19).equals(effect.getTypeId()))
            throw invalid("必要なEffectがありません");
        return effect;
    }

    private static void validateMek(FollowupMekaContext context, int finalSkill) {
        if (context.getReboundMek().getMekWeaponInfoMap() == null) throw invalid("Sou MEK武装表がありません");
        var matches = context.getReboundMek().getMekWeaponInfoMap().values().stream().filter(Objects::nonNull)
                .filter(w -> "C_GAIN".equals(w.getWeaponSequence())).toList();
        if (matches.size() != 1 || !Integer.valueOf(finalSkill).equals(matches.get(0).getWazSequence()))
            throw invalid("Sou MEKクールゲイン参照が最終Lv3と一致しません");
    }

    private static <T> T copy(T source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException error) { throw new IllegalStateException("Souクールゲインの独立コピーに失敗", error); }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Sou Cool Gain return protocol rejected: " + reason);
    }

    private record SourceSignature(String japanese, String english) { }
    private record RawSkill(int index, com.giga.nexas.dto.bhe.waz.Waz.Skill skill) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
    private record Location(Waz main, Waz host, WazaGroupGrp.WazaGroupEntry group, int hostGroup, int sourceBase, int sourceEnd,
                            com.giga.nexas.dto.bhe.waz.Waz rawMain, com.giga.nexas.dto.bhe.waz.Waz rawTama) { }
}
