package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;

import java.io.IOException;
import java.util.*;

/**
 * Resource-only Nightmare candidate: one sampled XY dash, and native parent-height bat return.
 * XY speed retains the BHE scalar curve, so total 3D speed is not BHE-normalized. Height follows
 * both actor centers (60FCE0), not BHE self-base to root CENTER. Large height differences and
 * near-vertical paths require runtime review. No new END, lifetime, damage or emission limits.
 */
public final class SouNightmarePartyMotionFixer {
    private static final String BAT = "DX_SOU_NIGHTMARE_BAT_RETURN";
    private static final String BAT_JP = "★蒼：ナイトメアパーティー（蝙蝠）・回帰";
    private static final List<String> CALLERS = List.of("KOUMORI01", "KOUMORI02", "KOUMORI03");
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouNightmarePartyMotionFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        var rawBat = rawSkill(location.rawTama(), "RESEARCH04");
        int publicBat = location.sourceBase() + location.rawTama().getSkillList().indexOf(rawBat);
        Waz.Skill prototype = location.host().getSkillList().get(publicBat);
        if (!Objects.equals(rawBat.getSkillNameJapanese(), prototype.getSkillNameJapanese())
                || !Objects.equals(rawBat.getSkillNameEnglish(), prototype.getSkillNameEnglish()))
            throw invalid("Public bat identity does not match its source slice");
        shape(prototype, 4);
        Integer installed = privateIndex(location);
        int privateBat = installed == null ? location.host().getSkillList().size() : installed;
        List<Integer> indices = new ArrayList<>();
        List<Waz.Skill> candidates = new ArrayList<>();
        for (String name : CALLERS) {
            var raw = rawSkill(location.rawMain(), name);
            int index = index(location.main(), name);
            Waz.Skill actual = location.main().getSkillList().get(index);
            if (!Objects.equals(raw.getSkillNameJapanese(), actual.getSkillNameJapanese())) throw invalid("Caller identity changed");
            shape(actual, 2);
            batEdges(actual, location.groupIndex(), installed == null ? publicBat : privateBat);
            if (installed != null) {
                validateMotion(actual, 1, 1, true);
                candidates.add(actual);
            } else {
                requireEmpty(actual, 1, 18);
                angle(actual, 1, 1, true);
                Waz.Skill candidate = copy(actual, Waz.Skill.class);
                planarAngle(candidate, 1, 1);
                install(candidate, 1, sourceSpeed(raw, 1));
                for (CEventEffect edge : batEdges(candidate, location.groupIndex(), publicBat)) reference(edge).setWazSequenceNo(privateBat);
                validateMotion(candidate, 1, 1, true);
                candidates.add(candidate);
            }
            indices.add(index);
        }
        if (installed != null) {
            validateBat(location.host().getSkillList().get(installed));
            return;
        }
        requireEmpty(prototype, 2, 18); requireEmpty(prototype, 2, 20);
        angle(prototype, 2, 3, true);
        Waz.Skill bat = copy(prototype, Waz.Skill.class);
        bat.setSkillNameJapanese(BAT_JP); bat.setSkillNameEnglish(BAT);
        planarAngle(bat, 2, 3);
        install(bat, 2, sourceSpeed(rawBat, 2));
        install(bat, 2, parentHeight(location.host(), bat));
        validateBat(bat);
        // All source/host/caller checks and independent candidates precede publication.
        List<Waz.Skill> main = new ArrayList<>(location.main().getSkillList());
        for (int i = 0; i < indices.size(); i++) main.set(indices.get(i), candidates.get(i));
        List<Waz.Skill> host = new ArrayList<>(location.host().getSkillList()); host.add(bat);
        location.main().setSkillList(main); location.host().setSkillList(host); location.group().setParam(host.size());
    }

    private static Location resolve(FollowupMekaContext context) {
        if (context.getConvertedBundle() == null || context.getConvertedBundle().getRawSourceBundle() == null
                || context.getBaseline() == null || context.getConvertedBundle().getPreparedBaselineBundle() != context.getBaseline()
                || context.getBaseline().getWazaGroupGrp() == null || context.getBaseline().getWazByFileName() == null)
            throw invalid("Missing shared source/host context");
        var raw = context.getConvertedBundle().getRawSourceBundle();
        var rawMain = source(raw.getWazByFileName(), "sou.waz");
        var rawTama = source(raw.getCommonProjectileWazByFileName(), "tama05.waz");
        var plan = context.getConvertedBundle().getCommonProjectileAppendPlan();
        int sourceGroup = BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
        if (plan == null) throw invalid("Missing common append plan");
        String name = plan.getSourceWazIndexToTargetFileName().get(sourceGroup);
        Integer group = plan.getSourceWazIndexToTargetIndex().get(sourceGroup);
        Integer base = plan.getSourceWazIndexToTargetSkillBase().get(sourceGroup);
        Integer count = plan.getSourceWazIndexToTargetSkillCount().get(sourceGroup);
        if (name == null || group == null || base == null || count == null || base < 0 || count != rawTama.getSkillList().size())
            throw invalid("Invalid common source slice");
        var hosts = context.getBaseline().getWazByFileName().entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey())).toList();
        if (hosts.size() != 1 || hosts.get(0).getValue() == null) throw invalid("Common host is not unique");
        Waz host = hosts.get(0).getValue(); var groups = context.getBaseline().getWazaGroupGrp().getWazaList();
        if (group < 0 || group >= groups.size() || base + count > host.getSkillList().size()
                || !Objects.equals(groups.get(group).getParam(), host.getSkillList().size())) throw invalid("Host count/slice mismatch");
        String stem = name.replaceAll("(?i)\\.waz$", "");
        if (!stem.equalsIgnoreCase(groups.get(group).getWazaCodeName()) && !stem.equalsIgnoreCase(groups.get(group).getWazaDisplayName()))
            throw invalid("Host group identity mismatch");
        int publicEnd = base + count;
        for (var entry : plan.getSourceWazIndexToTargetFileName().entrySet()) {
            if (!name.equalsIgnoreCase(entry.getValue())) continue;
            Integer start = plan.getSourceWazIndexToTargetSkillBase().get(entry.getKey());
            Integer size = plan.getSourceWazIndexToTargetSkillCount().get(entry.getKey());
            if (start == null || size == null || start < 0 || size < 0 || start + size > host.getSkillList().size()
                    || !Objects.equals(group, plan.getSourceWazIndexToTargetIndex().get(entry.getKey()))) throw invalid("Shared-host slice mismatch");
            publicEnd = Math.max(publicEnd, start + size);
        }
        if (context.getReboundMek() == null || context.getReboundMek().getMekBasicInfo() == null || context.getGrpAppendPlan() == null)
            throw invalid("Missing final main identity");
        Integer mainGroup = context.getReboundMek().getMekBasicInfo().getWazFileSequence();
        if (mainGroup == null || mainGroup < 0 || mainGroup >= groups.size() || mainGroup != context.getGrpAppendPlan().getWazaGroupIndex()
                || !Objects.equals(groups.get(mainGroup).getParam(), context.getReboundWaz().getSkillList().size()))
            throw invalid("Main group/count mismatch");
        return new Location(context.getReboundWaz(), host, groups.get(group), group, base, publicEnd, rawMain, rawTama);
    }

    private static SkillUnit sourceSpeed(com.giga.nexas.dto.bhe.waz.Waz.Skill raw, int phase) {
        var slots = raw.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Objects.equals(u.getUnitQuantity(), 23)).toList();
        if (slots.size() != 1 || slots.get(0).getSkillInfoObjectList().size() != 2) throw invalid("Source scalar speed sequence is ambiguous");
        SkillUnit speed = new SkillUnit(18, "Nightmare scalar curve expressed as DX planar speed");
        for (var source : slots.get(0).getSkillInfoObjectList()) {
            if (!(source instanceof com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventValRandom value))
                throw invalid("Source speed is not the six-integer native value");
            CEventValRandom result = new CEventValRandom(3);
            result.setStartFrame(value.getStartFrame()); result.setEndFrame(value.getEndFrame());
            result.setInt1(value.getInt1()); result.setInt2(value.getInt2()); result.setInt3(value.getInt3());
            result.setInt4(value.getInt4()); result.setInt5(value.getInt5()); result.setInt6(value.getInt6());
            speed.getSkillInfoObjectList().add(result);
        }
        for (var loop : slots.get(0).getSkillInfoUnknownList()) speed.getSkillInfoUnknownList().add(copy(loop, SkillInfoUnknown.class));
        return speed;
    }

    private static SkillUnit parentHeight(Waz host, Waz.Skill bat) {
        // Native BLADE is the existing DX return grammar; borrow only its bounded acceleration.
        Waz.Skill donor = host.getSkillList().get(index(host, "BLADE"));
        SkillUnit donorSlot = slot(donor, 0, 20);
        if (donorSlot == null || donorSlot.getSkillInfoObjectList().size() != 1
                || !(donorSlot.getSkillInfoObjectList().get(0) instanceof CEventHeight value)) throw invalid("Missing native parent-height donor");
        CEventHeight height = copy(value, CEventHeight.class);
        CEventTerm direction = angle(bat, 2, 3, false);
        height.setStartFrame(direction.getStartFrame()); height.setEndFrame(direction.getEndFrame());
        var active = height.getCeventHeightUnitList().stream().filter(u -> u.getBuffer() != 0).toList();
        if (!Objects.equals(height.getInt1(), 1) || active.size() != 1 || !Objects.equals(active.get(0).getUnitSlotNum(), 1)
                || !(active.get(0).getData() instanceof CEventValRandom maximum)) throw invalid("Native height donor has unsupported semantics");
        maximum.setStartFrame(0); maximum.setEndFrame(direction.getEndFrame() - direction.getStartFrame());
        SkillUnit result = new SkillUnit(20, "Native parent-center return height"); result.getSkillInfoObjectList().add(height);
        for (var loop : slot(bat, 2, 15).getSkillInfoUnknownList()) result.getSkillInfoUnknownList().add(copy(loop, SkillInfoUnknown.class));
        return result;
    }

    private static List<CEventEffect> batEdges(Waz.Skill caller, int group, int bat) {
        SkillUnit effects = slot(caller, 1, 48);
        if (effects == null) throw invalid("Missing caller emissions");
        List<CEventEffect> edges = new ArrayList<>();
        for (var event : effects.getSkillInfoObjectList()) {
            if (!(event instanceof CEventEffect effect)) throw invalid("Unexpected emission event");
            CEventWazaSelect ref = reference(effect);
            if (Objects.equals(ref.getWazFileNo(), group) && Objects.equals(ref.getWazSequenceNo(), bat)) {
                if (!Objects.equals(effect.getInt1(), 1)) throw invalid("Bat must be a direct ordinary child of the main actor");
                edges.add(effect);
            }
        }
        if (edges.size() != 2) throw invalid("Caller has partial or ambiguous bat routing");
        return edges;
    }

    private static void validateMotion(Waz.Skill skill, int phase, int target, boolean sampled) {
        CEventTerm direction = angle(skill, phase, target, false);
        SkillUnit speed = slot(skill, phase, 18);
        if (speed == null || speed.getSkillInfoObjectList().size() != 2) throw invalid("Missing installed speed sequence");
        for (var object : speed.getSkillInfoObjectList()) {
            if (!(object instanceof CEventValRandom value) || !Objects.equals(value.getTypeId(), 3)
                    || value.getStartFrame() == null || value.getEndFrame() == null || value.getStartFrame() < 0 || value.getEndFrame() < value.getStartFrame()
                    || value.getInt1() == null || value.getInt1() < 0 || value.getInt1() > 1 || value.getInt4() == null || value.getInt4() < 0 || value.getInt4() > 2
                    || value.getInt2() == null || value.getInt3() == null || value.getInt5() == null || value.getInt6() == null)
                throw invalid("Installed speed is not native type3");
        }
        if (sampled && (!Objects.equals(direction.getStartFrame(), direction.getEndFrame())
                || !slot(skill, phase, 15).getSkillInfoUnknownList().isEmpty()
                || !Objects.equals(direction.getStartFrame(), speed.getSkillInfoObjectList().get(0).getStartFrame())))
            throw invalid("Caller direction is no longer sampled at dash entry");
    }

    private static void validateBat(Waz.Skill bat) {
        shape(bat, 4); validateMotion(bat, 2, 3, false);
        CEventTerm direction = angle(bat, 2, 3, false); SkillUnit heightSlot = slot(bat, 2, 20);
        if (heightSlot == null || heightSlot.getSkillInfoObjectList().size() != 1
                || !(heightSlot.getSkillInfoObjectList().get(0) instanceof CEventHeight height)
                || !Objects.equals(height.getInt1(), 1) || !Objects.equals(height.getStartFrame(), direction.getStartFrame())
                || !Objects.equals(height.getEndFrame(), direction.getEndFrame())
                || !loops(heightSlot).equals(loops(slot(bat, 2, 15)))) throw invalid("Parent height does not cover the original return loop");
        var active = height.getCeventHeightUnitList().stream().filter(u -> u.getBuffer() != 0).toList();
        if (active.size() != 1 || !Objects.equals(active.get(0).getUnitSlotNum(), 1)
                || !(active.get(0).getData() instanceof CEventValRandom maximum)
                || !Objects.equals(maximum.getInt1(), 0) || !Objects.equals(maximum.getInt4(), 0)
                || maximum.getInt2() == null || maximum.getInt2() <= 0 || maximum.getInt5() == null || maximum.getInt5() <= 0
                || !Objects.equals(maximum.getStartFrame(), 0) || !Objects.equals(maximum.getEndFrame(), height.getEndFrame() - height.getStartFrame()))
            throw invalid("Invalid native height acceleration window");
    }

    private static List<List<Integer>> loops(SkillUnit slot) {
        return slot.getSkillInfoUnknownList().stream().map(e -> List.of(e.getStartFrame(), e.getEndFrame(), e.getInt1(), e.getInt2(), e.getInt3())).toList();
    }
    private static CEventTerm angle(Waz.Skill skill, int phase, int target, boolean sourceProjection) {
        SkillUnit slot = slot(skill, phase, 15);
        if (slot == null || slot.getSkillInfoObjectList().size() != 1 || !(slot.getSkillInfoObjectList().get(0) instanceof CEventTerm event)
                || event.getBsdxInfoCollectionList().size() != 1) throw invalid("Direction interface is ambiguous");
        BsdxInfoCollection term = event.getBsdxInfoCollectionList().get(0);
        if (!Objects.equals(term.getInt1(), 18) || !Objects.equals(term.getInt2(), 0)
                || !Objects.equals(term.getTypeList(), List.of(sourceProjection ? 2 : 1)) || !term.getParamList().isEmpty()
                || !Objects.equals(term.getIntList3(), List.of(0, 0)) || !Objects.equals(term.getIntList4(), List.of(target, 0)))
            throw invalid("Direction no longer selects its original ROCK/root");
        return event;
    }
    private static void planarAngle(Waz.Skill skill, int phase, int target) {
        angle(skill, phase, target, true).getBsdxInfoCollectionList().get(0).setTypeList(new ArrayList<>(List.of(1)));
    }
    private static void shape(Waz.Skill skill, int phases) {
        if (skill == null || skill.getPhasesInfo().size() != phases || !Objects.equals(skill.getPhaseQuantity(), phases)
                || skill.getSkillSuffixList().size() != phases) throw invalid("Skill phase/entry interface changed");
        for (int i = 0; i < phases; i++) {
            if (!Objects.equals(skill.getSkillSuffixList().get(i).getInt1(), i) || !Objects.equals(skill.getSkillSuffixList().get(i).getInt2(), 0))
                throw invalid("Skill entry no longer maps to its original phase");
            Set<Integer> slots = new HashSet<>();
            for (var unit : skill.getPhasesInfo().get(i).getSkillUnitCollection())
                if (!slots.add(unit.getUnitQuantity()) || unit.getSkillInfoObjectList() == null || unit.getSkillInfoUnknownList() == null)
                    throw invalid("Duplicate or incomplete slot");
        }
    }
    private static void requireEmpty(Waz.Skill skill, int phase, int number) {
        SkillUnit slot = slot(skill, phase, number);
        if (slot != null && (!slot.getSkillInfoObjectList().isEmpty() || !slot.getSkillInfoUnknownList().isEmpty()))
            throw invalid("Unrecognized preexisting motion slot " + number);
    }
    private static void install(Waz.Skill skill, int phase, SkillUnit unit) {
        var units = skill.getPhasesInfo().get(phase).getSkillUnitCollection();
        units.removeIf(u -> Objects.equals(u.getUnitQuantity(), unit.getUnitQuantity())); units.add(unit);
        units.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
    }
    private static SkillUnit slot(Waz.Skill skill, int phase, int number) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Objects.equals(u.getUnitQuantity(), number)).findFirst().orElse(null);
    }
    private static CEventWazaSelect reference(CEventEffect effect) {
        var refs = effect.getCeventEffectUnitList().stream().filter(u -> Objects.equals(u.getUnitSlotNum(), 3) && u.getBuffer() != 0).toList();
        if (refs.size() != 1 || !(refs.get(0).getData() instanceof CEventWazaSelect result)) throw invalid("Ambiguous emission reference");
        return result;
    }
    private static Integer privateIndex(Location location) {
        Integer found = null;
        for (int i = 0; i < location.host().getSkillList().size(); i++) {
            Waz.Skill skill = location.host().getSkillList().get(i);
            if (!BAT.equals(skill.getSkillNameEnglish()) && !BAT_JP.equals(skill.getSkillNameJapanese())) continue;
            if (found != null || i < location.publicEnd() || !BAT.equals(skill.getSkillNameEnglish()) || !BAT_JP.equals(skill.getSkillNameJapanese()))
                throw invalid("Private bat identity is partial, duplicated or in a public slice");
            found = i;
        }
        return found;
    }
    private static int index(Waz waz, String name) {
        int found = -1;
        for (int i = 0; i < waz.getSkillList().size(); i++) if (name.equals(waz.getSkillList().get(i).getSkillNameEnglish())) {
            if (found >= 0) throw invalid("Duplicate skill " + name); found = i;
        }
        if (found < 0) throw invalid("Missing skill " + name); return found;
    }
    private static com.giga.nexas.dto.bhe.waz.Waz source(Map<String,com.giga.nexas.dto.bhe.waz.Waz> files, String name) {
        var matches = files.entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getKey())).toList();
        if (matches.size() != 1) throw invalid("Missing source " + name); return matches.get(0).getValue();
    }
    private static com.giga.nexas.dto.bhe.waz.Waz.Skill rawSkill(com.giga.nexas.dto.bhe.waz.Waz waz, String name) {
        var matches = waz.getSkillList().stream().filter(s -> name.equals(s.getSkillNameEnglish())).toList();
        if (matches.size() != 1) throw invalid("Ambiguous raw skill " + name); return matches.get(0);
    }
    private static <T> T copy(Object source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException e) { throw new IllegalStateException("Cannot copy Nightmare resource", e); }
    }
    private static IllegalStateException invalid(String reason) { return new IllegalStateException("Sou Nightmare motion rejected: " + reason); }
    private record Location(Waz main, Waz host, WazaGroupGrp.WazaGroupEntry group, int groupIndex, int sourceBase, int publicEnd,
                            com.giga.nexas.dto.bhe.waz.Waz rawMain, com.giga.nexas.dto.bhe.waz.Waz rawTama) { }
}
