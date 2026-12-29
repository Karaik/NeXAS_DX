package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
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

/** Preserve each Boost Procter level's dash phase while removing only the downgraded dash-end OR branch. */
public final class SouBoostProcterDashContinuationFixer {
    private static final List<String> PRIVATE_JP = List.of("◆蒼：ブースト・プロクターLv1・継続", "◆蒼：ブースト・プロクターLv2・継続", "◆蒼：ブースト・プロクターLv3・継続");
    private static final List<String> PRIVATE_EN = List.of("DX_SOU_BOOST_PROCTER_LV1", "DX_SOU_BOOST_PROCTER_LV2", "DX_SOU_BOOST_PROCTER_LV3");
    private static final List<SourceSignature> MAIN = List.of(
            new SourceSignature("ブースト・プロクターLv1", "B_PROCTER01"),
            new SourceSignature("ブースト・プロクターLv2", "B_PROCTER02"),
            new SourceSignature("ブースト・プロクターLv3", "B_PROCTER03"));
    private static final List<SourceSignature> PUBLIC = List.of(
            new SourceSignature("◆蒼：ブースト・プロクターLv1", "BIT61"),
            new SourceSignature("◆蒼：ブースト・プロクターLv2", "BIT62"),
            new SourceSignature("◆蒼：ブースト・プロクターLv3", "BIT48"));
    private static final List<SourceSignature> CHILDREN = List.of(
            new SourceSignature("◆蒼：ブースト・プロクター：縦", "0119"),
            new SourceSignature("◆蒼：ブースト・プロクター：横", "0183"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouBoostProcterDashContinuationFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        List<RawSkill> rawMain = new ArrayList<>();
        for (SourceSignature signature : MAIN) rawMain.add(requireSource(location.rawMain(), signature));

        List<LocatedSkill> publicBodies = validatePublic(context, location.body(), location.rawBody(), PUBLIC);
        validatePublic(context, location.child(), location.rawChild(), CHILDREN);
        List<LocatedSkill> installed = new ArrayList<>();
        for (int level = 0; level < 3; level++) installed.add(findPrivate(location.body(), PRIVATE_JP.get(level), PRIVATE_EN.get(level)));
        long installedCount = installed.stream().filter(Objects::nonNull).count();
        if (installedCount != 0 && installedCount != 3) throw invalid("Partial private level installation");
        boolean present = installedCount == 3;
        int firstPrivate = present ? installed.get(0).index() : location.body().host().getSkillList().size();
        List<Waz.Skill> privateBodies = new ArrayList<>();
        List<LocatedSkill> callers = new ArrayList<>();
        List<Waz.Skill> candidates = new ArrayList<>();
        for (int level = 0; level < 3; level++) {
            int privateIndex = Math.addExact(firstPrivate, level);
            Waz.Skill expectedBody = buildBody(publicBodies.get(level).skill(), level);
            if (present) {
                if (installed.get(level).index() != privateIndex) throw invalid("Private level order changed");
                validateTargetShape(installed.get(level).skill(), new SourceSignature(PRIVATE_JP.get(level), PRIVATE_EN.get(level)));

            }
            privateBodies.add(expectedBody);
            LocatedSkill actual = findTarget(location.main(), MAIN.get(level), 0, location.main().getSkillList().size());
            validateTargetShape(actual.skill(), MAIN.get(level));

            Waz.Skill candidate = copy(actual.skill(), Waz.Skill.class);
            if (!present) patchMain(candidate, privateIndex);

            callers.add(actual); candidates.add(candidate);
        }
        validateMek(context, callers.get(2).index());
        // Verified repeats preserve object identity and allow later legitimate private appends.
        if (present) return;
        List<Waz.Skill> newMain = new ArrayList<>(location.main().getSkillList());
        for (int level = 0; level < 3; level++) newMain.set(callers.get(level).index(), candidates.get(level));
        List<Waz.Skill> newHost = new ArrayList<>(location.body().host().getSkillList());
        newHost.addAll(privateBodies);
        int count = Math.addExact(location.body().host().getSkillList().size(), 3);
        if (newHost.size() != count || firstPrivate != count - 3) throw invalid("Private append positions changed");
        // Candidate construction and every guard finish before publishing the three shared views.
        location.main().setSkillList(newMain);
        location.body().host().setSkillList(newHost);
        location.body().group().setParam(count);
    }

    private static List<LocatedSkill> validatePublic(FollowupMekaContext context, HostLocation host,
                                                    com.giga.nexas.dto.bhe.waz.Waz raw, List<SourceSignature> signatures) {
        List<RawSkill> sources = new ArrayList<>();
        for (SourceSignature signature : signatures) sources.add(requireSource(raw, signature));

        List<LocatedSkill> actual = new ArrayList<>();
        for (int i = 0; i < signatures.size(); i++) {
            LocatedSkill located = findTarget(host.host(), signatures.get(i), host.sourceBase(), host.sourceEnd());
            if (located.index() != Math.addExact(host.sourceBase(), sources.get(i).index()))
                throw invalid("Public skill is outside its original source position");
            validateTargetShape(located.skill(), signatures.get(i));

            actual.add(located);
        }
        return actual;
    }

    private static Location resolve(FollowupMekaContext context) {
        if (context.getConvertedBundle() == null || context.getConvertedBundle().getRawSourceBundle() == null
                || context.getBaseline() == null || context.getConvertedBundle().getPreparedBaselineBundle() != context.getBaseline()
                || context.getBaseline().getWazaGroupGrp() == null || context.getBaseline().getWazaGroupGrp().getWazaList() == null
                || context.getBaseline().getWazByFileName() == null || context.getReboundWaz().getSkillList() == null
                || context.getReboundMek() == null || context.getReboundMek().getMekBasicInfo() == null)
            throw invalid("Sou final main/MEK/shared baseline context is missing or inconsistent");
        TsukuyomiRawSourceBundle raw = context.getConvertedBundle().getRawSourceBundle();
        var rawMain = sourceWaz(raw.getWazByFileName(), "sou.waz");
        var rawBody = sourceWaz(raw.getCommonProjectileWazByFileName(), "tama03.waz");
        var rawChild = sourceWaz(raw.getCommonProjectileWazByFileName(), "tama04.waz");
        if (rawMain.getSkillList() == null || rawBody.getSkillList() == null || rawChild.getSkillList() == null)
            throw invalid("Original skill tables are missing");
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        Integer mainGroup = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        if (mainGroup == null || mainGroup < 0 || mainGroup >= groups.size() || groups.get(mainGroup) == null
                || context.getGrpAppendPlan() == null || context.getGrpAppendPlan().getWazaGroupIndex() != mainGroup
                || !Objects.equals(groups.get(mainGroup).getParam(), context.getReboundWaz().getSkillList().size()))
            throw invalid("Sou main group/count is inconsistent");
        return new Location(context.getReboundWaz(), resolveHost(context, "tama03.waz", rawBody),
                resolveHost(context, "tama04.waz", rawChild), rawMain, rawBody, rawChild);
    }

    private static HostLocation resolveHost(FollowupMekaContext context, String sourceName, com.giga.nexas.dto.bhe.waz.Waz raw) {
        BheCommonProjectileAppendPlan plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf(sourceName);
        if (plan == null || sourceGroup < 0) throw invalid("Common projectile plan is missing");
        String hostName = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        Integer hostGroup = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        Integer sourceBase = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        Integer sourceCount = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        if (hostName == null || hostGroup == null || sourceBase == null || sourceCount == null || sourceBase < 0
                || sourceCount != raw.getSkillList().size()
                || plan.getCommonProjectileWazFiles().stream().noneMatch(hostName::equalsIgnoreCase))
            throw invalid("Source slice/output plan is invalid: " + sourceName);
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> hostName.equalsIgnoreCase(e.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || hosts.get(0).getValue().getSkillList() == null)
            throw invalid("Final host is missing or ambiguous: " + sourceName);
        Waz host = hosts.get(0).getValue();
        int sourceEnd = Math.addExact(sourceBase, sourceCount);
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        if (hostGroup < 0 || hostGroup >= groups.size() || groups.get(hostGroup) == null || sourceEnd > host.getSkillList().size()
                || !Objects.equals(groups.get(hostGroup).getParam(), host.getSkillList().size()))
            throw invalid("Host source slice/group count is inconsistent: " + sourceName);
        WazaGroupGrp.WazaGroupEntry group = groups.get(hostGroup);
        String stem = hostName.replaceAll("(?i)\\.waz$", "");
        if (!stem.equalsIgnoreCase(group.getWazaCodeName()) && !stem.equalsIgnoreCase(group.getWazaDisplayName()))
            throw invalid("Host group identity is inconsistent: " + sourceName);
        // Several source files can share this host (pure-DX Tama03/Tama05 fallback).
        // An installed private family must be after every registered public source slice.
        int publicEnd = sourceEnd;
        for (var entry : plan.getSourceWazIndexToTargetFileName().entrySet()) {
            if (!hostName.equalsIgnoreCase(entry.getValue())) continue;
            Integer base = plan.getSourceWazIndexToTargetSkillBase().get(entry.getKey());
            Integer count = plan.getSourceWazIndexToTargetSkillCount().get(entry.getKey());
            if (base == null || count == null || base < 0 || count < 0
                    || !hostGroup.equals(plan.getSourceWazIndexToTargetIndex().get(entry.getKey())))
                throw invalid("Shared-host source slice is inconsistent: " + sourceName);
            int end = Math.addExact(base, count);
            if (end > host.getSkillList().size()) throw invalid("Shared-host source slice exceeds its host");
            publicEnd = Math.max(publicEnd, end);
        }
        return new HostLocation(host, group, sourceBase, sourceEnd, publicEnd);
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

    private static LocatedSkill findPrivate(HostLocation location, String japaneseName, String englishName) {
        LocatedSkill found = null;
        for (int i = 0; i < location.host().getSkillList().size(); i++) {
            Waz.Skill skill = location.host().getSkillList().get(i);
            if (skill == null) continue;
            boolean japanese = japaneseName.equals(skill.getSkillNameJapanese()), english = englishName.equals(skill.getSkillNameEnglish());
            if (!japanese && !english) continue;
            if (!japanese || !english || found != null || i < location.publicEnd())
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

    private static Waz.Skill buildBody(Waz.Skill prototype, int level) {
        Waz.Skill body = copy(prototype, Waz.Skill.class);
        body.setSkillNameJapanese(PRIVATE_JP.get(level)); body.setSkillNameEnglish(PRIVATE_EN.get(level));
        var events = slot(body, 1, 71).getSkillInfoObjectList();
        if (events.size() < 2) throw invalid("Dash-end branch is missing");
        // The existing NOT SDASH AND NOT BDASH branch already expresses stopping the dash.
        // Preserve that branch, the original 149f cap, P2's 40f END, and this level's emission payloads.
        events.remove(1);
        return body;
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
                .filter(w -> "B_PROCTER".equals(w.getWeaponSequence())).toList();
        if (matches.size() != 1 || !Integer.valueOf(finalSkill).equals(matches.get(0).getWazSequence()))
            throw invalid("Sou MEKブースト・プロクター参照が最終Lv3と一致しません");
    }

    private static <T> T copy(T source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException error) { throw new IllegalStateException("Souブースト・プロクターの独立コピーに失敗", error); }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Sou Boost Procter dash continuation rejected: " + reason);
    }

    private record SourceSignature(String japanese, String english) { }
    private record RawSkill(int index, com.giga.nexas.dto.bhe.waz.Waz.Skill skill) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
    private record HostLocation(Waz host, WazaGroupGrp.WazaGroupEntry group, int sourceBase, int sourceEnd, int publicEnd) { }
    private record Location(Waz main, HostLocation body, HostLocation child, com.giga.nexas.dto.bhe.waz.Waz rawMain,
                            com.giga.nexas.dto.bhe.waz.Waz rawBody, com.giga.nexas.dto.bhe.waz.Waz rawChild) { }
}
