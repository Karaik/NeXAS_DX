package com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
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

/**
 * Snow Moon preparation area and charge routing. The final Sou pass chooses one or two owned controllers.
 * Native DX collision visits each victim once even when its four rectangles overlap.
 * The ordinary fresh-cast budget range is retained exactly; larger freeze budgets are
 * rounded down by at most 15 updates within one native maximum heat allocation.
 * External charge replenishment beyond that allocation is not reproduced.
 * The four inscribed rectangles under-cover the source disk by at most 10.6% radius,
 * before integer rounding and native victim hitbox expansion. This is not a lock queue.
 */
public final class SouSnowMoonSingleTargetFixer {
    private static final String PRIVATE_JP = "★蒼：雪月花・凍結領域";
    private static final String PRIVATE_EN = "DX_SOU_SNOW_MOON_AREA";
    private static final int BUDGET_STEP = 16;
    // BHE 6F6AB0 / 6FB790 and DX 61BAE0 / 621780: base 8000, hard heat storage 3x.
    private static final int NATIVE_MAX_HEAT = 3 * 8000;
    private static final List<SourceSignature> MAIN = List.of(
            new SourceSignature("雪月花Lv1", "SETUGEKKA01"),
            new SourceSignature("雪月花Lv2", "SETUGEKKA02"),
            new SourceSignature("雪月花Lv3", "SETUGEKKA03"));
    private static final List<SourceSignature> PUBLIC = List.of(
            new SourceSignature("★蒼：雪月花凍結", "0338"),
            new SourceSignature("★蒼：雪月花凍結2", "0340"),
            new SourceSignature("★蒼：雪月花フィールド", "0339"));
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private SouSnowMoonSingleTargetFixer() { }

    public static void fix(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        List<RawSkill> rawMain = new ArrayList<>(), rawPublic = new ArrayList<>();
        for (SourceSignature signature : MAIN) rawMain.add(requireSource(location.rawMain(), signature));
        for (SourceSignature signature : PUBLIC) rawPublic.add(requireSource(location.rawTama(), signature));

        // Reuse the existing conversion/rebinding rules on independent DTOs and a private plan copy.

        List<LocatedSkill> publicSkills = new ArrayList<>();
        for (int i = 0; i < PUBLIC.size(); i++) {
            LocatedSkill actual = findTarget(location.host(), PUBLIC.get(i), location.sourceBase(), location.sourceEnd());
            if (actual.index() != Math.addExact(location.sourceBase(), rawPublic.get(i).index()))
                throw invalid("公共技能が元source sliceの正しい位置にありません");
            validateTargetShape(actual.skill(), PUBLIC.get(i));

            publicSkills.add(actual);
        }
        LocatedSkill installed = findPrivate(location);
        List<LocatedSkill> mainSkills = new ArrayList<>();
        for (int level = 0; level < MAIN.size(); level++) {
            SourceSignature signature = MAIN.get(level);
            LocatedSkill actual = findTarget(location.main(), signature, 0, location.main().getSkillList().size());
            validateTargetShape(actual.skill(), signature);
            mainSkills.add(actual);
        }
        validateMek(context, mainSkills.get(2).index());
        if (installed != null) return;

        int ordinaryHeat = context.getReboundMek().getMekWeaponInfoMap().values().stream().filter(Objects::nonNull)
                .filter(w -> "SETUGEKKA".equals(w.getWeaponSequence())).findFirst().orElseThrow().getHeatMinConsumption();
        SpriteHost sprites = spriteHost(context, publicSkills.get(2).skill());
        Spm newSprites = copy(sprites.spm(), Spm.class);
        List<Waz.Skill> newMain = new ArrayList<>(location.main().getSkillList());
        List<Waz.Skill> newHost = new ArrayList<>(location.host().getSkillList());
        for (int level = 0; level < MAIN.size(); level++) {
            SourceBudget source = sourceBudget(rawMain.get(level).skill(), ordinaryHeat);
            List<Integer> increments = new ArrayList<>();
            for (int n = 0; n <= source.ordinaryIncrements(); n++) increments.add(n);
            for (int n = (source.ordinaryIncrements() / BUDGET_STEP + 1) * BUDGET_STEP;
                 n < source.maximumIncrements(); n += BUDGET_STEP) increments.add(n);
            if (increments.get(increments.size() - 1) != source.maximumIncrements()) increments.add(source.maximumIncrements());
            List<Integer> releases = new ArrayList<>();
            for (int n : increments) {
                int index = newHost.size();
                int radius = (int) Math.min(source.maximumRadius(), source.initialRadius()
                        + source.growth() * (source.releaseGate() - source.prepareFrame() + source.period() * n));
                int animation = appendCollider(newSprites, radius, "L" + level + "_N" + n);
                Waz.Skill release = buildRelease(publicSkills.get(1).skill(), rawPublic.get(1).skill(), sprites.group(), animation);
                release.setSkillNameJapanese(PRIVATE_JP + (level == 0 && n == 0 ? "" : "Lv" + (level + 1) + "・" + (source.initialBudget() + n)));
                release.setSkillNameEnglish(PRIVATE_EN + (level == 0 && n == 0 ? "" : "_L" + (level + 1) + "_B" + (source.initialBudget() + n)));
                releases.add(index); newHost.add(release);
            }
            int prepareIndex = newHost.size();
            newHost.add(buildPreparation(publicSkills.get(0).skill(), source, newSprites, sprites.group(), level,
                    context.getReboundMek().getMekBasicInfo().getWazFileSequence(), mainSkills.get(level).index()));
            Waz.Skill candidate = copy(mainSkills.get(level).skill(), Waz.Skill.class);
            patchMain(candidate, source, increments, releases, prepareIndex);
            newMain.set(mainSkills.get(level).index(), candidate);
        }
        // Publish only independent complete candidates. Public WAZ/SPM prefixes remain intact.
        location.main().setSkillList(newMain);
        location.host().setSkillList(newHost);
        location.group().setParam(newHost.size());
        context.getBaseline().getSpmByFileName().put(sprites.name(), newSprites);
    }

