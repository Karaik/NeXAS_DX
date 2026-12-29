package com.giga.nexas.transfer.bhe2bsdx.meka.sou.flare;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventValRandom;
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

/** Souの三callerを私有Lv3載体へ結び、元の予算内で各対象を採集する。既存の載体IDを引き継ぐ。 */
public final class SouFlareSeekerSingleTargetFixer {
    private static final String PRIVATE_JP = "★蒼：フレアシーカー・単一対象";
    private static final String PRIVATE_EN = "DX_SOU_FLARE_SEEKER_SINGLE_TARGET";
    private static final List<SourceSignature> MAIN = List.of(
            new SourceSignature("フレアシーカーLv1", "E_MUSI01"),
            new SourceSignature("フレアシーカーLv2", "E_MUSI02"),
            new SourceSignature("フレアシーカーLv3", "E_MUSI03"));
    private static final List<SourceSignature> PUBLIC = List.of(
            new SourceSignature("★蒼：フレアシーカーLv1", "0348"),
            new SourceSignature("★蒼：フレアシーカーLv2", "0349"),
            new SourceSignature("★蒼：フレアシーカーLv3", "0335"),
            new SourceSignature("★蒼：フレアシーカー：虫", "0334"));
    private static final SourceSignature BOMB = new SourceSignature("★蒼：フレアシーカー", "KINOKO83");
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouFlareSeekerSingleTargetFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        List<RawSkill> rawMain = new ArrayList<>(), rawPublic = new ArrayList<>();
        for (SourceSignature signature : MAIN) rawMain.add(requireSource(location.rawMain(), signature));
        for (SourceSignature signature : PUBLIC) rawPublic.add(requireSource(location.rawTama(), signature));
        RawSkill rawBomb = requireSource(location.rawBomb(), BOMB);

        List<LocatedSkill> publicSkills = new ArrayList<>();
        for (int i = 0; i < PUBLIC.size(); i++) {
            LocatedSkill actual = findTarget(location.host(), PUBLIC.get(i), location.sourceBase(), location.sourceEnd());
            if (actual.index() != Math.addExact(location.sourceBase(), rawPublic.get(i).index()))
                throw invalid("公共技能が元source sliceの正しい位置にありません");
            validateTargetShape(actual.skill(), PUBLIC.get(i));

            publicSkills.add(actual);
        }
        LocatedSkill actualBomb = findTarget(location.bomb().host(), BOMB, location.bomb().base(), location.bomb().end());
        if (actualBomb.index() != Math.addExact(location.bomb().base(), rawBomb.index())) throw invalid("Bomb後継のsource slice位置が不一致です");
        validateTargetShape(actualBomb.skill(), BOMB);

        LocatedSkill installed = findPrivate(location);
        int privateIndex = installed == null ? location.host().getSkillList().size() : installed.index();
        List<LocatedSkill> callers = new ArrayList<>();
        for (SourceSignature signature : MAIN) {
            LocatedSkill caller = findTarget(location.main(), signature, 0, location.main().getSkillList().size());
            validateTargetShape(caller.skill(), signature);
            callers.add(caller);
        }
        validateMek(context, callers.get(2).index());

