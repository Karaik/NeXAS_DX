package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sou呪装刀を単一対象の一動作へ限定する。
 * 元のMULTILOCK条件が無条件へ降格したP1自己再入だけを除き、元の46f/49f回復を残す。
 */
final class SouCursedBladeSingleTargetFixer {
    private static final List<Signature> FAMILY = List.of(
            new Signature("呪装刀Lv1", "JUSOUTOU01"),
            new Signature("呪装刀Lv2", "JUSOUTOU02"),
            new Signature("呪装刀Lv3", "JUSOUTOU03"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouCursedBladeSingleTargetFixer() { }

    static void fix(FollowupMekaContext context) {
        // Retain the existing MEK-only customization boundary.
        if (context == null || context.getReboundWaz() == null) return;
        com.giga.nexas.dto.bhe.waz.Waz source = sourceMain(context);
        Waz target = context.getReboundWaz();
        List<LocatedSkill> skills = new ArrayList<>();
        Boolean installed = null;
        for (Signature signature : FAMILY) {
            findSource(source, signature);
            LocatedSkill located = findTarget(target, signature);
            boolean currentInstalled = validateTarget(located.skill(), signature);
            if (installed != null && installed != currentInstalled)
                throw invalid("三等級が部分的に適用されています");
            installed = currentInstalled;
            skills.add(located);
        }
        // A verified repeat retains the complete installed object graph, including list identities.
        if (Boolean.TRUE.equals(installed)) return;

        List<Waz.Skill> candidates = new ArrayList<>(target.getSkillList());
        for (int i = 0; i < FAMILY.size(); i++) {
            Waz.Skill candidate = copy(skills.get(i).skill());
            targetSlot(candidate, 1).getSkillInfoObjectList().remove(reentry(candidate));
            candidates.set(skills.get(i).index(), candidate);
        }
        // Source/target preflight and all candidate construction complete before the single publication.
        target.setSkillList(candidates);
    }

    private static com.giga.nexas.dto.bhe.waz.Waz sourceMain(FollowupMekaContext context) {
        if (context.getConvertedBundle() == null || context.getConvertedBundle().getRawSourceBundle() == null)
            throw invalid("変換前Sou WAZがありません");
        Map<String, com.giga.nexas.dto.bhe.waz.Waz> sources = context.getConvertedBundle().getRawSourceBundle().getWazByFileName();
        if (sources == null) throw invalid("変換前WAZ表がありません");
        var matches = sources.entrySet().stream().filter(e -> "sou.waz".equalsIgnoreCase(e.getKey())).toList();
        if (matches.size() != 1 || matches.get(0).getValue() == null) throw invalid("変換前sou.wazが一意ではありません");
        return matches.get(0).getValue();
    }

    private static com.giga.nexas.dto.bhe.waz.Waz.Skill findSource(com.giga.nexas.dto.bhe.waz.Waz source, Signature signature) {
        if (source.getSkillList() == null) throw invalid("変換前技能表がありません");
        var matches = source.getSkillList().stream().filter(s -> s != null
                && signature.japanese().equals(s.getSkillNameJapanese()) && signature.english().equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw invalid("変換前技能双名が一意ではありません: " + signature.english());
        return matches.get(0);
    }

    private static LocatedSkill findTarget(Waz target, Signature signature) {
        if (target.getSkillList() == null) throw invalid("最終技能表がありません");
        LocatedSkill match = null;
        for (int i = 0; i < target.getSkillList().size(); i++) {
            Waz.Skill value = target.getSkillList().get(i);
            if (value == null || !signature.japanese().equals(value.getSkillNameJapanese()) || !signature.english().equals(value.getSkillNameEnglish())) continue;
            if (match != null) throw invalid("最終技能双名が重複しています: " + signature.english());
            match = new LocatedSkill(i, value);
        }
        if (match == null) throw invalid("最終技能双名がありません: " + signature.english());
        return match;
    }

    private static boolean validateTarget(Waz.Skill skill, Signature signature) {
        return reentry(skill) == null;
    }

    private static CEventChange reentry(Waz.Skill skill) {
        var matches = targetChanges(skill, 1).stream().filter(change -> change.getBsdxInfoCollectionList2().stream()
                .anyMatch(target -> target != null && Integer.valueOf(16).equals(target.getInt1())
                        && List.of(0, 1).equals(target.getTypeList()) && List.of(1).equals(target.getParamList()))).toList();
        if (matches.size() > 1) throw invalid("Reentry route is ambiguous");
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static SkillUnit targetSlot(Waz.Skill skill, int phase) {
        if (skill.getPhasesInfo() == null || !Integer.valueOf(skill.getPhasesInfo().size()).equals(skill.getPhaseQuantity())
                || phase < 0 || phase >= skill.getPhasesInfo().size()) throw invalid("Phase is missing");
        var data = skill.getPhasesInfo().get(phase);
        if (data == null || data.getSkillUnitCollection() == null) throw invalid("最終slot表がありません");
        SkillUnit changeSlot = null;
        Set<Integer> slots = new HashSet<>();
        for (var unit : data.getSkillUnitCollection()) {
            if (unit == null || unit.getUnitQuantity() == null || !slots.add(unit.getUnitQuantity())
                    || unit.getSkillInfoObjectList() == null || unit.getSkillInfoUnknownList() == null)
                throw invalid("最終slot重複またはnull一覧があります");
            if (Integer.valueOf(71).equals(unit.getUnitQuantity())) changeSlot = unit;
        }
        if (changeSlot == null) throw invalid("Change slot is missing");
        return changeSlot;
    }

    private static List<CEventChange> targetChanges(Waz.Skill skill, int phase) {
        List<CEventChange> events = new ArrayList<>();
        for (var event : targetSlot(skill, phase).getSkillInfoObjectList()) {
            if (!(event instanceof CEventChange change) || change.getBsdxInfoCollectionList1() == null
                    || change.getBsdxInfoCollectionList2() == null) throw invalid("Change event is missing");
            events.add(change);
        }
        return events;
    }

    private static Waz.Skill copy(Waz.Skill source) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), Waz.Skill.class); }
        catch (IOException error) { throw new IllegalStateException("Sou呪装刀の独立コピーに失敗", error); }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Sou呪装刀single-target拒否: " + reason);
    }

    private record Signature(String japanese, String english) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
}