    // Run after the other Sou customizers so upgrades and fresh builds preserve their allocated skill indices.
    public static void installTargetCapture(FollowupMekaContext context) {
        if (context == null || context.getReboundWaz() == null) return;
        Location location = resolve(context);
        List<Integer> callers = MAIN.stream()
                .map(signature -> findTarget(location.main(), signature, 0, location.main().getSkillList().size()).index())
                .toList();
        var publicIce = findTarget(location.host(), PUBLIC.get(1), location.sourceBase(), location.sourceEnd()).skill();
        var publicField = findTarget(location.host(), PUBLIC.get(2), location.sourceBase(), location.sourceEnd()).skill();
        var worm = findTarget(location.host(), new SourceSignature("★蒼：フレアシーカー：虫", "0334"),
                location.sourceBase(), location.sourceEnd()).skill();
        SpriteHost sprites = spriteHost(context, publicField);
        Spm modified = SouSnowMoonTargetCapture.install(location.main(), callers, location.host(), location.hostGroup(),
                location.sourceEnd(), sprites.spm(), publicIce, (CEventSprite) slot(worm, 1, 0).getSkillInfoObjectList().get(0));
        if (modified != null) {
            location.group().setParam(location.host().getSkillList().size());
            context.getBaseline().getSpmByFileName().put(sprites.name(), modified);
        }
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

    private static LocatedSkill findPrivate(Location location) {
        LocatedSkill found = null;
        for (int i = 0; i < location.host().getSkillList().size(); i++) {
            Waz.Skill skill = location.host().getSkillList().get(i);
            if (skill == null) continue;
            boolean japanese = PRIVATE_JP.equals(skill.getSkillNameJapanese()), english = PRIVATE_EN.equals(skill.getSkillNameEnglish());
            if (!japanese && !english) continue;
            if (!japanese || !english || found != null || i < location.sourceEnd()) throw invalid("私有515の双名/重複/source区間が不正です");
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

    private static Waz.Skill buildRelease(Waz.Skill prototype, com.giga.nexas.dto.bhe.waz.Waz.Skill raw,
                                         int spriteGroup, int animation) {
        Waz.Skill child = copy(prototype, Waz.Skill.class);
        for (int phase = 1; phase <= 3; phase++) {
            replace(child, phase, 0, List.of(sprite(spriteGroup, animation, 0)));
            clear(child, phase, 1); clear(child, phase, 11);
            if (phase < 3) {
                var source = rawSlot(raw, phase, 37).getSkillInfoObjectList().get(0);
                var free = (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam) source;
                replace(child, phase, 35, List.of(scalar(channel(free, 1), source.getStartFrame(), source.getEndFrame())));
                // BHE ATTR/HIT bit1 is written by Shot Eater / transfer-attack contact, not ordinary life/death.
                // DX has no equivalent predicate. Its old unconditional fallback shortened every normal hold.
                CEventChange exit = (CEventChange) slot(child, phase, 71).getSkillInfoObjectList().get(0);
                exit.setFlag(1); exit.setInt1(0);
                exit.setBsdxInfoCollectionList1(new ArrayList<>(List.of(predicate(List.of(2, 1, 0), List.of(), List.of(2, 0)))));
            }
            for (var hit : slot(child, phase, 41).getSkillInfoObjectList()) ((CEventHit) hit).setSelfStunFrame(0);
        }
        // The release field itself performs all hits. Retaining the old inner ice spawn would double-cover a victim.
        slot(child, 1, 48).getSkillInfoObjectList().removeIf(e -> e instanceof CEventEffect effect && effect.getInt1() == 1);
        return child;
    }

    private static Waz.Skill buildPreparation(Waz.Skill attack, SourceBudget source, Spm spm, int spriteGroup, int level,
                                             int mainGroup, int mainSkill) {
        Waz.Skill field = copy(attack, Waz.Skill.class);
        field.setSkillNameJapanese("★蒼：雪月花・準備領域Lv" + (level + 1));
        field.setSkillNameEnglish(PRIVATE_EN + "_PREPARE_L" + (level + 1));
        field.setPhasesInfo(new ArrayList<>(List.of(blankPhase(), blankPhase())));
        field.setPhaseQuantity(2); field.setSkillSuffixList(new ArrayList<>(List.of(suffix(0), suffix(1))));
        CEventHit freeze = copy((CEventHit) slot(attack, 5, 41).getSkillInfoObjectList().get(0), CEventHit.class);
        freeze.setSelfStunFrame(0);
        replace(field, 0, 41, List.of(freeze));
        slot(field, 0, 41).setSkillInfoUnknownList(copyLoops(slot(attack, 5, 41).getSkillInfoUnknownList()));
        // Six-update geometry samples retain a finite Sprite list; the source radius remains the upper bound.
        int sample = Math.max(6, (int) Math.ceil((source.maximumRadius() - source.initialRadius()) / source.growth() / 94));
        List<SkillInfoObject> sprites = new ArrayList<>();
        for (int frame = 0; ; frame += sample) {
            int radius = (int) Math.min(source.maximumRadius(), source.initialRadius() + source.growth() * frame);
            sprites.add(sprite(spriteGroup, appendCollider(spm, radius, "PREPARE_L" + level + "_F" + frame), frame));
            if (radius >= source.maximumRadius()) break;
        }
        replace(field, 0, 0, sprites);
        replace(field, 0, 70, List.of(value(0, 0, 0, 0)));
        replace(field, 0, 51, slot(attack, 0, 51).getSkillInfoObjectList().stream().map(e -> copy((CEventTouch) e, CEventTouch.class)).toList());
        BsdxInfoCollection leftSkill = predicate(List.of(2, 1, 13), List.of(mainGroup, mainSkill), List.of(2, 0));
        leftSkill.setInt2(1); // 6685D0 negation; handles cancellation to another skill with the same entry number.
        replace(field, 0, 71, List.of(change(0, 119, 1, predicate(List.of(2, 1, 0), List.of(), List.of(2, 0))),
                change(0, 119, 1, predicate(List.of(2, 8, 7), List.of(), List.of(0, 0))), change(0, 119, 1, leftSkill)));
        slot(field, 0, 71).getSkillInfoUnknownList().add(loop(0, 119));
        CEventChange end = change(0, 0, 0, predicate(List.of(0), List.of(), List.of()));
        end.getBsdxInfoCollectionList2().get(0).setTypeList(new ArrayList<>(List.of(0, 2)));
        end.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>());
        replace(field, 1, 71, List.of(end));
        return field;
    }

    private static void patchMain(Waz.Skill main, SourceBudget source, List<Integer> increments,
                                  List<Integer> releases, int prepareIndex) {
        configureEmission(effect(main, 0, 2), source.prepareFrame(), prepareIndex, 0);
        Waz.Skill.SkillPhase releaseTemplate = copy(main.getPhasesInfo().get(1), Waz.Skill.SkillPhase.class);
        // P2 was the source's last phase. Appending routes must not turn its NEXT into another cast.
        for (var event : slot(main, 2, 71).getSkillInfoObjectList()) {
            CEventChange recovery = (CEventChange) event;
            for (var target : recovery.getBsdxInfoCollectionList2()) {
                if (Objects.equals(target.getInt1(), 16) && target.getTypeList().equals(List.of(0, 0))) {
                    target.setTypeList(new ArrayList<>(List.of(0, 2)));
                    target.setParamList(new ArrayList<>());
                }
            }
        }
        List<SkillInfoObject> routes = new ArrayList<>();
        for (int i = 0; i < increments.size(); i++) {
            int phase = main.getPhasesInfo().size();
            main.getPhasesInfo().add(copy(releaseTemplate, Waz.Skill.SkillPhase.class));
            main.getSkillSuffixList().add(suffix(phase));
            configureEmission(effect(main, phase, 0), 3, releases.get(i), source.initialBudget() + increments.get(i));
            // Branches return to the original recovery, never fall through into another emission branch.
            replace(main, phase, 71, List.of(change(3, 3, 2, predicate(List.of(0), List.of(), List.of()))));
            BsdxInfoCollection condition = i + 1 == increments.size() ? predicate(List.of(0), List.of(), List.of())
                    : predicate(List.of(2, 0, 0, 2), List.of(source.initialCounter() + increments.get(i + 1) - 1), List.of(0, 0));
            routes.add(change(0, 0, phase, condition));
        }
        main.getPhasesInfo().set(1, blankPhase());
        replace(main, 1, 71, routes);
        main.setPhaseQuantity(main.getPhasesInfo().size());
    }

    private static void configureEmission(CEventEffect effect, int frame, int skill, int budget) {
        patchEmitter(effect, frame, frame, 0);
        CEventWazaSelect ref = (CEventWazaSelect) effect.getCeventEffectUnitList().stream()
                .filter(u -> Objects.equals(u.getUnitSlotNum(), 3)).findFirst().orElseThrow().getData();
        ref.setWazSequenceNo(skill);
        CEventValRandom count = new CEventValRandom(2);
        count.setStartFrame(0); count.setEndFrame(0); count.setInt1(0); count.setInt2(1); count.setInt3(0);
        count.setInt4(0); count.setInt5(1); count.setInt6(0);
        CEventValRandom interval = copy(count, CEventValRandom.class); interval.setInt2(0); interval.setInt5(0);
        CEventTerm position = new CEventTerm(5); position.setStartFrame(0); position.setEndFrame(0);
        BsdxInfoCollection self = predicate(List.of(1), List.of(), List.of(0, 0)); self.setInt1(20);
        position.setBsdxInfoCollectionList(new ArrayList<>(List.of(self)));
        ref.setStartFrame(0); ref.setEndFrame(0);
        effect.setCeventEffectUnitList(new ArrayList<>(List.of(inner(3, ref), inner(4, count), inner(6, interval),
                inner(7, position), inner(36, value(0, 0, 0, budget)))));
        effect.setInt1(1); effect.setInt2(0);
    }

    private static SourceBudget sourceBudget(com.giga.nexas.dto.bhe.waz.Waz.Skill raw, int ordinaryHeat) {
        var variables = rawSlot(raw, 0, 37);
        var initial = (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam) variables.getSkillInfoObjectList().get(0);
        var gain = (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam) variables.getSkillInfoObjectList().get(1);
        var schedule = variables.getSkillInfoUnknownList().get(0);
        int period = schedule.getEndFrame() - schedule.getStartFrame() + 1;
        int counter = channel(initial, 0).getInt4(), budget = channel(initial, 1).getInt4();
        int increment = channel(gain, 0).getInt4();
        if (period <= 0 || increment != 1 || channel(gain, 1).getInt4() != increment)
            throw invalid("Snow counter channels no longer share one positive increment");
        var charge = (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventCharge) rawSlot(raw, 0, 56).getSkillInfoObjectList().get(0);
        var consume = charge.getCeventChargeUnitList().stream().filter(u -> Objects.equals(u.getUnitSlotNum(), 0)).findFirst().orElseThrow().getData();
        int consumption = ((com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal) consume).getInt4();
        if (consumption <= 0) throw invalid("Snow has no finite native charge consumption");
        var range = (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventMultiLockStartEnd) rawSlot(raw, 0, 66).getSkillInfoObjectList().get(0);
        int gate = rawSlot(raw, 0, 82).getSkillInfoObjectList().get(0).getStartFrame();
        if (range.getInt2() <= 0 || range.getInt3() <= 0 || range.getInt4() < range.getInt3()) throw invalid("Snow expansion is not positive");
        int updates = (NATIVE_MAX_HEAT + consumption - 1) / consumption;
        int maximum = (updates + period - 1) / period;
        // A displayed MEK heat point contributes100 raw heat. Live fresh-cast Lv3 has1000/100=10 steps.
        // Retain that low interval exactly; above it, keep the already bounded16-update bins.
        int ordinaryUpdates = (Math.multiplyExact(Math.max(0, ordinaryHeat), 100) + consumption - 1) / consumption;
        int ordinary = Math.min(maximum, Math.min(BUDGET_STEP - 1, (ordinaryUpdates + period - 1) / period));
        return new SourceBudget(counter, budget, maximum, ordinary, period,
                range.getStartFrame(), gate, range.getInt3(), range.getInt4(), range.getInt2() / 10.0);
    }

    private static com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.SkillUnit rawSlot(
            com.giga.nexas.dto.bhe.waz.Waz.Skill skill, int phase, int number) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> Objects.equals(u.getUnitQuantity(), number)).findFirst().orElseThrow(() -> invalid("Missing source slot " + number));
    }