        List<Integer> assigned = new ArrayList<>();
        for (String name : SouFlareSeekerTargets.NAMES) {
            int index = -1;
            for (int i = location.sourceEnd(); i < location.host().getSkillList().size(); i++) {
                Waz.Skill skill = location.host().getSkillList().get(i);
                if (skill != null && name.equals(skill.getSkillNameEnglish())) {
                    if (index >= 0) throw invalid("Duplicate assigned-target helper: " + name);
                    index = i;
                }
            }
            if (index >= 0) assigned.add(index);
        }
        int group = reference(effect(publicSkills.get(2).skill(), 2, 1)).getWazFileNo();
        List<Waz.Skill> newMain = null;
        for (var caller : callers) {
            var target = reference(effect(caller.skill(), 0, 0));
            if (target.getWazFileNo() != group) throw invalid("Unexpected Flare Seeker projectile host");
            if (target.getWazSequenceNo() == privateIndex) continue;
            if (newMain == null) newMain = new ArrayList<>(location.main().getSkillList());
            var rebound = copy(caller.skill(), Waz.Skill.class);
            reference(effect(rebound, 0, 0)).setWazSequenceNo(privateIndex);
            newMain.set(caller.index(), rebound);
        }
        List<Waz.Skill> newHost = null;
        if (!assigned.isEmpty()) {
            if (installed == null || assigned.size() != SouFlareSeekerTargets.NAMES.size())
                throw invalid("Incomplete assigned-target helper family");
            var origin = reference(effect(installed.skill(), 2, 1));
            if (origin.getWazFileNo() != group || !origin.getWazSequenceNo().equals(assigned.get(3)))
                throw invalid("The private carrier does not launch its target collector");
            var host = location.host().getSkillList();
            if (host.get(assigned.get(0)).getPhaseQuantity() < 11 || host.get(assigned.get(1)).getPhaseQuantity() < 12
                    || host.get(assigned.get(3)).getPhaseQuantity() < 3) {
                // Older local four-helper packages used the same role identities before the scatter budget was restored.
                var carrier = buildCarrier(publicSkills.get(2).skill());
                var ids = new SouFlareSeekerTargets.Indices(assigned.get(0), assigned.get(1), assigned.get(2), assigned.get(3));
                var helpers = SouFlareSeekerTargets.install(carrier, publicSkills.get(3).skill(), group, ids,
                        SouFlareSeekerTargets.limits(rawPublic.get(2).skill()));
                newHost = new ArrayList<>(host);
                newHost.set(privateIndex, carrier);
                for (int i = 0; i < assigned.size(); i++) newHost.set(assigned.get(i), helpers.get(i));
            } else {
                for (int role = 0; role < 2; role++) {
                    int index = assigned.get(role);
                    var current = host.get(index);
                    var repaired = SouFlareSeekerTargets.restoreDecisionWindow(current, role == 1);
                    if (current != repaired) {
                        if (newHost == null) newHost = new ArrayList<>(host);
                        newHost.set(index, repaired);
                    }
                }
            }
        } else {
            // Keep the installed carrier's absolute index and append new roles after any later private skills.
            var carrier = installed == null ? buildCarrier(publicSkills.get(2).skill()) : copy(installed.skill(), Waz.Skill.class);
            int first = Math.addExact(location.host().getSkillList().size(), installed == null ? 1 : 0);
            var ids = new SouFlareSeekerTargets.Indices(first, first + 1, first + 2, first + 3);
            var helpers = SouFlareSeekerTargets.install(carrier, publicSkills.get(3).skill(), group, ids,
                    SouFlareSeekerTargets.limits(rawPublic.get(2).skill()));
            newHost = new ArrayList<>(location.host().getSkillList());
            if (installed == null) newHost.add(carrier);
            else newHost.set(privateIndex, carrier);
            newHost.addAll(helpers);
        }
        // Publish only after all branch generation, reference reads and copies have succeeded.
        if (newMain != null) location.main().setSkillList(newMain);
        if (newHost != null) {
            location.host().setSkillList(newHost);
            location.group().setParam(newHost.size());
        }
    }

    private static CEventWazaSelect reference(CEventEffect packet) {
        var entries = packet.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3).toList();
        if (entries.size() != 1 || !(entries.get(0).getData() instanceof CEventWazaSelect ref))
            throw invalid("Flare Seeker projectile reference is missing");
        return ref;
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
        com.giga.nexas.dto.bhe.waz.Waz rawBomb = sourceWaz(raw.getCommonProjectileWazByFileName(), "bomb.waz");
        if (rawMain.getSkillList() == null || rawTama.getSkillList() == null || rawBomb.getSkillList() == null) throw invalid("元技能表がありません");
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
        return new Location(context.getReboundWaz(), host, group, sourceBase, sourceEnd, rawMain, rawTama, rawBomb, resolveBomb(context, rawBomb));
    }

    private static BombLocation resolveBomb(FollowupMekaContext context, com.giga.nexas.dto.bhe.waz.Waz raw) {
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int source = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("bomb.waz");
        String name = plan.getSourceWazIndexToTargetFileName().get(source);
        Integer group = plan.getSourceWazIndexToTargetIndex().get(source), base = plan.getSourceWazIndexToTargetSkillBase().get(source);
        Integer count = plan.getSourceWazIndexToTargetSkillCount().get(source);
        if (name == null || group == null || base == null || base < 0 || count == null || count != raw.getSkillList().size()
                || plan.getCommonProjectileWazFiles().stream().noneMatch(name::equalsIgnoreCase)) throw invalid("Bomb後継の元source slice/出力planが不正です");
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null || hosts.get(0).getValue().getSkillList() == null) throw invalid("Bomb宿主が一意ではありません");
        Waz host = hosts.get(0).getValue();
        int end = Math.addExact(base, count);
        var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        if (group < 0 || group >= groups.size() || groups.get(group) == null || end > host.getSkillList().size()
                || !Objects.equals(groups.get(group).getParam(), host.getSkillList().size())) throw invalid("Bomb宿主source slice/GRP件数が不一致です");
        String stem = name.replaceAll("(?i)\\.waz$", "");
        if (!stem.equalsIgnoreCase(groups.get(group).getWazaCodeName()) && !stem.equalsIgnoreCase(groups.get(group).getWazaDisplayName()))
            throw invalid("Bomb宿主GRP身份が不一致です");
        return new BombLocation(host, base, end);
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

    private static LocatedSkill findPrivate(Location location) {
        LocatedSkill found = null;
        for (int i = 0; i < location.host().getSkillList().size(); i++) {
            Waz.Skill skill = location.host().getSkillList().get(i);
            if (skill == null) continue;
            boolean japanese = PRIVATE_JP.equals(skill.getSkillNameJapanese()), english = PRIVATE_EN.equals(skill.getSkillNameEnglish());
            if (!japanese && !english) continue;
            if (!japanese || !english || found != null || i < location.sourceEnd()) throw invalid("私有Flareの双名/重複/source区間が不正です");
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

    private static Waz.Skill buildCarrier(Waz.Skill prototype) {
        Waz.Skill carrier = copy(prototype, Waz.Skill.class);
        carrier.setSkillNameJapanese(PRIVATE_JP); carrier.setSkillNameEnglish(PRIVATE_EN);
        CEventEffect dangerous = effect(carrier, 2, 1);
        var counts = dangerous.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(4).equals(u.getUnitSlotNum())).toList();
        if (counts.size() != 1 || !Integer.valueOf(1).equals(counts.get(0).getBuffer()) || !(counts.get(0).getData() instanceof CEventValRandom count))
            throw invalid("発射数の内側構造が不正です");
        dangerous.setStartFrame(0); dangerous.setEndFrame(0); dangerous.setInt3(4);
        count.setInt2(1); count.setInt5(1);
        return carrier;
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
                .filter(w -> "E_MUSI".equals(w.getWeaponSequence())).toList();
        if (matches.size() != 1 || !Integer.valueOf(finalSkill).equals(matches.get(0).getWazSequence()))
            throw invalid("Sou MEKフレアシーカー参照が最終Lv3と一致しません");
    }

    static <T> T copy(T source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException error) { throw new IllegalStateException("Souフレアシーカーの独立コピーに失敗", error); }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Souフレアシーカーの対象変換を拒否: " + reason);
    }

    private record SourceSignature(String japanese, String english) { }
    private record RawSkill(int index, com.giga.nexas.dto.bhe.waz.Waz.Skill skill) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
    private record BombLocation(Waz host, int base, int end) { }
    private record Location(Waz main, Waz host, WazaGroupGrp.WazaGroupEntry group, int sourceBase, int sourceEnd,
                            com.giga.nexas.dto.bhe.waz.Waz rawMain, com.giga.nexas.dto.bhe.waz.Waz rawTama,
                            com.giga.nexas.dto.bhe.waz.Waz rawBomb, BombLocation bomb) { }
}