    private static com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal channel(
            com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventFreeParam event, int number) {
        return (com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal) event.getUnitList().stream()
                .filter(u -> Objects.equals(u.getUnitSlotNum(), number) && u.getBuffer() != 0).findFirst().orElseThrow().getData();
    }

    private static CEventVal scalar(com.giga.nexas.dto.bhe.waz.wazfactory.wazinfoclass.obj.CEventVal source, int start, int end) {
        CEventVal result = value(start, end, source.getInt3(), source.getInt4());
        result.setInt1(source.getInt1()); result.setInt2(source.getInt2()); return result;
    }

    private static CEventVal value(int start, int end, int mode, int amount) {
        CEventVal result = new CEventVal(0); result.setStartFrame(start); result.setEndFrame(end);
        result.setInt1(0); result.setInt2(0); result.setInt3(mode); result.setInt4(amount); return result;
    }

    private static CEventEffect.CEventEffectUnit inner(int number, SkillInfoObject data) {
        var unit = new CEventEffect.CEventEffectUnit(); unit.setUnitSlotNum(number); unit.setCeventEffectUnitQuantity(number);
        unit.setBuffer(1); unit.setData(data); return unit;
    }

    static BsdxInfoCollection predicate(List<Integer> types, List<Integer> parameters, List<Integer> objects) {
        BsdxInfoCollection result = new BsdxInfoCollection(); result.setInt1(0); result.setInt2(0);
        result.setTypeList(new ArrayList<>(types)); result.setParamList(new ArrayList<>(parameters));
        result.setIntList3(new ArrayList<>(objects)); result.setIntList4(new ArrayList<>()); return result;
    }

    static CEventChange change(int start, int end, int entry, BsdxInfoCollection condition) {
        CEventChange result = new CEventChange(34); result.setStartFrame(start); result.setEndFrame(end); result.setFlag(1); result.setInt1(0);
        result.setBsdxInfoCollectionList1(new ArrayList<>(List.of(condition)));
        BsdxInfoCollection target = predicate(List.of(0, 1), List.of(entry), List.of()); target.setInt1(16);
        result.setBsdxInfoCollectionList2(new ArrayList<>(List.of(target))); return result;
    }

    static SkillInfoUnknown loop(int start, int end) {
        SkillInfoUnknown value = new SkillInfoUnknown(255); value.setStartFrame(start); value.setEndFrame(end);
        value.setInt1(-1); value.setInt2(1); value.setInt3(-2); return value;
    }

    private static List<SkillInfoUnknown> copyLoops(List<SkillInfoUnknown> source) {
        return new ArrayList<>(source.stream().map(e -> copy(e, SkillInfoUnknown.class)).toList());
    }

    static Waz.Skill.SkillPhase blankPhase() {
        Waz.Skill.SkillPhase phase = new Waz.Skill.SkillPhase();
        for (int i = 0; i < 72; i++) phase.getSkillUnitCollection().add(new SkillUnit(i, ""));
        return phase;
    }

    static Waz.Skill.SkillSuffix suffix(int phase) {
        var suffix = new Waz.Skill.SkillSuffix(); suffix.setInt1(phase); suffix.setInt2(0); return suffix;
    }

    static void replace(Waz.Skill skill, int phase, int number, List<? extends SkillInfoObject> events) {
        List<SkillUnit> units = skill.getPhasesInfo().get(phase).getSkillUnitCollection();
        SkillUnit target = units.stream().filter(u -> Objects.equals(u.getUnitQuantity(), number)).findFirst().orElse(null);
        if (target == null) { target = new SkillUnit(number, ""); units.add(target); }
        target.setSkillInfoObjectList(new ArrayList<>(events));
    }

    static void clear(Waz.Skill skill, int phase, int number) {
        replace(skill, phase, number, List.of()); slot(skill, phase, number).setSkillInfoUnknownList(new ArrayList<>());
    }

    private static CEventSprite sprite(int group, int animation, int frame) {
        CEventSprite result = new CEventSprite(13); result.setStartFrame(frame); result.setEndFrame(frame);
        result.setSpmFileSequence(group); result.setActionGroupNumber(animation); result.setActionNumber(0); return result;
    }

    private static SpriteHost spriteHost(FollowupMekaContext context, Waz.Skill field) {
        CEventSprite ref = (CEventSprite) slot(field, 0, 0).getSkillInfoObjectList().get(0);
        int group = ref.getSpmFileSequence();
        String name = context.getBaseline().getSpriteGroupGrp().getSpriteList().get(group).getSpriteFileName();
        var entry = context.getBaseline().getSpmByFileName().entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name)).findFirst().orElseThrow(() -> invalid("Missing field sprite host"));
        return new SpriteHost(entry.getKey(), group, entry.getValue());
    }

    private static int appendCollider(Spm spm, int radius, String name) {
        Spm.SPMPageData page = new Spm.SPMPageData(); page.setNumChipData(0); page.setChipData(new ArrayList<>());
        page.setPageWidth(radius * 2); page.setPageHeight(radius * 2); page.setPageRect(rect(-radius, -radius, radius, radius));
        page.setPageOption(0L); page.setRotateCenterX(0); page.setRotateCenterY(0); page.setHitFlag(15L); page.setUnk3((byte) 0);
        List<Spm.SPMHitArea> areas = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            int x = (int) Math.floor(radius * Math.sqrt(i / 5.0));
            int y = (int) Math.floor(radius * Math.sqrt((5 - i) / 5.0));
            var area = new Spm.SPMHitArea(); area.setUnk0(7); area.setHitRect(rect(-x, -y, x, y));
            area.setUnk1(-radius); area.setUnk2(2 * radius); areas.add(area);
        }
        page.setHitRects(areas);
        int pageIndex = spm.getPageData().size(); spm.getPageData().add(page); spm.setNumPageData(spm.getPageData().size());
        var pattern = new Spm.SPMPatData(); pattern.setWaitFrame(0);
        List<Integer> pages = new ArrayList<>(); for (int i = 0; i < spm.getPatPageNum(); i++) pages.add(i == 0 ? pageIndex : -1);
        pattern.setPageNo(pages);
        var animation = new Spm.SPMAnimData(); animation.setAnimName(PRIVATE_EN + "_" + name); animation.setNumPat(1);
        animation.setAnimRotateDirection(0); animation.setAnimReverseDirection(0); animation.setPatData(new ArrayList<>(List.of(pattern)));
        int result = spm.getAnimData().size(); spm.getAnimData().add(animation); spm.setNumAnimData(spm.getAnimData().size()); return result;
    }

    private static Spm.SPMRect rect(int left, int top, int right, int bottom) {
        var result = new Spm.SPMRect(); result.setLeft(left); result.setTop(top); result.setRight(right); result.setBottom(bottom); return result;
    }

    private static void patchEmitter(CEventEffect effect, int start, int end, int newFlags) {
        var counts = effect.getCeventEffectUnitList().stream().filter(u -> Integer.valueOf(4).equals(u.getUnitSlotNum())).toList();
        if (counts.size() != 1 || !Integer.valueOf(1).equals(counts.get(0).getBuffer()) || !(counts.get(0).getData() instanceof CEventValRandom count))
            throw invalid("発射数の内側構造が不正です");
        effect.setStartFrame(start); effect.setEndFrame(end); effect.setInt3(newFlags);
        count.setInt2(1); count.setInt5(1);
    }

    static SkillUnit slot(Waz.Skill skill, int phase, int slot) {
        if (skill.getPhasesInfo() == null || phase < 0 || phase >= skill.getPhasesInfo().size()) throw invalid("Phase is missing");
        var matches = skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream().filter(u -> Integer.valueOf(slot).equals(u.getUnitQuantity())).toList();
        if (matches.size() != 1) throw invalid("必要なslotが一意ではありません: " + slot);
        return matches.get(0);
    }

    static CEventEffect effect(Waz.Skill skill, int phase, int ordinal) {
        var events = slot(skill, phase, 48).getSkillInfoObjectList();
        if (events.size() <= ordinal || !(events.get(ordinal) instanceof CEventEffect effect) || !Integer.valueOf(19).equals(effect.getTypeId()))
            throw invalid("必要なEffectがありません");
        return effect;
    }

    private static void validateMek(FollowupMekaContext context, int finalSkill) {
        if (context.getReboundMek().getMekWeaponInfoMap() == null) throw invalid("Sou MEK武装表がありません");
        var matches = context.getReboundMek().getMekWeaponInfoMap().values().stream().filter(Objects::nonNull)
                .filter(w -> "SETUGEKKA".equals(w.getWeaponSequence())).toList();
        if (matches.size() != 1 || !Integer.valueOf(finalSkill).equals(matches.get(0).getWazSequence()))
            throw invalid("Sou MEK雪月花参照が最終Lv3と一致しません");
    }

    static <T> T copy(T source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException error) { throw new IllegalStateException("Sou雪月花の独立コピーに失敗", error); }
    }

    static IllegalStateException invalid(String reason) {
        return new IllegalStateException("Sou雪月花field拒否: " + reason);
    }

    private record SourceSignature(String japanese, String english) { }
    private record RawSkill(int index, com.giga.nexas.dto.bhe.waz.Waz.Skill skill) { }
    private record LocatedSkill(int index, Waz.Skill skill) { }
    private record SourceBudget(int initialCounter, int initialBudget, int maximumIncrements, int ordinaryIncrements, int period,
                                int prepareFrame, int releaseGate, int initialRadius, int maximumRadius, double growth) { }
    private record SpriteHost(String name, int group, Spm spm) { }
    private record Location(Waz main, Waz host, WazaGroupGrp.WazaGroupEntry group, int hostGroup, int sourceBase, int sourceEnd,
                            com.giga.nexas.dto.bhe.waz.Waz rawMain, com.giga.nexas.dto.bhe.waz.Waz rawTama) { }
}
